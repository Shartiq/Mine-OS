package pixelpc.cinema;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

// Control traffic of a projector, in both directions. The meaning of the data depends on the op.
public record CinemaMessage(byte op,BlockPos pos,byte[] data) implements CustomPacketPayload {
    public static final int LIMIT=8192;
    // Client to server.
    public static final byte SET=1, START=2, STOP=3, WATCH=4, INPUT=5, STATS=6, PANEL=7, SCAN=8, HOLD=9, HANDOVER=10, SHARE=11;
    // Server to client.
    public static final byte OPEN=40, STARTED=41, ENDED=42, JOIN=43, LEAVE=44, KEY=45, REMOTE=46, STATUS=47, FOUND=48,
        DENIED=49, TAKE=50, FEEDBACK=51;
    public static final Type<CinemaMessage> TYPE=new Type<>(Identifier.fromNamespaceAndPath("pixelpc","cinema"));
    public static final StreamCodec<RegistryFriendlyByteBuf,CinemaMessage> CODEC=StreamCodec.of((buf,m)->{
        buf.writeByte(m.op);
        buf.writeLong(m.pos.asLong());
        buf.writeShort(m.data.length);
        buf.writeBytes(m.data);
    },buf->{
        byte op=buf.readByte();
        var pos=BlockPos.of(buf.readLong());
        int size=buf.readUnsignedShort();
        if (size>LIMIT || size>buf.readableBytes()) throw new io.netty.handler.codec.DecoderException("Cinema message too large");
        var data=new byte[size];
        buf.readBytes(data);
        return new CinemaMessage(op,pos,data);
    });

    public static CinemaMessage of(byte op,BlockPos pos,Consumer<ByteBuf> body) {
        ByteBuf b=Unpooled.buffer(64);
        try {
            body.accept(b);
            var data=new byte[b.readableBytes()];
            b.readBytes(data);
            return new CinemaMessage(op,pos,data);
        } finally { b.release(); }
    }
    public static CinemaMessage of(byte op,BlockPos pos) { return new CinemaMessage(op,pos,new byte[0]); }
    public ByteBuf body() { return Unpooled.wrappedBuffer(data); }

    public static void text(ByteBuf b,String s) { CinemaState.text(b,s); }
    public static String text(ByteBuf b) { return CinemaState.text(b); }

    @Override public Type<CinemaMessage> type() { return TYPE; }
}
