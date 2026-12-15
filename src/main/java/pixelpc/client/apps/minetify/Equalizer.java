package pixelpc.client.apps.minetify;

import java.util.Arrays;

// Five peaking filters for the player's 32 kHz stereo PCM. Keep state across 50 ms frames.
final class Equalizer {
    static final int[] HZ={80,300,1000,3000,9000};
    static final int[][] PRESETS={{0,0,0,0,0},{7,4,0,-1,1},{-3,-1,3,5,1},{2,-2,0,4,6}};
    final int[] db=new int[5];
    private final double[][] coef=new double[5][5], z=new double[5][4];
    void reset() { for (var state:z) Arrays.fill(state,0); }
    void preset(int p) {
        for (int i=0;i<5;i++) set(i,PRESETS[p][i]);
    }
    void set(int i,int gain) {
        db[i]=Math.clamp(gain,-12,12);
        double a=Math.pow(10,db[i]/40.0), w=2*Math.PI*HZ[i]/32000;
        double alpha=Math.sin(w)/2, norm=1+alpha/a;
        double b=-2*Math.cos(w)/norm;
        coef[i]=new double[]{(1+alpha*a)/norm,b,(1-alpha*a)/norm,b,(1-alpha/a)/norm};
        Arrays.fill(z[i],0);
    }
    byte[] apply(byte[] input) {
        if (Arrays.equals(db,PRESETS[0])) return input;
        byte[] out=new byte[input.length];
        for (int j=0;j<input.length;j+=2) {
            int channel=j&2;
            double x=(input[j]&255)|(input[j+1]<<8);
            for (int i=0;i<5;i++) {
                if (db[i]==0) continue;
                double[] b=coef[i], state=z[i];
                double y=x*b[0]+state[channel];
                state[channel]=x*b[1]-y*b[3]+state[channel+1];
                state[channel+1]=x*b[2]-y*b[4];
                x=y;
            }
            int pcm=Math.clamp(Math.round(x),-32768,32767);
            out[j]=(byte)pcm;
            out[j+1]=(byte)(pcm>>8);
        }
        return out;
    }
}
