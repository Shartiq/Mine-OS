package pixelpc;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record Control(String action,String target,String value) implements CustomPacketPayload {
    public static final Type<Control> TYPE = new Type<>(Identifier.fromNamespaceAndPath("pixelpc","control"));
    public static final StreamCodec<RegistryFriendlyByteBuf,Control> CODEC=StreamCodec.composite(
        ByteBufCodecs.stringUtf8(16),Control::action,ByteBufCodecs.stringUtf8(64),Control::target,
        ByteBufCodecs.stringUtf8(MineProfile.MAX_WIRE),Control::value,Control::new);
    public Type<Control> type() { return TYPE; }
}
