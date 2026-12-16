package pixelpc.client.apps.dime;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Presentation only. Never use the animated counter to validate a bet. */
final class RoundEffects {
    private static final int DURATION=1480;
    private static final float[][] NOTES={
        {.8f,1f,1.2f,1.6f}, {.7f,1.05f,1.4f,1.87f}, {1.2f,.9f,1.35f,1.8f},
        {.75f,1.125f,1.5f}, {.88f,1.1f,1.32f,1.76f}
    };
    private int game=-1,note;
    private boolean pending,animated,settled;
    private long start,from,to,profit;
    private int duration;

    static int gameFor(String status) {
        return switch (status) {
            case "spun" -> 0;
            case "cashed","bust" -> 1;
            case "dropped" -> 2;
            case "settled" -> 3;
            case "rolled" -> 4;
            default -> -1;
        };
    }
    void clear() { game=-1; pending=false; }
    void retain(int id) { if (game!=id) clear(); }
    void begin(int id,long before,long after,long stake,long delta,boolean animate,long now) {
        game=id;
        settled=pending=stake>0;
        animated=animate;
        profit=delta;
        note=0;
        start=now;
        from=before;
        // Blackjack and Crash can reserve the stake in an earlier response.
        to=pending?after-(stake+delta):after;
        duration=240;
    }
    private long elapsed(long now) { return Math.max(0,(now-start)/1_000_000); }
    long display(long balance,long now) {
        if (!animated || game<0) return balance;
        long ms=elapsed(now);
        if (ms>=duration) return to;
        double t=ms/(double)duration;
        double eased=t*t*(3-2*t);
        long step=Math.round((to-from)*eased);
        return from+Math.clamp(step,Math.min(0,to-from),Math.max(0,to-from));
    }
    float tick(int visibleGame,boolean moving,long balance,long now) {
        retain(visibleGame);
        if (game<0) return 0;
        if (pending) {
            if (moving) return 0;
            pending=false;
            from=display(balance,now);
            to=balance;
            duration=profit>0?660:320;
            start=now;
        }
        long ms=elapsed(now);
        if (ms>=DURATION) { clear(); return 0; }
        if (!settled) return 0;
        if (profit<=0) {
            if (note>0) return 0;
            note=1;
            return profit<0?.58f:1f;
        }
        float[] notes=NOTES[game];
        int index=(int)(ms/100);
        if (index>=notes.length || index<note) return 0;
        note=index+1;
        return notes[index];
    }

    // A short radial burst bends into the balance badge. No entities or particle lists.
    void draw(GuiGraphicsExtractor g,DimeSite site,int left,int cx,int cy,int accent,long now) {
        if (game<0 || pending || profit<=0 || !animated) return;
        double t=elapsed(now)/(double)DURATION;
        if (t>=1) return;
        int rise=(int)(6*Math.pow(1-Math.min(1,t*8),3)+5*Math.pow(t,12));
        int x=left+81,y=27+rise;
        site.box(g,x,y,278-x,18,0xff132e32);
        g.fill(x+1,y+17,277,y+18,accent);
        site.text(g,"+ "+DimeMoney.format(profit),x+6,y+5,266-x,0xff74ffce);
        int shine=(int)(x+(277-x)*Math.min(1,t*2));
        g.fill(shine,y+16,Math.min(278,shine+4),y+18,0xfffff4be);
        for (int i=0;i<24;i++) {
            double u=(t-i%6*.024)/.59;
            if (u<0 || u>=1) continue;
            double angle=i*2.39996+game;
            double radius=(23+i%5*9)*Math.sin(Math.PI*Math.sqrt(u));
            double drift=u*u;
            int px=(int)(cx+(331-cx)*drift+Math.cos(angle)*radius);
            int py=(int)(cy+(44-cy)*drift+Math.sin(angle)*radius-27*u*(1-u));
            if (px<left+3 || px>408 || py<47 || py>177) continue;
            int rgb=switch (i%3) { case 0 -> accent; case 1 -> 0xffffd568; default -> 0xffedffff; };
            int color=((int)(245*(1-u*u))<<24)|(rgb&0xffffff);
            if (i%4==0) {
                g.fill(px-2,py,px+3,py+1,color);
                g.fill(px,py-2,px+1,py+3,color);
            } else g.fill(px,py,px+2,py+2,color);
        }
    }
}
