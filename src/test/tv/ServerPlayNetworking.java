package net.fabricmc.fabric.api.networking.v1;

import net.minecraft.server.level.ServerPlayer;

public final class ServerPlayNetworking {
    public static boolean canSend(ServerPlayer player,Object type) { return true; }
    public static void send(ServerPlayer player,Object message) { player.packets.add(message); }
}
