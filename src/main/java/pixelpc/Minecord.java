package pixelpc;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.ChatVisiblity;

public final class Minecord {
    public static final int LIMIT = 160, HISTORY = 32;
    private static final Map<ServerPlayer, Session> sessions = new HashMap<>();
    private static final ArrayDeque<Message> history = new ArrayDeque<>();

    // Empty text subscribes to the room. Closing the desktop ends the session.
    public record Request(boolean close, String text) implements CustomPacketPayload {
        public static final Type<Request> TYPE = new Type<>(Identifier.fromNamespaceAndPath("pixelpc","room"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Request> CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, Request::close, ByteBufCodecs.stringUtf8(LIMIT), Request::text, Request::new);
        public Type<Request> type() { return TYPE; }
    }

    public record Message(UUID sender, String name, int station, String text) implements CustomPacketPayload {
        public static final Type<Message> TYPE = new Type<>(Identifier.fromNamespaceAndPath("pixelpc","message"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Message> CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, Message::sender, ByteBufCodecs.stringUtf8(32), Message::name,
            ByteBufCodecs.VAR_INT, Message::station, ByteBufCodecs.stringUtf8(LIMIT), Message::text, Message::new);
        public Type<Message> type() { return TYPE; }
    }

    private static final class Session {
        final ServerLevel level;
        final BlockPos pos;
        boolean joined;
        long nextPost;

        Session(ServerPlayer user, BlockPos pos) {
            level = user.level();
            this.pos = pos.immutable();
        }

        boolean active(ServerPlayer user) {
            if (user.level()!=level || !user.isAlive() || user.isRemoved() || !user.mayBuild()
                    || user.getChatVisibility()!=ChatVisiblity.FULL
                    || !user.isWithinBlockInteractionRange(pos,1.0)) return false;
            var state = level.getBlockState(pos);
            return state.getBlock() instanceof ComputerBlock && state.getValue(ComputerBlock.LIT);
        }
    }

    static void register() {
        PayloadTypeRegistry.serverboundPlay().register(Request.TYPE, Request.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Message.TYPE, Message.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Request.TYPE, (packet, ctx) -> receive(ctx.player(),packet));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> sessions.remove(handler.player));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            sessions.clear();
            history.clear();
        });
    }

    static void open(ServerPlayer user, BlockPos pos) {
        sessions.put(user, new Session(user,pos));
    }

    public static int station(BlockPos pos) {
        return Math.floorMod(pos.hashCode(),9000)+1000;
    }

    public static String clean(String input) {
        return input.replaceAll("[\\p{Cc}\\p{Cf}§\\p{Zl}\\p{Zp}]", "").strip();
    }

    private static void receive(ServerPlayer user, Request packet) {
        var session = sessions.get(user);
        if (session==null) return;
        if (packet.close() || !session.active(user) || !ServerPlayNetworking.canSend(user, Message.TYPE)) {
            sessions.remove(user);
            return;
        }
        if (packet.text().isEmpty()) {
            if (!session.joined) {
                session.joined = true;
                for (var line : history) ServerPlayNetworking.send(user,line);
            }
            return;
        }
        long now = session.level.getGameTime();
        if (!session.joined || now < session.nextPost) return;
        String text = clean(packet.text());
        if (text.isEmpty() || text.length()>LIMIT) return;
        session.nextPost = now+10;
        var line = new Message(user.getUUID(),user.getGameProfile().name(),station(session.pos),text);
        if (history.size()==HISTORY) history.removeFirst();
        history.addLast(line);
        sessions.entrySet().removeIf(e -> !e.getValue().active(e.getKey()));
        sessions.forEach((viewer, room) -> {
            if (room.joined) ServerPlayNetworking.send(viewer,line);
        });
    }
}
