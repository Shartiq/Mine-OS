package pixelpc.client;

// Final local output stage. Never scale capture, outgoing packets or shared PCM buffers.
public final class DesktopAudio {
    private static volatile int level=100;
    static void set(int percent) { level=Math.clamp(percent,0,100); }
    public static boolean muted() { return level==0; }
    public static float gain() { return level/100f; }
    static byte[] mix(byte[] source) {
        return scale(source,level);
    }
    static byte[] scale(byte[] source,int volume) {
        if (volume==100) return source;
        byte[] result=new byte[source.length];
        if (volume==0) return result;
        for (int i=0;i+1<source.length;i+=2) {
            int sample=(source[i]&255) | (source[i+1]<<8);
            int scaled=sample*volume/100;
            result[i]=(byte)scaled;
            result[i+1]=(byte)(scaled>>8);
        }
        return result;
    }
}
