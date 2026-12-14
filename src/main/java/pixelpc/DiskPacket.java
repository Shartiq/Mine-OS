package pixelpc;

import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record DiskPacket(UUID session,String action,byte[] data) implements CustomPacketPayload {
    public static final Type<DiskPacket> TYPE=new Type<>(Identifier.fromNamespaceAndPath("pixelpc","disk"));
    public static final StreamCodec<RegistryFriendlyByteBuf,DiskPacket> CLIENTBOUND=codec(850000);
    public static final StreamCodec<RegistryFriendlyByteBuf,DiskPacket> SERVERBOUND=codec(4096);
    private static StreamCodec<RegistryFriendlyByteBuf,DiskPacket> codec(int max) {
        return StreamCodec.composite(UUIDUtil.STREAM_CODEC,DiskPacket::session,
            ByteBufCodecs.stringUtf8(10),DiskPacket::action,ByteBufCodecs.byteArray(max),DiskPacket::data,DiskPacket::new);
    }
    public DiskPacket(UUID session,String action) { this(session,action,new byte[0]); }
    public Type<DiskPacket> type() { return TYPE; }
}
