package pixelpc;

import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record MusicFrame(UUID sender,net.minecraft.core.BlockPos source,byte[] pcm) implements CustomPacketPayload {
    public static final int SIZE=1600; // 50 ms at 16 kHz, signed mono PCM16
    public static final Type<MusicFrame> TYPE=new Type<>(Identifier.fromNamespaceAndPath("pixelpc","music"));
    public static final StreamCodec<RegistryFriendlyByteBuf,MusicFrame> CODEC=StreamCodec.composite(
        UUIDUtil.STREAM_CODEC,MusicFrame::sender,net.minecraft.core.BlockPos.STREAM_CODEC,MusicFrame::source,
        ByteBufCodecs.byteArray(SIZE),MusicFrame::pcm,MusicFrame::new);
    public Type<MusicFrame> type() { return TYPE; }
}
