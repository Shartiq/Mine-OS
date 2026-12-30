package pixelpc.cinema;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

// Everything a projector remembers, plus the live show for clients. One compact binary form is
// used for the world save and for block entity updates.
public final class CinemaState {
    public static final int MAX_SPEAKERS=16, MAX_GUESTS=32;

    public enum Quality {
        AUTO(720,30), LOW(480,30), MEDIUM(720,30), HIGH(1080,60), ULTRA(1440,60);
        public final int height,fps;
        Quality(int height,int fps) { this.height=height; this.fps=fps; }
        public static Quality of(int id) { return id>=0 && id<values().length?values()[id]:AUTO; }
    }
    public enum Fit {
        KEEP, FILL, STRETCH;
        public static Fit of(int id) { return id>=0 && id<values().length?values()[id]:KEEP; }
    }
    // Who may run the projector besides its owner.
    public enum Access {
        OWNER, GUESTS, EVERYONE;
        public static Access of(int id) { return id>=0 && id<values().length?values()[id]:OWNER; }
    }
    public record Speaker(BlockPos pos,Channel channel,int volume) {}

    public UUID owner;
    public String ownerName="";
    public final Map<UUID,String> guests=new LinkedHashMap<>();
    public Access access=Access.OWNER;
    public ScreenArea screen;
    public final List<Speaker> speakers=new ArrayList<>();
    public Quality quality=Quality.AUTO;
    public Fit fit=Fit.KEEP;
    public int brightness=100, volume=80, bass=100, surround=100;
    public boolean beam=true, surroundMix=true;

    // Live only, never saved: the running show and who runs it.
    public int stream;
    public UUID host;
    public String hostName="";
    public boolean paused;
    // The person who runs the show lets others with rights use the page.
    public boolean shared;

    public boolean mayRun(UUID player) {
        return player!=null && (player.equals(owner) || access==Access.EVERYONE || access==Access.GUESTS && guests.containsKey(player));
    }

    public String encode(boolean live) {
        ByteBuf b=Unpooled.buffer(256);
        try {
            b.writeByte(1);
            uuid(b,owner);
            text(b,ownerName);
            b.writeByte(access.ordinal());
            b.writeByte(guests.size());
            guests.forEach((id,name)->{ uuid(b,id); text(b,name); });
            b.writeBoolean(screen!=null);
            if (screen!=null) {
                b.writeLong(screen.corner().asLong());
                b.writeByte(screen.facing().get2DDataValue());
                b.writeByte(screen.width());
                b.writeByte(screen.height());
            }
            b.writeByte(speakers.size());
            for (var s:speakers) {
                b.writeLong(s.pos.asLong());
                b.writeByte(s.channel.ordinal());
                b.writeByte(s.volume);
            }
            b.writeByte(quality.ordinal());
            b.writeByte(fit.ordinal());
            b.writeByte(brightness);
            b.writeByte(volume);
            b.writeByte(bass);
            b.writeByte(surround);
            b.writeByte((beam?1:0)|(surroundMix?2:0));
            if (live) {
                b.writeInt(stream);
                uuid(b,host);
                text(b,hostName);
                b.writeBoolean(paused);
                b.writeBoolean(shared);
            }
            var out=new byte[b.readableBytes()];
            b.readBytes(out);
            return Base64.getEncoder().encodeToString(out);
        } finally { b.release(); }
    }

    // Damaged data leaves the defaults in place, so a broken save cannot stop a chunk from loading.
    public static CinemaState decode(String text) {
        var s=new CinemaState();
        if (text.isEmpty()) return s;
        try {
            ByteBuf b=Unpooled.wrappedBuffer(Base64.getDecoder().decode(text));
            if (b.readByte()!=1) return s;
            s.owner=uuid(b);
            s.ownerName=text(b);
            s.access=Access.of(b.readByte());
            for (int i=Math.min(MAX_GUESTS,b.readUnsignedByte());i>0;i--) {
                var id=uuid(b);
                String name=text(b);
                if (id!=null) s.guests.put(id,name);
            }
            if (b.readBoolean()) {
                var corner=BlockPos.of(b.readLong());
                var facing=Direction.from2DDataValue(b.readByte());
                int w=b.readUnsignedByte(),h=b.readUnsignedByte();
                if (w>0 && h>0 && w<=ScreenArea.MAX_WIDTH && h<=ScreenArea.MAX_HEIGHT) s.screen=new ScreenArea(corner,facing,w,h);
            }
            for (int i=Math.min(MAX_SPEAKERS,b.readUnsignedByte());i>0;i--)
                s.speakers.add(new Speaker(BlockPos.of(b.readLong()),Channel.of(b.readByte()),percent(b.readUnsignedByte(),200)));
            s.quality=Quality.of(b.readByte());
            s.fit=Fit.of(b.readByte());
            s.brightness=percent(b.readUnsignedByte(),150);
            s.volume=percent(b.readUnsignedByte(),100);
            s.bass=percent(b.readUnsignedByte(),200);
            s.surround=percent(b.readUnsignedByte(),200);
            int flags=b.readByte();
            s.beam=(flags&1)!=0;
            s.surroundMix=(flags&2)!=0;
            if (b.isReadable()) {
                s.stream=b.readInt();
                s.host=uuid(b);
                s.hostName=text(b);
                s.paused=b.readBoolean();
                s.shared=b.readBoolean();
            }
        } catch (IllegalArgumentException | IndexOutOfBoundsException damaged) { return s; }
        return s;
    }

    static int percent(int value,int max) { return Math.clamp(value,0,max); }

    static void uuid(ByteBuf b,UUID id) {
        b.writeLong(id==null?0:id.getMostSignificantBits());
        b.writeLong(id==null?0:id.getLeastSignificantBits());
    }
    static UUID uuid(ByteBuf b) {
        long hi=b.readLong(),lo=b.readLong();
        return hi==0 && lo==0?null:new UUID(hi,lo);
    }
    static void text(ByteBuf b,String s) {
        var bytes=s.getBytes(StandardCharsets.UTF_8);
        int n=Math.min(bytes.length,2048);
        b.writeShort(n);
        b.writeBytes(bytes,0,n);
    }
    static String text(ByteBuf b) {
        int n=b.readUnsignedShort();
        if (n>2048 || n>b.readableBytes()) throw new IllegalArgumentException("text");
        var bytes=new byte[n];
        b.readBytes(bytes);
        return new String(bytes,StandardCharsets.UTF_8);
    }
}
