package pixelpc;

import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record Voice(UUID sender,String channel,byte[] pcm) implements CustomPacketPayload {
    public static final int SIZE=1600; // 50 ms at 16 kHz, signed mono PCM16
    public static final Type<Voice> TYPE=new Type<>(Identifier.fromNamespaceAndPath("pixelpc","voice"));
    public static final StreamCodec<RegistryFriendlyByteBuf,Voice> CODEC=StreamCodec.composite(
        UUIDUtil.STREAM_CODEC,Voice::sender,ByteBufCodecs.stringUtf8(16),Voice::channel,
        ByteBufCodecs.byteArray(SIZE),Voice::pcm,Voice::new);
    public Type<Voice> type() { return TYPE; }
}
