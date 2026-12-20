package net.minecraft.server.level;

import net.minecraft.core.BlockPos;

public final class ServerLevel {
    public Object block;
    public long time;
    public long getGameTime() { return time; }
    public boolean hasChunkAt(BlockPos pos) { return true; }
    public ServerLevel getBlockState(BlockPos pos) { return this; }
    public Object getBlock() { return block; }
}
