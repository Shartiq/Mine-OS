package pixelpc.cinema;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

// One piece of an encoded picture or sound frame. The server passes these on without decoding.
public record CinemaMedia(int stream,byte kind,int sequence,long time,short part,short parts,byte[] data) implements CustomPacketPayload {
    // Below the serverbound payload limit, and small enough to interleave with game packets.
    public static final int PART=24*1024, MAX_PARTS=96, MAX_FRAME=PART*MAX_PARTS;
    public static final byte VIDEO=0, KEYFRAME=1, AUDIO=2, POINTER=3;
    public static final Type<CinemaMedia> TYPE=new Type<>(Identifier.fromNamespaceAndPath("pixelpc","cinema_media"));
    public static final StreamCodec<RegistryFriendlyByteBuf,CinemaMedia> CODEC=StreamCodec.of(
        (buf,m)->write(buf,m),CinemaMedia::read);

    static void write(ByteBuf b,CinemaMedia m) {
        b.writeInt(m.stream);
        b.writeByte(m.kind);
        b.writeInt(m.sequence);
        b.writeLong(m.time);
        b.writeShort(m.part);
        b.writeShort(m.parts);
        b.writeShort(m.data.length);
        b.writeBytes(m.data);
    }
    static CinemaMedia read(ByteBuf b) {
        int stream=b.readInt();
        byte kind=b.readByte();
        int sequence=b.readInt();
        long time=b.readLong();
        short part=b.readShort(),parts=b.readShort();
        int size=b.readUnsignedShort();
        if (size>PART || size>b.readableBytes()) throw new io.netty.handler.codec.DecoderException("Cinema frame too large");
        var data=new byte[size];
        b.readBytes(data);
        return new CinemaMedia(stream,kind,sequence,time,part,parts,data);
    }

    public boolean valid() {
        if (kind<VIDEO || kind>POINTER || parts<1 || part<0 || part>=parts || data.length==0) return false;
        return kind<=KEYFRAME?parts<=MAX_PARTS:parts==1 && data.length<=(kind==AUDIO?4096:16);
    }
    public boolean video() { return kind<=KEYFRAME; }

    @Override public Type<CinemaMedia> type() { return TYPE; }
}
