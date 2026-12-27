package pixelpc;

import net.minecraft.world.item.ItemStack;

// Transient installation shared by the 3D preview and the authoritative bench.
// The real inventory and Rig change only when the last fastening succeeds.
public enum Fitting {
    PSU, BOARD, SOCKET, MEMORY, COOLER, GPU, M2, CASE_FAN, DOTS;
    public static Fitting of(ItemStack stack,int mount) {
        if (Workshop.watts(stack)>0) return PSU;
        if (Fan.model(stack)>0) return mount==Fan.CPU?COOLER:CASE_FAN;
        if (Rig.isSsd(stack)) return M2;
        var part=PcPart.of(stack.getItem());
        if (part==null) return null;
        return part.board()?BOARD:part.cpu()?SOCKET:part.ram()?MEMORY:part.gpu()?GPU:null;
    }
    public boolean screws() { return this==PSU || this==BOARD || this==COOLER || this==CASE_FAN; }
    public int total() { return this==GPU?9:screws()?12:this==SOCKET?4:5; }
    public int progress(int state) {
        if (this==M2) return state;
        if (this==GPU) return Integer.bitCount(state&7)+turns(state,0)+turns(state,1);
        if (!screws()) return this==SOCKET?state:Integer.bitCount(state);
        int count=0;
        for (int i=0;i<4;i++) count+=turns(state,i);
        return count;
    }
    public int turns(int state,int point) {
        if (this==M2) return Math.max(0,state-2);
        return (state>>(2*point+(this==GPU?3:0)))&3; }
    public boolean seated(int state) {
        if (this==M2) return state>=2;
        return screws() || (this==SOCKET?state>=3:(state&4)!=0);
    }
    // Opposing corners must stay within one turn of each other.
    public int looseCorner(int state) {
        if (this!=COOLER) return -1;
        int target=-1,gap=1;
        for (int i=0;i<4;i++) {
            int difference=turns(state,3-i)-turns(state,i);
            if (difference>gap) { target=i; gap=difference; }
        }
        return target;
    }
    public int openClips(int state) {
        return this==MEMORY && seated(state)?(~(state>>3)&3):0;
    }
    public int advance(int state,int point) {
        if (this==DOTS || point<0 || point>3) return state;
        // Engage contacts, press down the free end, then turn the screw three times.
        if (this==M2) return state<5 && point==(state==0?0:1)?state+1:state;
        if (this==GPU) {
            // Bits 0,1: removed covers. Bit 2: seated. Two 2-bit screw counters follow.
            if (point==2) return state==3?7:state;
            if (point>1) return state;
            if (!seated(state)) return state | (1<<point);
            return turns(state,point)==3?state:state+(1<<(3+2*point));
        }
        if (screws()) return turns(state,point)==3?state:state+(1<<(point*2));
        // Lift lever, match the key, seat the CPU, lock lever.
        if (this==SOCKET) return state<4 && point==(state==3?0:state)?state+1:state;
        // Both latches open independently, then the DIMM seats and each end locks.
        if (point==2) return state==3?7:state;
        if (point>1) return state;
        return state | (1<<(point+(seated(state)?3:0)));
    }
    /** Choose only legal transitions, including two independent clips and diagonal screw order. */
    public int nextPoint(int state) {
        if (this==DOTS || progress(state)>=total()) return -1;
        for (int k=0;k<4;k++) {
            int point=switch(k) { case 1 -> 3; case 3 -> 1; default -> k; };
            if (advance(state,point)!=state) return point;
        }
        return -1;
    }
    public Rig preview(Rig rig,ItemStack stack,int caseSlot) {
        var copy=Rig.load(rig.contents());
        if (this==CASE_FAN) copy.mountFan(caseSlot,stack,false);
        else if (this==COOLER) copy.swapFan(Fan.CPU,stack);
        else copy.insert(stack);
        return copy;
    }
}
