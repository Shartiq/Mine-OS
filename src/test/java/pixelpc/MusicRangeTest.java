package pixelpc;

public final class MusicRangeTest {
    public static void main(String[] args) {
        if (MusicRange.gain(0)!=1 || MusicRange.gain(2)!=1 || MusicRange.gain(6)!=0.25
                || MusicRange.gain(10)!=0 || MusicRange.gain(1000)!=0) throw new AssertionError();
        double previous=1;
        for (int i=0;i<=2000;i++) {
            double distance=i/100.0;
            double gain=MusicRange.gain(distance);
            if (gain>previous || gain<0 || (distance<MusicRange.RADIUS)!=(gain>0))
                throw new AssertionError(distance);
            previous=gain;
        }
        System.out.println("Music range passed");
    }
}
