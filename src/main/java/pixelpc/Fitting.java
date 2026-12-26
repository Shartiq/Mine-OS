package pixelpc;

import net.minecraft.world.item.ItemStack;

// Transient installation shared by the 3D preview and the authoritative bench.
// The real inventory and Rig change only when the last fastening succeeds.
public enum Fitting {
    BOARD, SOCKET, MEMORY, COOLER, DOTS;
    public static Fitting of(ItemStack stack,int mount) {
        if (Fan.model(stack)>0) return mount==Fan.CPU?COOLER:null;
        var part=PcPart.of(stack.getItem());
        if (part==null) return null;
        return part.board()?BOARD:part.cpu()?SOCKET:part.ram()?MEMORY:null;
    }
    public boolean screws() { return this==BOARD || this==COOLER; }
    public int total() { return screws()?12:this==SOCKET?4:5; }
    public int progress(int state) {
        if (!screws()) return this==SOCKET?state:Integer.bitCount(state);
        int count=0;
        for (int i=0;i<4;i++) count+=turns(state,i);
        return count;
    }
    public int turns(int state,int point) { return (state>>(2*point))&3; }
    public boolean seated(int state) {
        return screws() || (this==SOCKET?state>=3:(state&4)!=0);
    }
    public int advance(int state,int point) {
        if (this==DOTS || point<0 || point>3) return state;
        if (screws()) return turns(state,point)==3?state:state+(1<<(point*2));
        // Lift lever, match the key, seat the CPU, lock lever.
        if (this==SOCKET) return state<4 && point==(state==3?0:state)?state+1:state;
        // Both latches open independently, then the DIMM seats and each end locks.
        if (point==2) return state==3?7:state;
        if (point>1) return state;
        return state | (1<<(point+(seated(state)?3:0)));
    }
    public Rig preview(Rig rig,ItemStack stack) {
        var copy=Rig.load(rig.contents());
        if (this==COOLER) copy.swapFan(Fan.CPU,stack);
        else copy.insert(stack);
        return copy;
    }
}
