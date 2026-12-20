package pixelpc;

public final class TvDialTest {
    public static void main(String[] args) {
        for (int level=0;level<=10;level++) for (boolean music:new boolean[]{false,true}) {
            var dial=new TvDial(true,music,level);
            var off=dial.press("power");
            assert !off.on() && off.press("power").equals(dial);
            assert off.press("up").equals(off) && off.press("channel").equals(off);
            assert dial.press("channel").equals(new TvDial(true,!music,level));
            assert dial.press("channel").press("channel").equals(dial);
            assert dial.press("up").equals(new TvDial(true,music,Math.min(10,level+1)));
            assert dial.press("down").equals(new TvDial(true,music,Math.max(0,level-1)));
            assert dial.press("invalid").equals(dial);
        }
        System.out.println("TV remote power, two channels and 11 volume levels passed");
    }
}
