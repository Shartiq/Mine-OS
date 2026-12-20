package pixelpc;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.component.ItemLore;

// Slot order is also the removal order in reverse. Slot zero holds a bare tower.
final class Rig {
    private final List<ItemStack> slots=new ArrayList<>();

    private PcPart part(int index) { return PcPart.of(slots.get(index).getItem()); }
    private PcPart last() { return slots.isEmpty()?null:part(slots.size()-1); }
    boolean empty() { return slots.isEmpty(); }
    boolean ready() { return last()!=null && last().gpu(); }
    int stage() { return ready()?slots.size()+1:slots.size(); }
    int chassis() {
        if (empty()) return 0;
        return switch (net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(slots.getFirst().getItem()).getPath()) {
            case "tower_basic" -> 1;
            case "tower_pro" -> 2;
            default -> 0;
        };
    }
    int chip() { return slots.size()<3?0:part(2).size-1; }
    int card() { return switch (gpu()) { case 8 -> 1; case 16 -> 2; default -> 0; }; }
    int cpu() { return ready()?part(2).size:0; }
    int gpu() { return ready()?last().size:0; }
    int memory() { return slots.stream().map(s->PcPart.of(s.getItem())).filter(p->p!=null && p.ram()).mapToInt(p->p.size).sum(); }
    String hint() {
        return switch (stage()) {
            case 0 -> "case";
            case 1 -> "board";
            case 2 -> "cpu";
            case 3 -> part(1)==PcPart.board_mini?"mini":"ram";
            case 4 -> part(1)==PcPart.board_pro?"more":"gpu";
            case 5 -> "gpu";
            default -> "ready";
        };
    }
    String insert(ItemStack stack) {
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
                for (var p:parts.nonEmptyItemCopyStream().toList())
                    if (p.getCount()!=1 || !trial.insert(p).isEmpty()) return "invalid";
                if (!trial.ready()) return "invalid";
                slots.addAll(trial.slots);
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
                if (part(1)==PcPart.board_mini && p.size>16) return "mini";
            } else if (!p.gpu() || slots.size()<4) return hint();
        }
        slots.add(stack.copyWithCount(1));
        return "";
    }
    ItemStack undo() { return empty()?ItemStack.EMPTY:slots.removeLast(); }
    ItemStack finish() {
        if (!ready()) return ItemStack.EMPTY;
        var tower=slots.getFirst().copy();
        var parts=slots.subList(1,slots.size());
        tower.set(DataComponents.CONTAINER,ItemContainerContents.fromItems(parts));
        var lines=new ArrayList<Component>();
        for (var p:parts) lines.add(p.getHoverName().copy());
        lines.add(Component.literal("RAM "+memory()+" GB  /  VRAM "+gpu()+" GB"));
        tower.set(DataComponents.LORE,new ItemLore(lines));
        slots.clear();
        return tower;
    }
    ItemContainerContents contents() { return ItemContainerContents.fromItems(slots); }
    static Rig load(ItemContainerContents items) {
        var rig=new Rig();
        for (var s:items.nonEmptyItemCopyStream().toList())
            if (s.getCount()!=1 || !rig.insert(s).isEmpty()) return new Rig();
        return rig;
    }
}
