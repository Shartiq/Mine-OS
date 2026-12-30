package pixelpc;

public final class TowerCoolingTest {
    private static final PcSpecs PC=new PcSpecs(3,32,16,Medium.ssd_1024);
    private static final int ARC=149796;

    private static int run(int fans,int duty) {
        var c=new TowerCooling();
        assert c.configure(true,duty) && c.configure(false,duty);
        for (int i=0;i<60;i++) c.sample(PC,fans,TowerCooling.Load.FULL,i*20);
        var s=TowerCooling.Status.read(c.wire(fans,0));
        assert s.disk()>29 && s.ram()>30;
        return s.peak();
    }
    private static TowerCooling.Status stress(TowerCooling cooling,long start) {
        for (int i=0;i<60;i++) cooling.sample(PC,ARC,TowerCooling.Load.FULL,start+i*20);
        return TowerCooling.Status.read(cooling.wire(ARC,0));
    }
    private static void maintenance() {
        var tower=new TowerCooling();
        tower.restore("32 32 30 29 100 100 -1 0 30 70 100 30 70 100 0 0");
        var initial=TowerCooling.Status.read(tower.wire(ARC,0));
        assert initial.dust()==0 && initial.pasteWear()==0 && !initial.needsService();
        var clean=stress(tower,0);
        tower.power(false,1200);
        tower.power(true,200000);
        var idle=TowerCooling.Status.read(tower.wire(ARC,0));
        assert idle.dust()==1 && idle.pasteWear()==0;
        var saved=new TowerCooling();
        saved.restore(tower.save());
        saved.updateWear(300000);
        var due=TowerCooling.Status.read(saved.wire(ARC,0));
        assert due.needsService() && due.dust()==100 && due.pasteWear()==70;
        assert !saved.service("invalid",300000);
        var worn=stress(saved,300000);
        assert worn.cpu()>clean.cpu() && worn.gpu()>clean.gpu();
        assert saved.service("clean",301200);
        var cleaned=stress(saved,301200);
        assert cleaned.dust()==1 && cleaned.pasteWear()>70 && cleaned.needsService();
        assert cleaned.gpu()==clean.gpu() && cleaned.cpu()>clean.cpu() && cleaned.cpu()<worn.cpu();
        assert saved.service("repaste",302400);
        var restored=stress(saved,302400);
        assert !restored.needsService() && restored.cpu()==clean.cpu() && restored.gpu()==clean.gpu();
        assert restored.cpuSetting()==100 && restored.caseSetting()==100;
        System.out.printf("CPU/GPU °C: fresh %d/%d, worn %d/%d, cleaned %d/%d, repasted %d/%d%n",
            clean.cpu(),clean.gpu(),worn.cpu(),worn.gpu(),cleaned.cpu(),cleaned.gpu(),restored.cpu(),restored.gpu());
    }
    private static void dryCooler() {
        var cooling=new TowerCooling();
        cooling.configure(true,100);
        cooling.configure(false,100);
        for (int i=0;i<60;i++) cooling.sample(PC,ARC,TowerCooling.Load.IDLE,i*20,true);
        var idle=TowerCooling.Status.read(cooling.wire(ARC,0,true));
        assert idle.missingPaste() && idle.needsService() && idle.peak()<TowerCooling.THROTTLE;
        String baseline=cooling.save();
        var fresh=stress(cooling,1200);
        cooling.restore(baseline);
        for (int i=0;i<60;i++) cooling.sample(PC,ARC,TowerCooling.Load.FULL,1200+i*20,true);
        var dry=TowerCooling.Status.read(cooling.wire(ARC,0,true));
        var partial=new TowerCooling();
        partial.restore(baseline);
        for (int i=0;i<60;i++) partial.sample(PC,ARC,TowerCooling.Load.FULL,1200+i*20,ThermalPaste.coverage(ThermalPaste.CENTER));
        var center=TowerCooling.Status.read(partial.wire(ARC,0));
        assert fresh.cpu()<center.cpu() && center.cpu()<dry.cpu();
        System.out.printf("TH-13 CPU full/center/dry %d/%d/%d%n",fresh.cpu(),center.cpu(),dry.cpu());
        assert fresh.peak()<TowerCooling.THROTTLE && !fresh.missingPaste();
        assert dry.cpu()>=TowerCooling.THROTTLE && !cooling.locked() && dry.gpu()==fresh.gpu();
        assert cooling.service("repaste",2400);
        var restored=stress(cooling,2400);
        assert restored.cpu()==fresh.cpu() && !restored.missingPaste();
        System.out.printf("TH-11 CPU: idle dry %d, fresh %d, dry %d, restored %d, GPU %d%n",
            idle.cpu(),fresh.cpu(),dry.cpu(),restored.cpu(),dry.gpu());
    }
    private static int[] flowTest(int reversed,int cables) {
        var c=new TowerCooling();
        c.configure(true,100);
        c.configure(false,100);
        for (int i=0;i<60;i++) c.sample(PC,ARC,TowerCooling.Load.FULL,i*20,100,2,reversed,cables);
        var s=TowerCooling.Status.read(c.wire(ARC,0));
        return new int[]{s.cpu(),s.gpu()};
    }
    public static void main(String[] args) {
        var balanced=flowTest(0,0);
        var intake=flowTest(7,0);
        var exhaust=flowTest(24,0);
        for (int i=0;i<2;i++) assert balanced[i]<intake[i] && balanced[i]<exhaust[i];
        System.out.printf("TH-17 CPU/GPU balanced %d/%d intake %d/%d exhaust %d/%d%n",
            balanced[0],balanced[1],intake[0],intake[1],exhaust[0],exhaust[1]);
        int mask=Cables.ALL;
        assert Cables.change(0,mask,0,1,0)==0;
        assert Cables.change(0,mask,0,0,2)==0;
        assert Cables.change(0,mask^32,5,5,1)==0;
        var loose=flowTest(0,mask);
        var rear=flowTest(0,mask|(mask<<Cables.REAR));
        var tied=flowTest(0,mask|(mask<<Cables.TIE));
        for (int i=0;i<2;i++) assert loose[i]>rear[i] && rear[i]==tied[i] && tied[i]==balanced[i];
        System.out.printf("TH-19 CPU/GPU loose %d/%d rear %d/%d tied %d/%d%n",
            loose[0],loose[1],rear[0],rear[1],tied[0],tied[1]);
        for (int chassis=0;chassis<3;chassis++) {
            int slots=(1<<Fan.count(chassis))-1;
            int recommended=TowerCooling.airflow(ARC,chassis,0);
            assert recommended>TowerCooling.airflow(ARC,chassis,Fan.intakes(chassis));
            assert recommended>TowerCooling.airflow(ARC,chassis,slots^Fan.intakes(chassis));
            assert TowerCooling.airflow(0,chassis,slots)==0;
        }
        dryCooler();
        maintenance();
        assert TowerCooling.soundSpeed(0,100,100)==0;
        assert TowerCooling.soundSpeed(5<<15,100,25)==1;
        assert TowerCooling.soundSpeed(1,100,25)<TowerCooling.soundSpeed(5,100,25);
        assert TowerCooling.soundSpeed(ARC,100,25)>TowerCooling.soundSpeed(ARC,25,25);
        assert TowerCooling.soundSpeed(ARC,100,25)<TowerCooling.soundSpeed(ARC,100,100);
        var tuned=new TowerCooling();
        tuned.restore("32 32 30 29 0 0 -1 0");
        tuned.tune("p0+");
        tuned.tune("p6+");
        tuned.tune("p7+");
        var reloaded=new TowerCooling();
        reloaded.restore(tuned.save());
        assert reloaded.save().equals(tuned.save()) && reloaded.duty(true)==35;
        assert !reloaded.tune("p8+") && reloaded.tune("reset") && reloaded.duty(true)==30;
        var stock=new TowerCooling();
        var boosted=new TowerCooling();
        for (int i=0;i<6;i++) { boosted.tune("p6+"); boosted.tune("p7+"); }
        for (int tick=0;tick<=1200;tick+=20) {
            stock.sample(PC,ARC,TowerCooling.Load.FULL,tick);
            boosted.sample(PC,ARC,TowerCooling.Load.FULL,tick);
        }
        assert boosted.locked() && !stock.locked();
        assert run(ARC,0)<85;
        assert run(0,100)==100;
        assert run(37449*5,100)<run(37449*3,100);
        var c=new TowerCooling();
        assert !c.configure(true,120);
        assert c.configure(true,25) && c.configure(false,25);
        c.sample(PC,ARC,TowerCooling.Load.FULL,0);
        c.sample(PC,ARC,TowerCooling.Load.FULL,1);
        assert c.peak()==37;
        int tick=0;
        while (!c.locked() && tick<1200) c.sample(PC,ARC,TowerCooling.Load.FULL,tick+=20);
        assert c.locked() && c.peak()==100;
        var restored=new TowerCooling();
        restored.restore(c.save());
        assert restored.save().equals(c.save());
        restored.cool(tick+260);
        assert restored.locked() && restored.peak()==61;
        restored.cool(tick+280);
        assert !restored.locked() && restored.peak()==58;
        try { TowerCooling.Load.read("101 0 0 0"); throw new AssertionError(); }
        catch (IllegalArgumentException expected) {}
        System.out.println("TowerCoolingTest passed");
    }
}
