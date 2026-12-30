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
    public static final int PASTE_VISIBLE=1<<24;
    private ItemStack ssd=ItemStack.EMPTY;
    public static boolean isSsd(ItemStack stack) {
        var model=DriveBay.models.get(stack.getItem());
        return model==Medium.ssd_256 || model==Medium.ssd_1024;
    }
    public ItemStack ssd() { return ssd; }
    ItemStack takeSsd() {
        var previous=ssd;
        ssd=ItemStack.EMPTY;
        return previous;
    }
    public static final int FLOW_SHIFT=25;
    // Bits 25..29 store fan direction. Bits 30..31 identify the installed PSU trim.
    public static final int SUPPLY_SHIFT=30;
    private int reversed;
    public int reversed() { return reversed; }
    public boolean intake(int slot) { return Fan.intake(chassis(),slot,reversed); }
    // A missing board tag denotes a legacy build with automatic wiring.
    private int wiring=-1;
    private ItemStack supply=ItemStack.EMPTY;
    private boolean standard;
    public ItemStack supply() { return supply; }
    public int watts() { return supply.isEmpty()?(standard?300:750):Workshop.watts(supply); }
    public int demand(int cpuLoad,int gpuLoad) {
        int processor=size()>=3?part(2).size:0;
        int base=40+processor*30+gpu()*11+memory()/4+(ssd.isEmpty()?0:6);
        for (var fan:fans) if (!fan.isEmpty()) base+=4;
        return base+processor*Math.clamp(cpuLoad,0,100)/4+gpu()*Math.clamp(gpuLoad,0,100)/10;
    }
    public String post(boolean stress) {
        if (size()<2) return "B01";
        if (size()<3) return "C02";
        if (memory()==0) return "M03";
        if (!ready()) return "V01";
        if (!canFinish()) return "C03";
        int missing=Cables.missing(required(),cables());
        if (missing>=0) return Cables.fault(missing);
        if (demand(0,0)>watts()) return "P06";
        return stress && demand(100,100)>watts()?"P07":"";
    }
    ItemStack takeSupply() {
        var old=supply;
        supply=ItemStack.EMPTY;
        if (!old.isEmpty()) wiring=0;
        return old;
    }
    public int required() { return (fanMask()&0x7fff)==0?Cables.ALL^(1<<Cables.SYS):Cables.ALL; }
    public int cables() { return wiring<0?required()*(1+(1<<Cables.REAR)):wiring; }
    public int visibleCables() { return canFinish()?cables():0; }
    public boolean wired() { return (cables()&required())==required(); }
    void startWiring() { standard=true; wiring=0; }
    boolean connect(int plug,int socket,int mode) {
        if (!canFinish()) return false;
        int next=Cables.change(cables(),required(),plug,socket,mode);
        if (next==cables()) return false;
        wiring=next;
        return true;
    }
    void unplug(int index) {
        if (wiring>=0) wiring=Cables.remove(wiring,index);
    }
    private int paste;
    public int pasteMask() { return paste; }
    public int coverage() { return ThermalPaste.coverage(paste); }
    boolean brush(int point) {
        if (!canMountCooler() || point<0 || point>=9 || (paste&(1<<point))==0) return false;
        paste&=~(1<<point);
        return true;
    }
    boolean applyPaste(int mask,int available) {
        if (!canMountCooler() || mask<=0 || mask>ThermalPaste.ALL || (paste&mask)!=0
                || Integer.bitCount(mask)>available) return false;
        paste|=mask;
        return true;
    }
    public static boolean syringe(ItemStack stack) { return stack.is(PixelPC.paste); }
    public boolean needsPaste() { return size()>=3 && fans[Fan.CPU].isEmpty() && paste==0; }
    public boolean canMountCooler() { return size()>=3 && fans[Fan.CPU].isEmpty(); }
    public boolean dryCooler() { return !fans[Fan.CPU].isEmpty() && paste==0; }
    public int fanCount() { return empty()?0:Fan.count(chassis()); }
    public boolean mountAvailable(int i) {
        return i==Fan.CPU?size()>=3:i>=0 && i<fanCount();
    }
    public boolean canFinish() { return ready() && !fans[Fan.CPU].isEmpty(); }
    int boardTier() {
        return size()<2?0:part(1)==PcPart.board_mini?1:part(1)==PcPart.board_plus?2:3;
    }
    public int visuals() {
        int bits=fanMask() | (reversed<<FLOW_SHIFT) | (paste!=0 && canMountCooler()?PASTE_VISIBLE:0);
        bits|=boardTier()<<18;
        if (!supply.isEmpty()) bits|=(watts()==450?1:2)<<SUPPLY_SHIFT;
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
        if (Workshop.watts(item)>0) return size()>=2 && supply.isEmpty();
        if (isSsd(item)) return size()>=2 && ssd.isEmpty();
        if (syringe(item)) return needsPaste();
        if (Fan.model(item)>0) return fanCount()>0;
        var copy=new Rig();
        copy.slots.addAll(slots);
        return copy.insert(item).isEmpty();
    }
    public static boolean supported(ItemStack item) {
        return syringe(item) || Fan.model(item)>0 || PcPart.of(item.getItem())!=null
            || net.minecraft.world.level.block.Block.byItem(item.getItem()) instanceof Hardware.Tower;
    }
    public boolean graphics(ItemStack item) {
        var p=PcPart.of(item.getItem());
        return p!=null && p.gpu();
    }
    ItemStack swapFan(int i,ItemStack stack) {
        if (!mountAvailable(i) || !stack.isEmpty() && Fan.model(stack)==0)
            throw new IllegalArgumentException("Invalid case fan");
        if (i==Fan.CPU) {
            if (!stack.isEmpty() && !canMountCooler()) throw new IllegalArgumentException("Remove cooler first");
            if (stack.isEmpty()) paste=0;
        }
        reversed&=~(1<<i);
        var old=fans[i];
        fans[i]=stack.copyWithCount(1);
        return old;
    }
    public ItemStack mountFan(int slot,ItemStack stack,boolean flip) {
        if (slot<0 || slot>=fanCount() || stack.isEmpty()) throw new IllegalArgumentException("Case mount");
        var old=swapFan(slot,stack);
        if (flip) reversed|=1<<slot;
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
    public int memorySlots() { return size()<2?0:part(1).size; }
    public int memory() { return slots.stream().map(s->PcPart.of(s.getItem())).filter(p->p!=null && p.ram()).mapToInt(p->p.size).sum(); }
    public String hint() {
        return switch (stage()) {
            case 0 -> "case";
            case 1 -> "board";
            case 2 -> "cpu";
            case 3 -> part(1)==PcPart.board_mini?"mini":"ram";
            case 4 -> part(1).size==2?"more":"gpu";
            case 5 -> "gpu";
            default -> canFinish()?"ready":needsPaste()?"paste":"cooler";
        };
    }
    public String insert(ItemStack stack) {
        if (stack.isEmpty()) return hint();
        if (Workshop.watts(stack)>0) {
            if (!fits(stack)) return "changed";
            supply=stack.copyWithCount(1);
            wiring=0;
            return "";
        }
        if (isSsd(stack)) {
            if (size()<2 || !ssd.isEmpty()) return "changed";
            ssd=stack.copyWithCount(1);
            return "";
        }
        if (syringe(stack)) {
            if (size()<3) return "cpu";
            if (!needsPaste()) return "pasted";
            paste=ThermalPaste.CENTER;
            return "";
        }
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
                wiring=trial.wiring;
                standard=trial.standard;
                supply=trial.supply;
                reversed=trial.reversed;
                paste=trial.paste;
                ssd=trial.ssd;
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
        if (size()==2 && !supply.isEmpty()) return takeSupply();
        if (size()==2 && !ssd.isEmpty()) return takeSsd();
        if (slots.size()==3 && !fans[Fan.CPU].isEmpty()) return swapFan(Fan.CPU,ItemStack.EMPTY);
        if (slots.size()==1) for (int i=fanCount()-1;i>=0;i--)
            if (!fans[i].isEmpty()) return swapFan(i,ItemStack.EMPTY);
        if (ready()) unplug(Cables.GPU);
        if (size()==2) { wiring=-1; standard=false; }
        if (size()==3) paste=0;
        return empty()?ItemStack.EMPTY:slots.removeLast();
    }
    ItemStack finish() {
        if (!post(false).isEmpty()) return ItemStack.EMPTY;
        var tower=slots.getFirst().copy();
        tower.set(DataComponents.CONTAINER,pack(1));
        var lines=new ArrayList<Component>();
        for (var p:slots.subList(1,slots.size())) lines.add(p.getHoverName().copy());
        for (int i=0;i<fanCount();i++) if (!fans[i].isEmpty())
            lines.add(Component.literal("F"+(i+1)+"  ").append(fans[i].getHoverName()));
        lines.add(Component.literal("CPU  ").append(fans[Fan.CPU].getHoverName()));
        lines.add(Component.literal("RAM "+memory()+" GB  /  VRAM "+gpu()+" GB"));
        if (dryCooler()) lines.add(Component.translatable("gui.pixelpc.bios.noPaste"));
        if (!ssd.isEmpty()) lines.add(Component.literal("M.2  ").append(ssd.getHoverName()));
        ssd=ItemStack.EMPTY;
        lines.add(Component.literal("PSU  "+watts()+" W"));
        supply=ItemStack.EMPTY;
        standard=false;
        tower.set(DataComponents.LORE,new ItemLore(lines));
        paste=0;
        wiring=-1;
        reversed=0;
        slots.clear();
        java.util.Arrays.fill(fans,ItemStack.EMPTY);
        return tower;
    }
    // Keep the legacy variable-length core. Optional fan mounts use fixed indices after it.
    private ItemContainerContents pack(int start) {
        var items=new ArrayList<>(slots.subList(start,slots.size()));
        if (size()>=2 && wiring>=0) {
            var board=items.get(1-start).copy();
            net.minecraft.world.item.component.CustomData.update(DataComponents.CUSTOM_DATA,board,
                tag->{ tag.putInt("pixelpc_wiring",wiring); tag.putBoolean("pixelpc_standard",standard); });
            items.set(1-start,board);
        }
        // Only the serialized CPU copy carries this flag. Legacy installed coolers
        // have no marker and retain their original thermal contact.
        if (size()>=3) {
            var cpu=items.get(2-start).copy();
            net.minecraft.world.item.component.CustomData.update(DataComponents.CUSTOM_DATA,cpu,
                tag->tag.putInt("pixelpc_dots",paste));
            items.set(2-start,cpu);
        }
        if (fanMask()!=0 || !ssd.isEmpty() || !supply.isEmpty()) {
            while (items.size()<6-start) items.add(ItemStack.EMPTY);
            for (int i=0;i<fans.length;i++) {
                var fan=fans[i];
                if ((reversed&(1<<i))!=0) {
                    fan=fan.copy();
                    net.minecraft.world.item.component.CustomData.update(DataComponents.CUSTOM_DATA,fan,
                        tag->tag.putBoolean("pixelpc_reversed",true));
                }
                items.add(fan);
            }
            if (!ssd.isEmpty() || !supply.isEmpty()) items.add(ssd);
            if (!supply.isEmpty()) items.add(supply);
        }
        return ItemContainerContents.fromItems(items);
    }
    ItemContainerContents contents() { return pack(0); }
    private boolean restore(ItemContainerContents items,int core) {
        int index=0;
        boolean gap=false,marked=false;
        for (var stack:items.allItemsCopyStream().toList()) {
            int slot=index++-core;
            if (stack.isEmpty()) { if (slot<0) gap=true; continue; }
            if (stack.getCount()!=1) return false;
            if (slot<0) {
                if (gap || Workshop.watts(stack)>0 || isSsd(stack) || stack.has(DataComponents.CONTAINER) || !insert(stack).isEmpty()) return false;
                if (size()==2 && stack.has(DataComponents.CUSTOM_DATA)) {
                    var data=stack.get(DataComponents.CUSTOM_DATA).copyTag();
                    if (data.contains("pixelpc_wiring")) {
                        standard=data.getBooleanOr("pixelpc_standard",false);
                        wiring=data.getIntOr("pixelpc_wiring",0)&((1<<(3*Cables.COUNT))-1);
                        net.minecraft.world.item.component.CustomData.update(DataComponents.CUSTOM_DATA,slots.get(1),
                            tag->{tag.remove("pixelpc_wiring");tag.remove("pixelpc_standard");});
                    }
                }
                if (size()==3 && stack.has(DataComponents.CUSTOM_DATA)) {
                    var cpu=slots.get(2);
                    var tag=cpu.get(DataComponents.CUSTOM_DATA).copyTag();
                    marked=tag.contains("pixelpc_dots") || tag.contains("pixelpc_paste");
                    int legacy=tag.getBooleanOr("pixelpc_paste",false)?ThermalPaste.CORNERS:0;
                    paste=tag.getIntOr("pixelpc_dots",legacy)&ThermalPaste.ALL;
                    if (marked) net.minecraft.world.item.component.CustomData.update(DataComponents.CUSTOM_DATA,cpu,
                        data->{ data.remove("pixelpc_paste"); data.remove("pixelpc_dots"); });
                }
            } else if (slot==fans.length+1) {
                if (size()<2 || Workshop.watts(stack)==0) return false;
                supply=stack;
            } else if (slot==fans.length) {
                if (!isSsd(stack) || !insert(stack).isEmpty()) return false;
            } else {
                if (!mountAvailable(slot) || Fan.model(stack)==0) return false;
                // Previously installed coolers remain valid in older saves.
                if (slot==Fan.CPU && !marked) paste=ThermalPaste.CORNERS;
                swapFan(slot,stack);
                if (slot<Fan.CPU && stack.has(DataComponents.CUSTOM_DATA)
                        && stack.get(DataComponents.CUSTOM_DATA).copyTag().getBooleanOr("pixelpc_reversed",false)) {
                    reversed|=1<<slot;
                    net.minecraft.world.item.component.CustomData.update(DataComponents.CUSTOM_DATA,fans[slot],
                        data->data.remove("pixelpc_reversed"));
                }
            }
        }
        return true;
    }
    public static Rig load(ItemContainerContents items) {
        var rig=new Rig();
        return rig.restore(items,6)?rig:new Rig();
    }
}
