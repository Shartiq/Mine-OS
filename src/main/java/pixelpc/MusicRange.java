package pixelpc;

public final class MusicRange {
    public static final int RADIUS=10;
    private static final int NEAR=2;

    private MusicRange() {}

    public static double gain(double distance,boolean obstructed) {
        return gain(distance)*(obstructed?.28:1);
    }

    public static double gain(double distance) {
        double remaining=Math.clamp((RADIUS-distance)/(RADIUS-NEAR),0,1);
        return remaining*remaining;
    }
}
