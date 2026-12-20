package net.minecraft.server.level;

import java.util.*;
import net.minecraft.core.BlockPos;

public final class ServerPlayer {
    private final UUID id=UUID.randomUUID();
    private final ServerLevel level;
    public final List<Object> packets=new ArrayList<>();
    public net.minecraft.world.phys.Vec3 location;
    public net.minecraft.world.phys.Vec3 position() { return location; }
    public BlockPos aim;
    public boolean near=true;
    public ServerPlayer(ServerLevel level) { this.level=level; }
    public ServerLevel level() { return level; }
    public UUID getUUID() { return id; }
    public boolean isAlive() { return true; }
    public boolean isRemoved() { return false; }
    public boolean isSpectator() { return false; }
    public boolean isWithinBlockInteractionRange(BlockPos pos,double range) { return near; }
    public void sendSystemMessage(Object text,boolean overlay) {}
}
