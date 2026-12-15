package pixelpc.client.apps.dime;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import pixelpc.Crash;

final class Flight {
    long id,stake;
    private long since,received;
    private int poll;
    void sync(long round,long elapsed,long amount) {
        id=round;
        stake=amount;
        received=System.nanoTime();
        since=received-elapsed*1_000_000L;
        poll=5;
    }
    void clear() { id=0; }
    boolean active() { return id!=0; }
    boolean check() {
        if (!active() || --poll>0) return false;
        poll=5;
        return true;
    }
    boolean fresh() { return System.nanoTime()-received<750_000_000L; }
    int value() {
        long now=Math.min(System.nanoTime(),received+750_000_000L);
        return Crash.multiplier((now-since)/1_000_000L);
    }

    // Logarithmic time axis, linear payout axis.
    void graph(GuiGraphicsExtractor g,int x,int end,int value,int color,boolean animate) {
        int w=end-x-12;
        for (int i=1;i<=4;i++) {
            int y=145-i*21;
            g.fill(x+4,y,end-5,y+1,0xff28344c);
        }
        for (int i=1;i<8;i++) {
            int u=x+6+i*w/8;
            g.fill(u,54,u+1,146,0xff28344c);
        }
        int last=145,px=x+6;
        double decades=Math.log10(value/100.0);
        double scale=1+decades*2/3;
        double progress=decades/scale;
        int width=(int)Math.round((w-12)*progress);
        for (int i=0;i<=width;i++) {
            int y=145-(int)Math.round(84*(Math.pow(10,scale*i/(w-12))-1)/(Math.pow(10,scale)-1));
            px=x+6+i;
            g.fill(px,y,px+1,146,0x256e9eff);
            g.fill(px,y-1,px+1,last+1,color);
            last=y;
        }
        if (active() && animate) {
            int phase=(int)(System.nanoTime()/65_000_000L%4);
            g.fill(px-2-phase,last-1,px+2,last+2,0xffffae41);
        }
        g.fill(px,last-3,px+9,last+3,color);
        g.fill(px+9,last-2,px+11,last+2,0xffffffff);
        g.fill(px+11,last-1,px+13,last+1,0xffffffff);
        g.fill(px+4,last-2,px+7,last+1,0xff182037);
        g.fill(px,last-5,px+3,last+5,color);
    }
}
