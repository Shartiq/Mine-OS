package pixelpc;

import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record VideoFrame(UUID sender,String channel,byte[] pixels) implements CustomPacketPayload {
    public static final int WIDTH=128, HEIGHT=72, SIZE=WIDTH*HEIGHT*2; // RGB565
    public static final Type<VideoFrame> TYPE=new Type<>(Identifier.fromNamespaceAndPath("pixelpc","camera_frame"));
    public static final StreamCodec<RegistryFriendlyByteBuf,VideoFrame> CODEC=StreamCodec.composite(
        UUIDUtil.STREAM_CODEC,VideoFrame::sender,ByteBufCodecs.stringUtf8(16),VideoFrame::channel,
        ByteBufCodecs.byteArray(SIZE),VideoFrame::pixels,VideoFrame::new);
    public Type<VideoFrame> type() { return TYPE; }
}
