package pixelpc;

// Mine-OS ticks (20/s). No sleeping on either the client or server thread.
public record PcSpecs(int cpu,int ram,int gpu,Medium disk,Edition installed) {
    public PcSpecs(int cpu,int ram,int gpu,Medium disk) {
        this(cpu,ram,gpu,disk,ram==4?Edition.RETRO:Edition.STANDARD);
    }
    public Edition system() {
        return installed.needs.supports(this)?installed:retro()?Edition.RETRO:Edition.STANDARD;
    }
    public boolean classic() { return system()==Edition.RETRO; }
    public PcSpecs withSystem(Edition os) { return new PcSpecs(cpu,ram,gpu,disk,os); }
    public static final PcSpecs LEGACY=new PcSpecs(0,8,0,null);
    public static PcSpecs retro(Medium disk) { return new PcSpecs(0,4,0,disk); }
    public boolean retro() { return ram==4; }
    public PcSpecs {
        java.util.Objects.requireNonNull(installed);
        boolean classic=cpu==0 && ram==4 && gpu==0;
        boolean standard=cpu>=0 && cpu<=3 && ram>=8 && ram<=64 && ram%8==0 &&
            (gpu==0 || gpu==4 || gpu==8 || gpu==16);
        if (!classic && !standard) throw new IllegalArgumentException("Invalid PC");
    }
    public int pack() {
        return cpu | (ram<<4) | (gpu<<12) | ((disk==null?0:disk.ordinal()+1)<<20) | ((installed.ordinal()+1)<<24);
    }
    public static PcSpecs unpack(int data) {
        int id=(data>>>20)&15, os=data>>>24;
        if (id>Medium.values().length || os>Edition.values().length) throw new IllegalArgumentException("Invalid disk");
        var pc=new PcSpecs(data&15,(data>>>4)&255,(data>>>12)&255,id==0?null:Medium.values()[id-1]);
        return os==0?pc:pc.withSystem(Edition.values()[os-1]);
    }
    public String processor() { return retro()?"Pixel 486":cpu==0?"Legacy":switch(cpu) { case 1 -> "i3-12100F"; case 2 -> "i5-12400F"; default -> "i7-12700K"; }; }
    public String graphics() { return retro()?"VGA 2D":gpu==0?"iGPU":switch(gpu) { case 4 -> "MCI Aero"; case 8 -> "RTX Dual"; default -> "RTX Trio"; }+" · "+gpu+" GB"; }
    public String storage() { return disk==null?(retro()?"IDE":"ROM"):disk.label(); }

    private int cpuCost() { return retro()?16:switch(cpu) { case 3 -> 2; case 2 -> 4; case 1 -> 7; default -> 10; }; }
    private int ioCost() {
        if (disk==null) return retro()?16:12;
        return (retro()?3:0)+switch(disk) { case hdd_128 -> 10; case hdd_512,hdd_500 -> 8; case hdd_3072 -> 7; case ssd_256 -> 4; case ssd_1024 -> 2; };
    }
    public int bootTicks() { return 12+4*cpuCost()+3*ioCost()-(system()==Edition.LITE?10:0); }
    public int installTicks() { return 10+3*cpuCost()+5*ioCost()-(system()==Edition.PRO?6:0); }
    public int copyTicks(int chars) { return 1+Math.max(1,Math.ceilDiv(chars,256))*ioCost(); }

    public record Load(int cpu,int disk,int gpu,int swap) {
        public int ticks() { return cpu+disk+gpu+swap; }
        public String limit() {
            int max=Math.max(Math.max(cpu,disk),Math.max(gpu,swap));
            return swap==max?"RAM":gpu==max?"GPU":disk==max?"I/O":"CPU";
        }
    }
    public Load launch(boolean game,int used,int required) {
        int swap=Math.min(60,Math.max(0,used+required-ram)*(2+ioCost()/3));
        int video=game && retro()?40:game?switch(gpu) { case 16 -> 3; case 8 -> 10; case 4 -> 19; default -> 28; }:0;
        return new Load(cpuCost()*(game?2:1),ioCost(),system()==Edition.PRO?video/2:video,swap);
    }
}
