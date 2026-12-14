package pixelpc.client.apps.minebank;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import pixelpc.WorkShift;
import static pixelpc.BankRules.Career.*;

final class ShiftPanel {
    private static final int[] COLORS={0xff526984,0xffe48638,0xff1baca0,0xff8857c6};
    private static final int WHITE=0xffffffff, DARK=0xff122b3c, MINT=0xff90ffcd, GOLD=0xffffce63;
    final WorkShift game;
    private final int step,x0,y0;
    private int ticks,pulse=-1,until,hide;
    private final Minecraft mc;
    ShiftPanel(WorkShift game,Minecraft mc) {
        this.game=game;
        this.mc=mc;
        step=Math.min(176/game.rows,204/game.cols);
        x0=119-step*game.cols/2;
        y0=117-step*game.rows/2;
    }

    private void note(int pad) {
        if (mc!=null) mc.getSoundManager().play(SimpleSoundInstance.forUI(
            SoundEvents.NOTE_BLOCK_CHIME.value(),new float[]{0.75f,0.94f,1.12f,1.5f}[pad],0.33f));
        pulse=pad;
        until=ticks+6;
    }
    private int beat() { return 15-game.level/2; }
    boolean listening() { return game.role==musician && ticks<10+beat()*game.length(); }
    int seconds() { return Math.max(0,(20*(25-game.level)-ticks+19)/20); }
    boolean failed() { return game.failed() || game.role==sorter && seconds()==0 && !game.won(); }
    void tick() {
        if (game.won() || failed()) return;
        ticks++;
        if (listening() && ticks>=10 && (ticks-10)%beat()==0) note(game.goal((ticks-10)/beat()));
    }
    private int index(double x,double y) {
        if (x<x0 || y<y0 || x>=x0+step*game.cols || y>=y0+step*game.rows) return -1;
        return (int)(y-y0)/step*game.cols+(int)(x-x0)/step;
    }
    void click(double x,double y) { move(index(x,y)); }
    void move(int i) {
        if (failed() || listening() || ticks<hide || !game.play(i)) return;
        if (game.role==musician) note(i);
        if (game.role==archaeologist && game.second()!=-1) hide=ticks+12;
    }
    boolean key(int key) {
        if ((game.role==musician || game.role==sorter) && key>=49 && key<=52) {
            move(key-49); return true;
        }
        if (game.role!=courier && game.role!=mechanic) return false;
        int offset=switch(key) {
            case 262 -> 1; case 263 -> -1; case 264 -> game.cols; case 265 -> -game.cols;
            default -> 0;
        };
        if (offset==0) return false;
        move(game.cursor()+offset);
        return true;
    }
    private void center(GuiGraphicsExtractor g,String s,int x,int y,int color) {
        g.text(mc.font,s,x-mc.font.width(s)/2,y-4,color,false);
    }
    private void tile(GuiGraphicsExtractor g,int x,int y,int color) {
        g.fill(x+1,y+1,x+step-1,y+step-1,color);
        g.fill(x+1,y+step-4,x+step-1,y+step-1,0x38000000);
    }
    void render(GuiGraphicsExtractor g,int mx,int my) {
        g.fill(6,21,231,214,DARK);
        int hover=index(mx,my);
        for (int i=0;i<game.cols*game.rows;i++) {
            int x=x0+i%game.cols*step,y=y0+i/game.cols*step;
            int cx=x+step/2,cy=y+step/2,v=game.cell(i);
            switch(game.role) {
                case courier -> {
                    int road=0xff38596c, w=step/4;
                    g.fill(cx-w,cy-w,cx+w,cy+w,road);
                    if ((v&1)!=0) g.fill(x,cy-w,cx,cy+w,road);
                    if ((v&2)!=0) g.fill(cx,cy-w,x+step,cy+w,road);
                    if ((v&4)!=0) g.fill(cx-w,y,cx+w,cy,road);
                    if ((v&8)!=0) g.fill(cx-w,cy,cx+w,y+step,road);
                    if (i==game.cols*game.rows-1) {
                        g.fill(cx-6,cy-6,cx+6,cy+6,GOLD);
                        g.fill(cx-1,cy-6,cx+1,cy+6,0xff995127);
                    }
                    if (i==game.cursor()) {
                        g.fill(cx-6,cy-5,cx+6,cy+4,MINT);
                        g.fill(cx-4,cy-3,cx+4,cy, DARK);
                    }
                }
                case mechanic -> {
                    if (v!=0) {
                        tile(g,x,y,v==i+1?0xff108877:COLORS[0]);
                        center(g,""+v,cx,cy,WHITE);
                        for (int j=0;j<v;j++) g.fill(cx-12+j*3,y+step-11,cx-10+j*3,y+step-9,GOLD);
                    }
                }
                case electrician -> {
                    tile(g,x,y,v==1?0xff805228:0xff2c4254);
                    g.fill(cx-8,cy-9,cx+8,cy+5,v==1?GOLD:0xff142a39);
                    g.fill(cx-5,cy+6,cx+5,cy+9,WHITE);
                    if (v==1) g.fill(cx-4,cy-6,cx-1,cy-2,WHITE);
                }
                case artist -> tile(g,x,y,COLORS[v]);
                case archaeologist -> {
                    boolean shown=v>0 || (game.second()<0 || ticks<hide) && (i==game.first() || i==game.second());
                    tile(g,x,y,v>0?0xff136758:shown?0xffab602c:0xff675047);
                    center(g,shown?""+(char)('A'+game.goal(i)-1):"?",cx,cy,shown?GOLD:0xffc3ae99);
                }
                case sorter,musician -> {
                    boolean lit=i==pulse && until>ticks;
                    tile(g,x,y,lit?WHITE:COLORS[i]);
                    center(g,game.role==musician?new String[]{"Do","Mi","Sol","Do+"}[i]:""+(char)('A'+i),cx,cy-8,lit?DARK:WHITE);
                    center(g,"["+(i+1)+"]",cx,cy+10,lit?DARK:WHITE);
                }
                default -> throw new IllegalStateException();
            }
            if (i==hover && !listening()) g.fill(x+1,y+1,x+step-1,y+step-1,0x26ffffff);
        }
        if (game.role==artist) {
            for (int i=0;i<game.length();i++) {
                int x=245+i%game.cols*10,y=106+i/game.cols*10;
                g.fill(x,y,x+9,y+9,COLORS[game.goal(i)]);
            }
            for (int i=0;i<game.colors();i++) g.fill(314+i*20,121,331+i*20,138,COLORS[i]);
        }
        if (game.role==sorter && !game.won() && !failed()) {
            int v=game.goal(game.progress());
            g.fill(246,106,317,146,COLORS[v]);
            center(g,""+(char)('A'+v),282,126,WHITE);
            center(g,seconds()+" s",360,126,DARK);
        }
    }
}
