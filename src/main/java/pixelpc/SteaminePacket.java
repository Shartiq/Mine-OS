package pixelpc;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

// One Steamine request or reply. "data" is a pixelpc.steamine.Wire message.
public record SteaminePacket(String op,String data) implements CustomPacketPayload {
    public static final int MAX=200_000;
    public static final Type<SteaminePacket> TYPE=new Type<>(Identifier.fromNamespaceAndPath("pixelpc","steamine"));
    public static final StreamCodec<RegistryFriendlyByteBuf,SteaminePacket> CODEC=StreamCodec.composite(
        ByteBufCodecs.stringUtf8(32),SteaminePacket::op,ByteBufCodecs.stringUtf8(MAX),SteaminePacket::data,SteaminePacket::new);
    public Type<SteaminePacket> type() { return TYPE; }
}
