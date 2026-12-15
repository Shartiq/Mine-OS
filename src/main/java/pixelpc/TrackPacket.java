package pixelpc;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.*;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record TrackPacket(String action,String key,int offset,byte[] data) implements CustomPacketPayload {
    public static final Type<TrackPacket> TYPE=new Type<>(Identifier.fromNamespaceAndPath("pixelpc","tracks"));
    public static final StreamCodec<RegistryFriendlyByteBuf,TrackPacket> CODEC=StreamCodec.composite(
        ByteBufCodecs.stringUtf8(12),TrackPacket::action,ByteBufCodecs.stringUtf8(180),TrackPacket::key,
        ByteBufCodecs.VAR_INT,TrackPacket::offset,ByteBufCodecs.byteArray(TrackStore.CHUNK),TrackPacket::data,TrackPacket::new);
    public TrackPacket(String action,String key,int offset) { this(action,key,offset,new byte[0]); }
    public Type<TrackPacket> type() { return TYPE; }
}
