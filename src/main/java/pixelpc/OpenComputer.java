package pixelpc;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record OpenComputer(BlockPos pos, boolean coldBoot, java.util.UUID device, java.util.UUID session,int hardware) implements CustomPacketPayload {
    public static final Type<OpenComputer> TYPE = new Type<>(Identifier.fromNamespaceAndPath("pixelpc", "open"));
    public static final StreamCodec<RegistryFriendlyByteBuf, OpenComputer> CODEC = StreamCodec.composite(
        BlockPos.STREAM_CODEC, OpenComputer::pos,
        ByteBufCodecs.BOOL, OpenComputer::coldBoot,
        net.minecraft.core.UUIDUtil.STREAM_CODEC, OpenComputer::device,
        net.minecraft.core.UUIDUtil.STREAM_CODEC, OpenComputer::session,
        ByteBufCodecs.INT, OpenComputer::hardware, OpenComputer::new);

    @Override
    public Type<OpenComputer> type() { return TYPE; }
}
