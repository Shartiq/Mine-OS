package net.minecraft.client;

// Test-only shell. No connection, player, microphone, graphics device or running world.
public class Minecraft {
    public net.minecraft.client.gui.Font font;
    public net.minecraft.client.multiplayer.ClientLevel level;
    public net.minecraft.client.player.LocalPlayer player;
    public net.minecraft.client.multiplayer.ClientPacketListener getConnection() { return null; }
}
