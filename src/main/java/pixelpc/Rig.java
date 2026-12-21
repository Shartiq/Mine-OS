package pixelpc;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.component.ItemLore;

// Slot order is also the removal order in reverse. Slot zero holds a bare tower.
public final class Rig {
    private final ItemStack[] fans={ItemStack.EMPTY,ItemStack.EMPTY,ItemStack.EMPTY,ItemStack.EMPTY,ItemStack.EMPTY,ItemStack.EMPTY};
    public int fanCount() { return empty()?0:Fan.count(chassis()); }
    public boolean mountAvailable(int i) {
        return i==Fan.CPU?size()>=3:i>=0 && i<fanCount();
    }
    public boolean canFinish() { return ready() && !fans[Fan.CPU].isEmpty(); }
    int boardTier() {
        return size()<2?0:part(1)==PcPart.board_mini?1:part(1)==PcPart.board_plus?2:3;
    }
    public int visuals() {
        int bits=fanMask();
        bits|=boardTier()<<18;
        for(int i=3;i<size() && part(i).ram();i++)
            bits|=(part(i).size==8?1:part(i).size==16?2:3)<<(20+2*(i-3));
        return bits;
    }
    public ItemStack fan(int i) { return fans[i]; }
    public int fanMask() {
        int bits=0;
        for (int i=0;i<fans.length;i++) bits|=Fan.model(fans[i])<<(i*3);
        return bits;
    }
    public ItemStack component(int i) { return i>=0 && i<slots.size()?slots.get(i):ItemStack.EMPTY; }
    public int size() { return slots.size(); }
    public boolean fits(ItemStack item) {
        if (item.isEmpty()) return false;
        if (Fan.model(item)>0) return fanCount()>0;
        var copy=new Rig();
        copy.slots.addAll(slots);
        return copy.insert(item).isEmpty();
    }
    public static boolean supported(ItemStack item) {
        return Fan.model(item)>0 || PcPart.of(item.getItem())!=null
            || net.minecraft.world.level.block.Block.byItem(item.getItem()) instanceof Hardware.Tower;
    }
    public boolean graphics(ItemStack item) {
        var p=PcPart.of(item.getItem());
        return p!=null && p.gpu();
    }
    ItemStack swapFan(int i,ItemStack stack) {
        if (!mountAvailable(i) || !stack.isEmpty() && Fan.model(stack)==0)
            throw new IllegalArgumentException("Invalid case fan");
        var old=fans[i];
        fans[i]=stack.copyWithCount(1);
        return old;
    }
    private final List<ItemStack> slots=new ArrayList<>();

    private PcPart part(int index) { return PcPart.of(slots.get(index).getItem()); }
    private PcPart last() { return slots.isEmpty()?null:part(slots.size()-1); }
    public boolean empty() { return slots.isEmpty(); }
    public boolean ready() { return last()!=null && last().gpu(); }
    public int stage() { return ready()?slots.size()+1:slots.size(); }
    public int chassis() {
        if (empty()) return 0;
        return switch (net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(slots.getFirst().getItem()).getPath()) {
            case "tower_basic" -> 1;
            case "tower_pro" -> 2;
            default -> 0;
        };
    }
    public int chip() { return slots.size()<3?0:part(2).size-1; }
    public int card() { return switch (gpu()) { case 8 -> 1; case 16 -> 2; default -> 0; }; }
    int cpu() { return ready()?part(2).size:0; }
    int gpu() { return ready()?last().size:0; }
    public int memory() { return slots.stream().map(s->PcPart.of(s.getItem())).filter(p->p!=null && p.ram()).mapToInt(p->p.size).sum(); }
    public String hint() {
        return switch (stage()) {
            case 0 -> "case";
            case 1 -> "board";
            case 2 -> "cpu";
            case 3 -> part(1)==PcPart.board_mini?"mini":"ram";
            case 4 -> part(1).size==2?"more":"gpu";
            case 5 -> "gpu";
            default -> canFinish()?"ready":"cooler";
        };
    }
    public String insert(ItemStack stack) {
        if (stack.isEmpty()) return hint();
        if (empty()) {
            if (!(net.minecraft.world.level.block.Block.byItem(stack.getItem()) instanceof Hardware.Tower)) return "case";
            var parts=stack.get(DataComponents.CONTAINER);
            if (parts!=null) {
                var bare=stack.copyWithCount(1);
                bare.remove(DataComponents.CONTAINER);
                bare.remove(DataComponents.LORE);
                var trial=new Rig();
                trial.slots.add(bare);
                if (!trial.restore(parts,5) || !trial.ready()) return "invalid";
                slots.addAll(trial.slots);
                System.arraycopy(trial.fans,0,fans,0,fans.length);
                return "";
            }
        } else {
            var p=PcPart.of(stack.getItem());
            if (p==null || ready()) return hint();
            if (slots.size()==1) {
                if (!p.board()) return "board";
            } else if (slots.size()==2) {
                if (!p.cpu()) return "cpu";
            } else if (p.ram()) {
                if (slots.size()-3>=part(1).size) return "full";
                if (part(1)!=PcPart.board_pro && p.size>16) return part(1)==PcPart.board_mini?"mini":"plus";
            } else if (!p.gpu() || slots.size()<4) return hint();
        }
        slots.add(stack.copyWithCount(1));
        return "";
    }
    ItemStack undo() {
        if (slots.size()==3 && !fans[Fan.CPU].isEmpty()) return swapFan(Fan.CPU,ItemStack.EMPTY);
        if (slots.size()==1) for (int i=fanCount()-1;i>=0;i--)
            if (!fans[i].isEmpty()) return swapFan(i,ItemStack.EMPTY);
        return empty()?ItemStack.EMPTY:slots.removeLast();
    }
    ItemStack finish() {
        if (!canFinish()) return ItemStack.EMPTY;
        var tower=slots.getFirst().copy();
        tower.set(DataComponents.CONTAINER,pack(1));
        var lines=new ArrayList<Component>();
        for (var p:slots.subList(1,slots.size())) lines.add(p.getHoverName().copy());
        for (int i=0;i<fanCount();i++) if (!fans[i].isEmpty())
            lines.add(Component.literal("F"+(i+1)+"  ").append(fans[i].getHoverName()));
        lines.add(Component.literal("CPU  ").append(fans[Fan.CPU].getHoverName()));
        lines.add(Component.literal("RAM "+memory()+" GB  /  VRAM "+gpu()+" GB"));
        tower.set(DataComponents.LORE,new ItemLore(lines));
        slots.clear();
        java.util.Arrays.fill(fans,ItemStack.EMPTY);
        return tower;
    }
    // Keep the legacy variable-length core. Optional fan mounts use fixed indices after it.
    private ItemContainerContents pack(int start) {
        var items=new ArrayList<>(slots.subList(start,slots.size()));
        if (fanMask()!=0) {
            while (items.size()<6-start) items.add(ItemStack.EMPTY);
            items.addAll(java.util.Arrays.asList(fans));
        }
        return ItemContainerContents.fromItems(items);
    }
    ItemContainerContents contents() { return pack(0); }
    private boolean restore(ItemContainerContents items,int core) {
        int index=0;
        boolean gap=false;
        for (var stack:items.allItemsCopyStream().toList()) {
            int slot=index++-core;
            if (stack.isEmpty()) { if (slot<0) gap=true; continue; }
            if (stack.getCount()!=1) return false;
            if (slot<0) {
                if (gap || stack.has(DataComponents.CONTAINER) || !insert(stack).isEmpty()) return false;
            } else {
                if (!mountAvailable(slot) || Fan.model(stack)==0) return false;
                swapFan(slot,stack);
            }
        }
        return true;
    }
    public static Rig load(ItemContainerContents items) {
        var rig=new Rig();
        return rig.restore(items,6)?rig:new Rig();
    }
}
