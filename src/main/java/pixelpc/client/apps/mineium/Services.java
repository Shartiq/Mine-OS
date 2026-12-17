package pixelpc.client.apps.mineium;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;

/** Mineium chrome coordinates. Each tile uses the same bounds for drawing and input. */
final class Services {
    static final String[] TITLES={"account","MineDisk","MineMail","MineMaps","Dime Casino","BiMine",
        "MineBank","Minetify","Minecord","Steamine","notes","calculator"};
    private static final int[] COLORS={0xff5099ff,0xff4693ff,0xfff16464,0xff43be8a,0xff946af9,0xffffc947,
        0xff43cc96,0xff25dc8c,0xff7581ff,0xff409be1,0xffffbd53,0xff6c95bb};
    private static final int DARK=0xff202124,INNER=0xff151619,HOT=0xff343941,TEXT=0xfff0f3fb;
    static final int GRID=1,ACCOUNT=2;
    int panel,offset;
    boolean open() { return panel!=0; }
    void close() { panel=offset=0; }
    void toggle(int mode) { panel=panel==mode?0:mode; offset=0; }
    void scroll(double delta) { if (panel==GRID) offset=Math.clamp(offset-(int)Math.signum(delta),0,TITLES.length/3-3); }
    int hit(double x,double y) {
        if (panel==ACCOUNT) return x>=241 && x<401 && y>=119 && y<139?0:-1;
        if (panel!=GRID || x<218 || x>=404 || y<74 || y>=206) return -1;
        return ((int)(y-74)/44+offset)*3+(int)(x-218)/62;
    }
    private static String tr(String id) { return Component.translatable("gui.pixelpc.web."+id).getString(); }
    static void pill(GuiGraphicsExtractor g,int x,int y,int w,int h,int r,int color) {
        g.fill(x,y+r,x+w,y+h-r,color);
        for (int i=0;i<r;i++) {
            int d=r-(int)Math.round(Math.sqrt(r*r-(r-i-.5)*(r-i-.5)));
            g.fill(x+d,y+i,x+w-d,y+i+1,color);
            g.fill(x+d,y+h-i-1,x+w-d,y+h-i,color);
        }
    }
    static void dots(GuiGraphicsExtractor g,int x,int y,int color) {
        for (int i=0;i<9;i++) {
            int a=x+4*(i%3),b=y+4*(i/3);
            g.fill(a,b,a+2,b+2,color);
        }
    }
    private static void center(GuiGraphicsExtractor g,Font f,String s,int x,int y,int max,int color) {
        s=f.plainSubstrByWidth(s,max);
        g.text(f,s,x-f.width(s)/2,y,color,false);
    }
    private void icon(GuiGraphicsExtractor g,MailProfileEditor profile,int id,int x,int y,int bg) {
        if (id==0) { profile.circle(g,x,y,bg); return; }
        int color=COLORS[id];
        pill(g,x,y,20,20,6,color);
        switch(id) {
            case 1 -> {
                g.fill(x+3,y+5,x+9,y+9,0xffffcd63);
                g.fill(x+3,y+7,x+17,y+15,0xffffe092);
                g.fill(x+5,y+9,x+15,y+11,0xffffb449);
            }
            case 2 -> {
                g.fill(x+3,y+5,x+17,y+15,TEXT);
                for(int k=0;k<7;k++) {
                    g.fill(x+3+k,y+5+k,x+4+k,y+7+k,color);
                    g.fill(x+16-k,y+5+k,x+17-k,y+7+k,color);
                }
            }
            case 3 -> {
                g.fill(x+2,y+10,x+18,y+13,0xffffdf73);
                g.fill(x+9,y+1,x+12,y+19,TEXT);
                pill(g,x+5,y+2,10,10,5,0xffee4949);
                for(int k=0;k<4;k++) g.fill(x+6+k,y+11+k,x+14-k,y+12+k,0xffee4949);
                g.fill(x+8,y+5,x+12,y+9,TEXT);
            }
            case 4 -> {
                for(int k=0;k<5;k++) {
                    int a=x+(k==4?9:4+10*(k%2)),b=y+(k==4?9:4+10*(k/2));
                    g.fill(a,b,a+3,b+3,TEXT);
                }
            }
            case 5 -> { for (int k=0;k<3;k++) g.fill(x+4+5*k,y+12-4*k,x+7+5*k,y+16,INNER); }
            case 6 -> {
                for(int i=0;i<4;i++) g.fill(x+9-2*i,y+3+i,x+11+2*i,y+4+i,INNER);
                for(int i=0;i<3;i++) g.fill(x+5+4*i,y+8,x+7+4*i,y+14,INNER);
                g.fill(x+3,y+15,x+17,y+17,INNER);
            }
            case 7 -> {
                g.fill(x+8,y+4,x+10,y+14,INNER);
                g.fill(x+10,y+4,x+16,y+7,INNER);
                pill(g,x+4,y+11,6,5,2,INNER);
            }
            case 8 -> {
                pill(g,x+3,y+4,14,11,3,TEXT);
                g.fill(x+5,y+14,x+8,y+17,TEXT);
                g.fill(x+6,y+8,x+8,y+11,color);
                g.fill(x+12,y+8,x+14,y+11,color);
            }
            case 9 -> {
                pill(g,x+9,y+3,8,8,4,TEXT);
                pill(g,x+3,y+11,7,6,3,TEXT);
                for (int k=0;k<6;k++) g.fill(x+6+k,y+12-k,x+9+k,y+15-k,TEXT);
                g.fill(x+11,y+5,x+15,y+9,color);
            }
            case 10 -> { for (int k=5;k<=14;k+=4) g.fill(x+4,y+k,x+16,y+k+2,INNER); }
            case 11 -> { g.fill(x+4,y+3,x+16,y+7,TEXT); dots(g,x+5,y+9,INNER); }
        }
    }
    void draw(GuiGraphicsExtractor g,Font f,MailProfileEditor profile,MailSite mail,int mx,int my) {
        int hot=hit(mx,my);
        g.nextStratum();
        if (panel==ACCOUNT) {
            pill(g,228,51,186,96,10,DARK);
            profile.circle(g,311,58,DARK);
            center(g,f,profile.displayName(),321,83,170,TEXT);
            center(g,f,mail.profileLabel(),321,99,176,0xffb8cdfa);
            pill(g,241,119,160,20,9,hot==0?HOT:0xff304570);
            center(g,f,tr(mail.hasAddress()?"manageMail":"openMail"),321,125,156,TEXT);
            return;
        }
        pill(g,212,51,202,161,11,DARK);
        pill(g,217,56,188,151,9,INNER);
        g.text(f,tr("services"),227,62,TEXT,false);
        g.fill(408,73,410,199,HOT);
        pill(g,407,73+offset*63,4,63,2,0xff758197);
        for (int i=0;i<9;i++) {
            int id=i+offset*3,x=218+i%3*62,y=74+i/3*44;
            if (hot==id) pill(g,x,y,62,43,7,HOT);
            icon(g,profile,id,x+21,y+4,hot==id?HOT:INNER);
            String label=TITLES[id];
            if (id==0 || id>=10) label=tr(label);
            center(g,f,label,x+31,y+29,60,TEXT);
        }
    }
}
