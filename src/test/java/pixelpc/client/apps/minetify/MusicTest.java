package pixelpc.client.apps.minetify;

import pixelpc.MusicRange;

public final class MusicTest {
    static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    public static void main(String[] args) throws Exception {
        check(MusicRange.gain(6,false)==.25 && MusicRange.gain(6,true)==.07);
        check(MusicRange.gain(10,true)==0 && MusicRange.gain(2,false)==1);
        System.out.println("Minetify checks passed");
    }
}
