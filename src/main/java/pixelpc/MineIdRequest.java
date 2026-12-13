package pixelpc;

import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record MineIdRequest(UUID session,String action,String name,String pin,String value) implements CustomPacketPayload {
    public static final Type<MineIdRequest> TYPE=new Type<>(Identifier.fromNamespaceAndPath("pixelpc","mineid"));
    public static final StreamCodec<RegistryFriendlyByteBuf,MineIdRequest> CODEC=StreamCodec.composite(
        UUIDUtil.STREAM_CODEC,MineIdRequest::session,ByteBufCodecs.stringUtf8(10),MineIdRequest::action,
        ByteBufCodecs.stringUtf8(16),MineIdRequest::name,ByteBufCodecs.stringUtf8(8),MineIdRequest::pin,
        ByteBufCodecs.stringUtf8(6144),MineIdRequest::value,MineIdRequest::new);
    public MineIdRequest(UUID session,String action,String name,String pin) {
        this(session,action,name,pin,"");
    }
    public Type<MineIdRequest> type() { return TYPE; }
    @Override public String toString() { return "MineIdRequest[redacted]"; }
}
