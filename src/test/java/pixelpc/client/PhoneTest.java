package pixelpc.client;

import java.time.LocalDateTime;
import pixelpc.PhoneModel;

public final class PhoneTest {
    private static String calc(String input) {
        PhoneCalc calc=new PhoneCalc();
        for (char key:input.toCharArray()) calc.press(key);
        return calc.display();
    }

    public static void main(String[] args) {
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
