package pixelpc;

import java.util.Locale;

/** Multipliers are hundredths. Only the server knows the stop point. */
public final class Crash {
    private Crash() {}
    public static final int MAX=1000;
    public static final int DURATION=14000;

    public static int multiplier(long elapsed) {
        if (elapsed>=DURATION) return MAX;
        return (int)(100*Math.pow(10,Math.max(0,elapsed)/(double)DURATION));
    }
    public static String label(int value) {
        return String.format(Locale.ROOT,"%d.%02d×",value/100,value%100);
    }

    // At multiplier m/100, survival probability is 92/m. 1001 means auto payout.
    static int stop(double draw) {
        return Math.max(100,Math.min(MAX+1,(int)Math.ceil(92.0/draw)));
    }
    record Round(long id,long start,long stake,int stop) {
        static Round decode(String saved) {
            String[] p=saved.split(" ");
            return new Round(Long.parseLong(p[0]),Long.parseLong(p[1]),Long.parseLong(p[2]),Integer.parseInt(p[3]));
        }
        String encode() { return id+" "+start+" "+stake+" "+stop; }
        long elapsed(long now) { return Math.max(0,now-start); }
        int finish(long now,boolean cash) {
            int current=multiplier(elapsed(now));
            if (current>=stop) return -stop;
            return cash || current==MAX?current:0;
        }
    }
}
