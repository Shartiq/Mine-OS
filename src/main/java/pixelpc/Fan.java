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
        {new Mount(7.98f,11.4f,13.49f,3.92f,0,0),
         new Mount(8.01f,11.34f,3.10f,4.04f,0,180),new Mount(8.01f,6.2f,3.10f,4.04f,0,180)},
        {new Mount(8.05f,10.96f,13.70f,3.65f,0,0)},
        {new Mount(8.06f,11.42f,13.95f,3.63f,0,0),
         new Mount(8.04f,13.36f,8.75f,3.84f,-90,0),new Mount(8.04f,13.36f,12.89f,3.84f,-90,0),
         new Mount(8.29f,5.89f,8.53f,3.84f,90,0),new Mount(8.29f,5.89f,12.53f,3.84f,90,0)}
    };
    public static Mount mount(int chassis,int slot) { return MOUNTS[chassis][slot]; }
    public static int count(int chassis) { return MOUNTS[chassis].length; }
}
