package pixelpc.client.apps.steamine;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import pixelpc.steamine.Games;

// Store covers, all drawn at 117 x 98 and scaled.
final class Covers {
    static final int W=117, H=98;

    private Covers() {}

    static void cover(GuiGraphicsExtractor g,String id,int left,int y,float scale) {
        if (id.equals(Games.MINE)) { App.cover(g,left,y,scale,false); return; }
        g.pose().pushMatrix();
        g.pose().translate(left,y);
        g.pose().scale(scale,scale);
        if (id.equals(Games.STUDIO)) {
            g.fill(0,0,W,H,0xff141126);
            for (int i=0;i<18;i++) {
                int h=4+(int)(27*Math.abs(Math.sin(i*.54)*Math.cos(i*.23)));
                int x=5+i*6;
                g.fill(x,39-h,x+4,39+h,i<6?0xffa585ff:i<12?0xff55e6cf:0xffff9876);
            }
            for (int i=0;i<14;i++) {
                int x=3+i*8;
                g.fill(x,75,x+7,95,0xffe8e6ff);
                if (i%7!=2 && i%7!=6) g.fill(x+5,75,x+8,87,0xff141126);
            }
        } else if (id.equals(Games.SNAKE)) snake(g); else blaster(g);
        g.pose().popMatrix();
    }

    // Ore Snake: a green snake winding through a dark cave towards ores.
    private static void snake(GuiGraphicsExtractor g) {
        g.fill(0,0,W,H,0xff10161c);
        for (int y=0;y<H;y+=9) for (int x=(y/9)%2*9;x<W;x+=18) g.fill(x,y,x+9,y+9,0xff151d25);
        int[][] body={{2,8},{3,8},{4,8},{5,8},{5,7},{5,6},{6,6},{7,6},{8,6},{8,5},{8,4},{9,4},{10,4}};
        for (int i=0;i<body.length;i++) {
            int bx=body[i][0]*9, by=body[i][1]*9;
            g.fill(bx+1,by+1,bx+9,by+9,i%2==0?0xff4caf3a:0xff3f9a30);
        }
        int hx=10*9, hy=4*9;
        g.fill(hx+1,hy+1,hx+9,hy+9,0xff6fd35a);
        g.fill(hx+5,hy+3,hx+7,hy+5,0xff10161c);
        ore(g,11*9,7*9,0xff5ae0ff);
        ore(g,2*9,2*9,0xffffcf55);
        ore(g,7*9,9*9,0xffd8a07a);
        ore(g,12*9,1*9,0xff3a3a3a);
    }

    private static void ore(GuiGraphicsExtractor g,int x,int y,int color) {
        g.fill(x+1,y+1,x+9,y+9,0xff4a5058);
        g.fill(x+2,y+2,x+5,y+5,color);
        g.fill(x+5,y+5,x+8,y+8,color);
    }

    // Blaster: a grid of covered tiles, numbers, a flag and a TNT block.
    private static void blaster(GuiGraphicsExtractor g) {
        g.fill(0,0,W,H,0xff2b2f36);
        int cell=13;
        for (int r=0;r<7;r++) for (int c=0;c<9;c++) {
            int x=1+c*cell, y=1+r*cell+2;
            boolean open=(r+c*2)%5<2;
            g.fill(x,y,x+cell-1,y+cell-1,open?0xff8a8f99:0xff5a606b);
            if (!open) { g.fill(x,y,x+cell-1,y+1,0xff7a808b); g.fill(x,y,x+1,y+cell-1,0xff7a808b); }
        }
        // TNT block.
        int tx=5*cell+1, ty=3*cell+3;
        g.fill(tx,ty,tx+cell-1,ty+cell-1,0xffd63b2f);
        g.fill(tx,ty+4,tx+cell-1,ty+8,0xffeeeeee);
        g.fill(tx+5,ty-3,tx+7,ty,0xff3a3a3a);
        // Flag.
        int fx=2*cell+1, fy=5*cell+3;
        g.fill(fx+5,fy+2,fx+6,fy+11,0xff222222);
        g.fill(fx+6,fy+2,fx+10,fy+6,0xffff5a5a);
        // Numbers drawn as pixel dots.
        g.fill(7*cell+5,1*cell+6,7*cell+8,1*cell+11,0xff3a7bff);
        g.fill(1*cell+5,2*cell+6,1*cell+8,2*cell+11,0xff3aa84c);
    }
}
