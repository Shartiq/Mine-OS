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
    public static void main(String[] args) {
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
