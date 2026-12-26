package pixelpc;

public final class FittingTest {
    private static int sequence(Fitting job,int... points) {
        int state=0;
        for (int i=0;i<points.length;i++) {
            state=job.advance(state,points[i]);
            assert job.progress(state)==i+1;
        }
        assert job.progress(state)==job.total() && job.seated(state);
        for (int i=-1;i<=4;i++) assert job.advance(state,i)==state;
        return state;
    }
    public static void main(String[] args) {
        for (var job:new Fitting[]{Fitting.BOARD,Fitting.COOLER,Fitting.CASE_FAN}) {
            int full=sequence(job,0,0,0,3,3,3,1,2,1,2,1,2);
            for (int i=0;i<4;i++) assert job.turns(full,i)==3;
            assert job.advance(3,0)==3;
        }
        assert Fitting.MEMORY.openClips(3)==0;
        assert Fitting.MEMORY.openClips(7)==3;
        assert Fitting.MEMORY.openClips(15)==2;
        assert Fitting.MEMORY.openClips(23)==1;
        assert Fitting.MEMORY.openClips(31)==0;
        for (int i=0;i<4;i++) {
            int state=3<<(2*i);
            assert Fitting.COOLER.looseCorner(state)==3-i;
            assert Fitting.COOLER.looseCorner(state | (3<<(2*(3-i))))==-1;
            assert Fitting.BOARD.looseCorner(state)==-1;
        }
        int noFans=Cables.ALL^(1<<Cables.SYS);
        assert Cables.missing(noFans,noFans)==-1;
        assert Cables.missing(Cables.ALL,noFans)==Cables.SYS;
        assert Cables.missing(Cables.ALL,Cables.ALL<<Cables.REAR)==Cables.ATX;
        System.out.println("TH-21 latch, cooler and cable diagnostics passed");
        assert ThermalPaste.coverage(0)==0;
        assert ThermalPaste.coverage(1)<ThermalPaste.coverage(ThermalPaste.CENTER);
        assert ThermalPaste.coverage(ThermalPaste.CENTER)<ThermalPaste.coverage(257);
        assert ThermalPaste.coverage(ThermalPaste.CORNERS)==100;
        assert ThermalPaste.coverage(ThermalPaste.ALL)==100;
        for (var fitting:Fitting.values()) {
            if (fitting==Fitting.DOTS) continue;
            int state=0;
            for (int i=0;i<fitting.total();i++) {
                int p=fitting.nextPoint(state);
                assert p>=0;
                state=fitting.advance(state,p);
                assert fitting.progress(state)==i+1;
            }
            assert fitting.nextPoint(state)==-1 && fitting.seated(state);
        }
        System.out.println("TH-25 all automatic fittings reach completion exactly once");
        var m2=Fitting.M2;
        assert m2.advance(0,1)==0 && m2.advance(1,0)==1 && !m2.seated(1) && m2.seated(2);
        sequence(m2,0,1,1,1,1);
        var gpu=Fitting.GPU;
        assert gpu.advance(0,2)==0 && gpu.advance(1,2)==1 && gpu.advance(2,2)==2;
        assert gpu.advance(1,0)==1 && !gpu.seated(3) && gpu.seated(7);
        sequence(gpu,1,0,2,0,1,0,1,0,1);
        sequence(gpu,0,1,2,1,1,1,0,0,0);
        var cpu=Fitting.SOCKET;
        assert cpu.advance(0,2)==0 && cpu.advance(1,0)==1 && cpu.advance(2,0)==2;
        assert !cpu.seated(2) && cpu.seated(3);
        sequence(cpu,0,1,2,0);
        var ram=Fitting.MEMORY;
        assert ram.advance(0,2)==0 && ram.advance(1,2)==1 && ram.advance(2,2)==2;
        assert !ram.seated(3) && ram.seated(7);
        sequence(ram,0,1,2,1,0);
        sequence(ram,1,0,2,0,1);
        System.out.println("TH-12 fasteners, key alignment and independent clips passed");
    }
}
