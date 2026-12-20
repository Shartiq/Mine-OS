package pixelpc;

// Colors are RGB without alpha. The relay never needs the client's rendering classes.
public final class TvTint {
    private TvTint() {}
    public static final int STATIC=0x465269;

    public static int average(byte[] frame) {
        if (frame.length!=VideoFrame.SIZE) return STATIC;
        int red=0,green=0,blue=0;
        for (int i=0;i<frame.length;i+=2) {
            int rgb=(frame[i]&255)<<8 | (frame[i+1]&255);
            red+=rgb>>11;
            green+=rgb>>5&63;
            blue+=rgb&31;
        }
        int count=VideoFrame.SIZE/2;
        return red*255/(31*count)<<16 | green*255/(63*count)<<8 | blue*255/(31*count);
    }

    public static int mix(int a,int b,double weight) {
        double w=Math.clamp(weight,0,1);
        int color=0;
        for (int shift=0;shift<=16;shift+=8) {
            int from=a>>shift&255,to=b>>shift&255;
            color|=(int)Math.round(from+(to-from)*w)<<shift;
        }
        return color;
    }

    public static int program(int channel,long time,boolean wet) {
        return switch (channel) {
            case 2 -> mix(0x54ddb5,0x808aff,.5+.45*Math.sin(time*.23));
            case 3 -> mix(0x78b6d2,0xecad74,.27+.1*Math.sin(time*.035));
            case 4 -> wet?0x536e9d:0x619ac6;
            case 5 -> {
                int t=Math.floorMod(time,600);
                yield mix(0x493f80,0xe68c56,Math.min((t-494)/10.0,(600-t)/10.0));
            }
            default -> STATIC;
        };
    }

    // Expire the color even if the ending packet never reaches this client.
    public static final class Fade {
        private int from=STATIC,to=STATIC;
        private long at;
        public void accept(int color,long now) {
            from=value(now);
            to=color;
            at=now;
        }
        public int value(double now) {
            double elapsed=now-at;
            if (elapsed<0 || elapsed>=20) return STATIC;
            return elapsed<15?mix(from,to,elapsed/4):mix(to,STATIC,(elapsed-15)/5);
        }
    }
}
