package pixelpc.client.apps.steamine;

import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;

// Shared palette and drawing helpers of the Steamine client.
final class Ui {
    static final int HEADER=0xff171a21, BODY=0xff1b2838, WHITE=0xffffffff, TEXT=0xffdcdedf,
        MUTED=0xff8f98a0, ACCENT=0xff1a9fff, LIGHT=0xff66c0f4, NAV=0xff2f5d80, NAV_DARK=0xff254a68,
        FIELD=0xff1b3044, SIDEBAR=0xff23262e, LIB_BG=0xff1d2026, BAR=0xff16191e, PANEL=0xff212328,
        GOLD=0xffffcf55, RED=0xffff8a75, GREEN=0xffa4d007, INPUT=0xff101216;

    record Box(int left,int top,int right,int bottom) {
        boolean contains(double x,double y) {
            return x>=left && x<right && y>=top && y<bottom;
        }
        int width() { return right-left; }
        int height() { return bottom-top; }
    }

    private Ui() {}

    static Font font() { return Minecraft.getInstance().font; }

    static String label(String key) {
        return Component.translatable("gui.pixelpc.steamine."+key).getString();
    }

    static String label(String key,Object... args) {
        return Component.translatable("gui.pixelpc.steamine."+key,args).getString();
    }

    static String gameTitle() {
        return Component.translatable("gui.pixelpc.mine.title").getString();
    }

    static String caps(String text) { return text.toUpperCase(Locale.ROOT); }

    // MineCoin amount from cents: 1234 -> "12,34 MC".
    static String money(long cents) { return amount(cents)+" "+label("currency"); }

    // 1234 -> "12,34"
    static String amount(long cents) {
        String sign=cents<0?"-":"";
        long abs=Math.abs(cents);
        return sign+(abs/100)+","+String.format(Locale.ROOT,"%02d",abs%100);
    }

    static String hours(long ticks) {
        return String.format(Locale.ROOT,"%.1f",ticks/72000.0).replace('.',',');
    }

    static int mix(int a,int b,int step,int steps) {
        if (steps<=0) return a;
        int out=0xff000000;
        for (int shift=0;shift<24;shift+=8) {
            int ca=a>>shift&255, cb=b>>shift&255;
            out|=(ca+(cb-ca)*step/steps)<<shift;
        }
        return out;
    }

    static int alpha(int color,int alpha) { return (color&0xffffff)|alpha<<24; }

    static void vertical(GuiGraphicsExtractor g,int l,int t,int r,int b,int top,int bottom) {
        for (int y=t;y<b;y++) g.fill(l,y,r,y+1,mix(top,bottom,y-t,b-t-1));
    }

    static void horizontal(GuiGraphicsExtractor g,int l,int t,int r,int b,int left,int right) {
        for (int x=l;x<r;x++) g.fill(x,t,x+1,b,mix(left,right,x-l,r-l-1));
    }

    static void outline(GuiGraphicsExtractor g,int l,int t,int r,int b,int color) {
        g.fill(l,t,r,t+1,color); g.fill(l,b-1,r,b,color);
        g.fill(l,t,l+1,b,color); g.fill(r-1,t,r,b,color);
    }

    // Shortens text to the width, ending with "…" when something was cut.
    static String fit(String s,int width) {
        Font f=font();
        if (f.width(s)<=width) return s;
        return f.plainSubstrByWidth(s,Math.max(0,width-f.width("…"))).stripTrailing()+"…";
    }

    static void text(GuiGraphicsExtractor g,String s,int x,int y,int color,int width) {
        g.text(font(),fit(s,width),x,y,color,false);
    }

    // Draws text wrapped to the width and returns the number of lines.
    static int wrap(GuiGraphicsExtractor g,String s,int x,int y,int width,int color) {
        var lines=font().split(FormattedText.of(s),Math.max(10,width));
        for (int i=0;i<lines.size();i++) g.text(font(),lines.get(i),x,y+i*10,color,false);
        return Math.max(1,lines.size());
    }

    static int lines(String s,int width) {
        return Math.max(1,font().split(FormattedText.of(s),Math.max(10,width)).size());
    }

    // Vertical scrolling for one clipped area. Content is drawn in page coordinates.
    static final class Scroll {
        int offset, content;

        void reset() { offset=0; }

        void clamp(Box view) {
            int max=Math.max(0,content-(view.bottom-view.top));
            offset=Math.max(0,Math.min(offset,max));
        }

        boolean wheel(Box view,double delta) {
            int max=Math.max(0,content-(view.bottom-view.top));
            if (max==0) return false;
            offset=Math.max(0,Math.min(max,offset-(int)Math.round(delta*16)));
            return true;
        }

        // Converts a mouse y on screen into page coordinates.
        double page(double y) { return y+offset; }

        int mouse(Box view,int mx,int my) { return view.contains(mx,my)?my+offset:-10000; }

        void begin(GuiGraphicsExtractor g,Box view) {
            clamp(view);
            g.enableScissor(view.left,view.top,view.right,view.bottom);
            g.pose().pushMatrix();
            g.pose().translate(0,-offset);
        }

        // bottom is the page y of the lowest drawn pixel.
        void end(GuiGraphicsExtractor g,Box view,int bottom) {
            g.pose().popMatrix();
            g.disableScissor();
            content=bottom-view.top;
            clamp(view);
            int height=view.bottom-view.top;
            if (content<=height) return;
            int track=height-4, thumb=Math.max(12,track*height/content);
            int top=view.top+2+(track-thumb)*offset/Math.max(1,content-height);
            g.fill(view.right-4,view.top+2,view.right-1,view.bottom-2,0x40000000);
            g.fill(view.right-4,top,view.right-1,top+thumb,0xc08f98a0);
        }
    }

    static void right(GuiGraphicsExtractor g,String s,int x,int y,int color) {
        g.text(font(),s,x-font().width(s),y,color,false);
    }

    static void centered(GuiGraphicsExtractor g,String s,Box b,int color) {
        Font f=font();
        String fit=fit(s,b.width()-6);
        g.text(f,fit,(b.left+b.right-f.width(fit))/2,b.top+(b.bottom-b.top-7)/2,color,false);
    }

    static void centered(GuiGraphicsExtractor g,String s,int cx,int y,int color) {
        g.text(font(),s,cx-font().width(s)/2,y,color,false);
    }

    static void scaled(GuiGraphicsExtractor g,String s,int x,int y,float scale,int color,boolean shadow) {
        g.pose().pushMatrix();
        g.pose().translate(x,y);
        g.pose().scale(scale,scale);
        g.text(font(),s,0,0,color,shadow);
        g.pose().popMatrix();
    }

    static void greenButton(GuiGraphicsExtractor g,Box b,String s,boolean hover) {
        vertical(g,b.left,b.top,b.right,b.bottom,hover?0xff8bd033:0xff74b425,hover?0xff5fa018:0xff4e8a12);
        centered(g,s,b,WHITE);
    }

    static void blueButton(GuiGraphicsExtractor g,Box b,String s,boolean hover) {
        vertical(g,b.left,b.top,b.right,b.bottom,hover?0xff53baff:0xff2fa8ff,hover?0xff2a86e6:0xff1170d6);
        centered(g,s,b,WHITE);
    }

    static void darkButton(GuiGraphicsExtractor g,Box b,String s,boolean hover,int color) {
        g.fill(b.left,b.top,b.right,b.bottom,hover?0xff3d5a73:0xff2a3f52);
        centered(g,s,b,hover?WHITE:color);
    }

    static void greyButton(GuiGraphicsExtractor g,Box b,String s,boolean hover) {
        g.fill(b.left,b.top,b.right,b.bottom,hover?0xff4a5260:0xff3a404c);
        centered(g,s,b,WHITE);
    }

    static void field(GuiGraphicsExtractor g,Box b,String value,String placeholder,boolean focused) {
        g.fill(b.left,b.top,b.right,b.bottom,INPUT);
        if (focused) outline(g,b.left,b.top,b.right,b.bottom,0xff3a6e95);
        Font f=font();
        String shown=value;
        int room=b.width()-12;
        while (f.width(shown)>room && !shown.isEmpty()) shown=shown.substring(shown.offsetByCodePoints(0,1));
        if (value.isEmpty() && !focused) g.text(f,f.plainSubstrByWidth(placeholder,room),b.left+5,b.top+(b.bottom-b.top-7)/2,MUTED,false);
        else g.text(f,shown+(focused?"_":""),b.left+5,b.top+(b.bottom-b.top-7)/2,WHITE,false);
    }

    private static final String[] TROPHY={
        "#########","#.#####.#","#.#####.#",".#######.","..#####..","...###...","....#....","..#####..",".#######."};

    static void trophy(GuiGraphicsExtractor g,int x,int y,boolean earned) {
        int fill=earned?GOLD:0xff4a525c, shade=earned?0xffc78a1c:0xff353b43;
        for (int row=0;row<TROPHY.length;row++) for (int col=0;col<9;col++)
            if (TROPHY[row].charAt(col)=='#') g.fill(x+col,y+row,x+col+1,y+row+1,col>=6?shade:fill);
    }

    static void magnifier(GuiGraphicsExtractor g,int x,int y,int color) {
        g.fill(x+1,y,x+5,y+1,color); g.fill(x+1,y+5,x+5,y+6,color);
        g.fill(x,y+1,x+1,y+5,color); g.fill(x+5,y+1,x+6,y+5,color);
        g.fill(x+5,y+5,x+7,y+7,color); g.fill(x+7,y+7,x+8,y+8,color);
    }

    static void ring(GuiGraphicsExtractor g,int x,int y,int level) {
        int color=level>=6?GOLD:level>=3?0xffd0383d:level>=1?0xff4f94d4:0xff9b9b9b;
        g.fill(x+4,y,x+14,y+2,color); g.fill(x+4,y+16,x+14,y+18,color);
        g.fill(x,y+4,x+2,y+14,color); g.fill(x+16,y+4,x+18,y+14,color);
        g.fill(x+2,y+2,x+4,y+4,color); g.fill(x+14,y+2,x+16,y+4,color);
        g.fill(x+2,y+14,x+4,y+16,color); g.fill(x+14,y+14,x+16,y+16,color);
        String n=String.valueOf(level);
        g.text(font(),n,x+9-font().width(n)/2,y+5,WHITE,false);
    }

    static void lock(GuiGraphicsExtractor g,int x,int y) {
        g.fill(x+2,y,x+6,y+1,MUTED); g.fill(x+1,y+1,x+2,y+4,MUTED); g.fill(x+6,y+1,x+7,y+4,MUTED);
        g.fill(x,y+4,x+8,y+10,0xffc9ced6); g.fill(x+3,y+6,x+5,y+8,0xff3a404c);
    }
}
