package pixelpc;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

public enum Fan {
    fan_frostik, fan_hush, fan_noctis, fan_arc, fan_pearl;
    private static final Fan[] ALL=values();
    Item item;

    public static int model(ItemStack stack) {
        if (!stack.isEmpty()) for (var f:ALL) if (stack.is(f.item)) return f.ordinal()+1;
        return 0;
    }
    public static ItemStack stack(int model) {
        return model>0 && model<=ALL.length?new ItemStack(ALL[model-1].item):ItemStack.EMPTY;
    }

    // Coordinates in the standing north-facing chassis, measured in model pixels.
    public record Mount(float x,float y,float z,float size,float pitch,float yaw) {}
    private static final Mount[][] MOUNTS={
        {new Mount(7.98f,11.4f,14.02f,3.92f,0,0),
         new Mount(8.01f,11.34f,2.50f,4.04f,0,180),new Mount(8.01f,6.2f,2.50f,4.04f,0,180)},
        {new Mount(8.05f,10.96f,13.97f,3.65f,0,0),
         new Mount(8.01f,5.92f,2.42f,3.92f,0,180)},
        {new Mount(8.06f,11.42f,14.46f,3.63f,0,0),
         new Mount(8.04f,13.83f,7.30f,3.84f,-90,0),new Mount(8.04f,13.83f,11.44f,3.84f,-90,0),
         new Mount(8.29f,5.45f,8.53f,3.84f,90,0),new Mount(8.29f,5.45f,12.53f,3.84f,90,0)}
    };
    public static final int CPU=5;
    private static final Mount[] COOLERS={
        new Mount(7.64f,10.44f,11.14f,2.96f,0,-90),
        new Mount(7.64f,10.44f,11.14f,2.96f,0,-90),
        new Mount(7.64f,10.99f,12f,2.96f,0,-90)
    };
    public static Mount mount(int chassis,int slot) { return slot==CPU?COOLERS[chassis]:MOUNTS[chassis][slot]; }
    // F1 is rear. Other mounts are front, or top/top/bottom/bottom on Prism.
    public static int intakes(int chassis) { return chassis==2?0b11000:chassis==1?0b10:0b110; }
    public static boolean intake(int chassis,int slot,int reversed) {
        return ((intakes(chassis)^reversed)&(1<<slot))!=0;
    }
    public static int count(int chassis) { return MOUNTS[chassis].length; }
}
