package pixelpc.client.apps.dime;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import pixelpc.Slots;

// Lantern, leaf, lightning, cut crystal and crown. Each digit selects a shade.
final class Reels {
    private static final String[][] PIXELS={
        {"000222000","000101000","001111100","012222210","012333210","012343210","012333210","001111100","000222000"},
        {"000000022","000022332","002233332","023333432","023334320","023343320","012432100","004110000","020000000"},
        {"000022220","000233200","002332000","023432000","022443320","000232200","002320000","002200000","020000000"},
        {"002222200","023343320","233424332","444444444","012333210","001232100","000121000","000010000","000000000"},
        {"000040000","400232004","320232023","332343233","233333332","024232420","022222220","033444330","011111110"}
    };
    private static final int[][] COLORS={
        {0,0xffa03852,0xfffe6851,0xffffb355,0xfffff5b3},
        {0,0xff107364,0xff19bd89,0xff69ef9f,0xffd7ffb8},
        {0,0xff762cc5,0xff9143f8,0xffd988ff,0xffffeaff},
        {0,0xff325fdb,0xff328eff,0xff58dfff,0xffe0ffff},
        {0,0xffaf5318,0xffffa023,0xffffdc53,0xfffff9cd}
    };
    private Slots from=new Slots(7), target=from;
    private long started;
    private int stops=3;
    private boolean particles;
    private static int duration(int reel) { return 850+reel*340; }
    private long elapsed() { return (System.nanoTime()-started)/1_000_000; }
    int width() { return target.width(); }
    boolean running() { return stops<width(); }
    void select(int width) {
        if (!running() && width!=width()) start(Slots.of(width,width==3?7:width==4?38:194),false);
    }
    void start(Slots result,boolean animate) {
        from=width()==result.width()?target:Slots.of(result.width(),0);
        target=result;
        started=System.nanoTime();
        particles=animate;
        stops=animate?0:width();
    }
    int tick() {
        int before=stops;
        while (stops<width() && elapsed()>=duration(stops)) stops++;
        return stops==before?0:stops;
    }

    static void icon(GuiGraphicsExtractor g,int id,int x,int y,int size) {
        for (int row=0;row<9;row++) for (int col=0;col<9;col++) {
            int shade=PIXELS[id][row].charAt(col)-'0';
            if (shade==0) continue;
            int u=x+col*size,v=y+row*size;
            g.fill(u,v,u+size,v+size,COLORS[id][shade]);
        }
    }

    void draw(GuiGraphicsExtractor g,int left,int width,boolean won) {
        long ms=elapsed();
        int stride=(width-12)/width();
        int line=won?0xff5fffc4:0xffffbd54;
        for (int i=0;i<width();i++) {
            int x=left+6+i*stride, cx=x+stride/2;
            g.fill(x,55,x+stride-3,143,0xff110f23);
            g.fill(x,79,x+stride-3,119,won?0xff13473f:0xff342750);
            g.enableScissor(x,55,x+stride-3,143);
            double progress=running()?Math.min(1.0,ms/(double)duration(i)):1;
            int steps=10+i*5+Math.floorMod(target.symbol(i)-from.symbol(i),5);
            double position=steps*(1-Math.pow(1-progress,2.3));
            int nearest=(int)Math.round(position);
            for (int row=-2;row<=2;row++) {
                int y=99+row*40+(int)Math.round((position-nearest)*40);
                int symbol=Math.floorMod(from.symbol(i)+nearest-row,5);
                icon(g,symbol,cx-15,y-13,3);
            }
            g.disableScissor();
            g.fill(x,55,x+stride-3,79,0x99100e20);
            g.fill(x,119,x+stride-3,143,0x99100e20);
        }
        g.fill(left+3,78,left+width-5,79,line);
        g.fill(left+3,119,left+width-5,120,line);
        for (int i=0;i<5;i++) {
            g.fill(left+i,94+i,left+i+1,104-i,line);
            g.fill(left+width-2-i,94+i,left+width-1-i,104-i,line);
        }
        if (won && particles && ms<duration(width()-1)+920) {
            for (int i=0;i<18;i++) {
                int x=left+5+(i*47)%(width-10);
                int y=141-(int)((ms/11+i*31)%84);
                g.fill(x,y,x+2,y+2,i%2==0?line:0xffffdc53);
            }
        }
    }
}
