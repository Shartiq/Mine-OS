package pixelpc;

import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

public final class ThermalPaste {
    private ThermalPaste() {}
    public static final int CAPACITY=16, ALL=511, CORNERS=325, CENTER=16;
    // The same 36x36 contact map drives cooling and the workbench animation.
    public static final int SIZE=36;
    public static int x(int i) { return 9+9*(i%3); }
    public static int y(int i) { return 9+9*(i/3); }
    public static int distanceSquared(int mask,int x,int y) {
        int best=100000;
        for (int bits=mask&ALL;bits!=0;bits&=bits-1) {
            int i=Integer.numberOfTrailingZeros(bits);
            int dx=x-x(i),dy=y-y(i);
            best=Math.min(best,dx*dx+dy*dy);
        }
        return best;
    }
    public static final int RADIUS=13;
    private static final int[] coverage=new int[ALL+1];
    static {
        for(int mask=1;mask<=ALL;mask++) {
            int covered=0;
            for(int y=0;y<SIZE;y++) for(int x=0;x<SIZE;x++)
                if (distanceSquared(mask,x,y)<=RADIUS*RADIUS) covered++;
            coverage[mask]=covered*100/(SIZE*SIZE);
        }
    }
    public static int coverage(int mask) { return coverage[mask&ALL]; }
    public static int remaining(ItemStack syringe) {
        return syringe.isEmpty()?0:Math.clamp(CAPACITY-syringe.getDamageValue(),0,CAPACITY);
    }
    // Full syringes can still be stacked in old worlds. Split only the one in use.
    static void spend(ItemStack syringe,int amount,ServerPlayer player) {
        if (player.isCreative()) return;
        int left=remaining(syringe)-amount;
        if (left<=0) { syringe.shrink(1); return; }
        // Keep the opened syringe in the selected slot for the next application.
        var unopened=syringe.getCount()>1?syringe.split(syringe.getCount()-1):ItemStack.EMPTY;
        syringe.set(DataComponents.MAX_STACK_SIZE,1);
        syringe.set(DataComponents.MAX_DAMAGE,CAPACITY);
        syringe.set(DataComponents.DAMAGE,CAPACITY-left);
        syringe.set(DataComponents.LORE,new ItemLore(List.of(Component.translatable("gui.pixelpc.pc.workshop.doses")
            .append(" "+left+" / "+CAPACITY))));
        if (!unopened.isEmpty() && !player.addItem(unopened)) player.drop(unopened,false);
    }
}
