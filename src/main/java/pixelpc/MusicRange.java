package pixelpc;

public final class MusicRange {
    public static final int RADIUS=10;
    private static final int NEAR=2;

    private MusicRange() {}

    // Minecraft yaw zero faces +Z, with -X to the listener’s right.
    public static byte[] stereo(byte[] mono,double gain,double dx,double dz,double yaw) {
        double angle=Math.toRadians(yaw);
        double pan=-(dx*Math.cos(angle)+dz*Math.sin(angle))/Math.max(1,Math.hypot(dx,dz));
        double left=gain*(1-.8*Math.max(0,pan)), right=gain*(1+.8*Math.min(0,pan));
        byte[] out=new byte[mono.length*2];
        for (int i=0;i<mono.length;i+=2) {
            int sample=(mono[i]&255)|(mono[i+1]<<8);
            int l=(int)Math.round(sample*left), r=(int)Math.round(sample*right);
            out[2*i]=(byte)l;
            out[2*i+1]=(byte)(l>>8);
            out[2*i+2]=(byte)r;
            out[2*i+3]=(byte)(r>>8);
        }
        return out;
    }

    public static double gain(double distance,boolean obstructed) {
        return gain(distance)*(obstructed?.28:1);
    }

    public static double gain(double distance) {
        double remaining=Math.clamp((RADIUS-distance)/(RADIUS-NEAR),0,1);
        return remaining*remaining;
    }
}
