package pixelpc;

public final class TvDialTest {
    public static void main(String[] args) {
        for (int level=0;level<=10;level++) for (int station=1;station<=5;station++) {
            var dial=new TvDial(true,station,level);
            var off=dial.press("power");
            assert !off.on() && off.press("power").equals(dial);
            assert off.press("up").equals(off) && off.press("channel").equals(off);
            assert dial.press("channel").equals(new TvDial(true,station%5+1,level));
            assert dial.press("channel").press("prev").equals(dial);
            assert dial.press("up").equals(new TvDial(true,station,Math.min(10,level+1)));
            assert dial.press("down").equals(new TvDial(true,station,Math.max(0,level-1)));
            assert dial.press("invalid").equals(dial);
            var cursor=dial;
            for (int i=0;i<5;i++) cursor=cursor.press("channel");
            assert cursor.equals(dial);
            assert dial.press("prev").press("channel").equals(dial);
        }
        System.out.println("TV remote power, five channels and 11 volume levels passed");
    }
}
