package pixelpc.client;

import java.time.LocalDateTime;
import pixelpc.PhoneModel;

public final class PhoneTest {
    private static String calc(String input) {
        PhoneCalc calc=new PhoneCalc();
        for (char key:input.toCharArray()) calc.press(key);
        return calc.display();
    }

    public static void main(String[] args) throws Exception {
        var file=java.nio.file.Files.createTempFile("mineos-phone",".txt");
        try {
            var allowed=java.util.Set.of("steamine","mineium");
            java.nio.file.Files.writeString(file,"steamine\nold-app\n");
            var legacy=PhoneSettings.load(file,allowed);
            assert legacy.apps().equals(java.util.Set.of("steamine")) && legacy.wall().isEmpty();
            PhoneSettings.save(file,legacy.apps(),"mesa");
            var saved=PhoneSettings.load(file,allowed);
            assert saved.wall().equals("mesa") && saved.apps().equals(legacy.apps());
            PhoneSettings.save(file,allowed,"aurora");
            assert PhoneSettings.load(file,allowed).equals(new PhoneSettings(allowed,"aurora"));
        } finally { java.nio.file.Files.deleteIfExists(file); }
        var web=PhoneViewport.web();
        assert web.inside(0,68) && web.inside(191,269);
        assert !web.inside(0,67) && !web.inside(0,270);
        assert web.localX(0)==64 && web.localY(68)==53;
        assert web.localX(192)==256 && web.localY(270)==255;
        for (int w:new int[]{147,192,218,247,269,352,376,412}) {
            for (int z=1;z<=3;z++) for (float pan:new float[]{0,.5f,1}) {
                var v=new PhoneViewport(6,21,w,193,z,pan);
                assert !v.inside(-1,150) && !v.inside(192,150);
                assert !v.inside(96,43) && !v.inside(96,271);
                assert v.inside(96,157);
                if (pan==0) assert Math.abs(v.localX(Math.max(0,v.x()))-6)<.001;
                if (pan==1) assert Math.abs(v.localX(Math.min(192,v.x()+w*v.scale()))-6-w)<.001;
                for (int x=1;x<192;x+=7) {
                    if (!v.inside(x,157)) continue;
                    double local=v.localX(x);
                    assert local>=6 && local<6+w;
                    assert Math.abs(v.x()+(local-6)*v.scale()-x)<.001;
                }
                assert Math.abs(v.localY(157)-117.5)<.001;
            }
        }
        assert calc("20*5=").equals("100");
        assert calc("6*7=").equals("42");
        assert calc("1.2+3.45=").equals("4.65");
        assert calc("9/0=").equals("ERR");
        assert calc("9/0=4-7=").equals("-3");
        assert calc("5+2*3=").equals("21");
        assert calc("214<+1=").equals("22");
        var now=LocalDateTime.of(2026,12,21,0,0,47);
        assert PhoneAlarm.due(0,now,null);
        assert !PhoneAlarm.due(1,now,null);
        assert !PhoneAlarm.due(0,now,"2026-12-21");
        assert PhoneAlarm.due(0,now.plusDays(1),"2026-12-21");
        var models=PhoneModel.values();
        assert models.length==3;
        for (int i=1;i<models.length;i++) {
            var a=models[i-1];
            var b=models[i];
            assert a.specs.bootTicks()>b.specs.bootTicks();
            assert a.specs.installTicks()>b.specs.installTicks();
            assert a.camera.step>b.camera.step;
            assert a.camera.interval>b.camera.interval;
            assert !a.id().equals(b.id());
        }
    }
}
