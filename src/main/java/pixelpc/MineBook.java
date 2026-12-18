package pixelpc;

enum MineBook {
    GO(new PcSpecs(1,8,4,Medium.hdd_128),100,10,2),
    ONE(new PcSpecs(2,16,8,Medium.ssd_256),150,7,3),
    PRO(new PcSpecs(3,32,16,Medium.ssd_1024),205,5,4);

    final PcSpecs specs;
    private final int performance, rise, secondsPerTenth;

    MineBook(PcSpecs specs,int performance,int rise,int secondsPerTenth) {
        this.specs=specs;
        this.performance=performance;
        this.rise=rise;
        this.secondsPerTenth=secondsPerTenth;
    }

    // Task Manager reports utilization relative to the installed CPU and GPU.
    int next(int current,int load,int seconds) {
        int work=Math.clamp(load,0,200)*performance/100;
        int target=Math.min(1000,320+work*7+seconds/secondsPerTenth);
        return current>target?Math.max(target,current-20):Math.min(target,current+rise);
    }

    // Tenths of a degree. Advance unused time lazily, even while the block is an item.
    static final class Heat {
        private int value=320, activeSeconds;
        int duration() { return activeSeconds; }
        private long last=-1;
        private boolean tripped;

        int raw() { return value; }
        int degrees() { return value/10; }
        long time() { return last; }
        boolean locked() { return tripped; }

        void restore(int saved,long tick,boolean lock,int duration) {
            activeSeconds=Math.clamp(duration,0,2800);
            value=Math.clamp(saved,320,1000);
            last=tick;
            tripped=value==1000 || lock && value>650;
        }

        void cool(long now) {
            if (last<0 || now<last) last=now;
            long seconds=(now-last)/20;
            value=Math.max(320,value-40*(int)Math.min(20,seconds));
            activeSeconds=Math.max(0,activeSeconds-160*(int)Math.min(20,seconds));
            last+=seconds*20;
            if (value<=650) tripped=false;
        }

        void sample(MineBook model,int load,long now) {
            if (last>=0 && now-last>=40) cool(now-20);
            last=now;
            // An unattended login screen does not count as desktop use.
            if (load>0) activeSeconds=Math.min(2800,activeSeconds+1);
            else activeSeconds=Math.max(0,activeSeconds-160);
            value=model.next(value,load,activeSeconds);
            if (value==1000) tripped=true;
        }
    }
}
