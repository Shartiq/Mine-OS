package pixelpc.cinema;

import net.minecraft.core.BlockPos;

// The test cinema as commands. A dedicated server loads this class too, so nothing of the client belongs here.
public final class CinemaRoom {
    private CinemaRoom() {}
    public static final BlockPos PROJECTOR=new BlockPos(12,-51,22);
    public static final String[] LINES={
        "gamerule advance_time false","time set midnight","difficulty peaceful","gamerule spawn_mobs false","gamerule advance_weather false",
        "fill -2 -61 -2 25 -48 31 minecraft:black_concrete","fill 0 -60 0 23 -50 29 minecraft:air",
        "fill 0 -61 0 23 -61 29 minecraft:gray_wool","fill -1 -60 0 -1 -50 29 minecraft:brown_terracotta","fill 24 -60 0 24 -50 29 minecraft:brown_terracotta",
        "fill 4 -59 0 19 -51 0 pixelpc:cinema_screen[facing=south]",
        "setblock 12 -51 22 pixelpc:projector[facing=north,hanging=true]",
        "setblock 2 -60 2 pixelpc:cinema_tower[facing=south,half=lower]","setblock 2 -59 2 pixelpc:cinema_tower[facing=south,half=upper]",
        "setblock 21 -60 2 pixelpc:cinema_tower[facing=south,half=lower]","setblock 21 -59 2 pixelpc:cinema_tower[facing=south,half=upper]",
        "setblock 11 -60 1 pixelpc:cinema_center[facing=south]","setblock 5 -60 1 pixelpc:cinema_sub[facing=south]",
        "setblock 0 -57 12 pixelpc:cinema_surround[facing=east]","setblock 23 -57 12 pixelpc:cinema_surround[facing=west]",
        "setblock 0 -57 19 pixelpc:cinema_surround[facing=east]","setblock 23 -57 19 pixelpc:cinema_surround[facing=west]",
        "fill 5 -60 14 18 -60 14 minecraft:red_nether_brick_stairs[facing=south]","fill 5 -60 17 18 -60 17 minecraft:red_nether_brick_stairs[facing=south]"};
}
