package pixelpc.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import pixelpc.TvBulletin;

final class TvPrograms {
    private static String text(String key,Object... values) {
        return Component.translatable("gui.pixelpc.tv"+key,values).getString();
    }
    private static void center(GuiGraphicsExtractor g,Font f,String label,int x,int y,int color) {
        g.text(f,label,x-f.width(label)/2,y,color,false);
    }

    static void draw(GuiGraphicsExtractor g,Font f,int w,int h,int channel,String name,long time,
                     long receivedAt,TvBulletin report) {
        float s=Math.min(w/320f,h/180f);
        g.fill(0,0,w,h,0xff060b19);
        g.pose().pushMatrix();
        g.pose().translate((w-320*s)/2,(h-180*s)/2).scale(s,s);
        if (channel==5) cartoon(g,f,Math.floorMod(time,600));
        else if (report==null) center(g,f,text("Loading"),160,86,0xffb3cafa);
        else if (channel==3) news(g,f,report,time);
        else weather(g,f,report,time,Math.max(0,time-receivedAt));
        g.fill(0,0,320,20,0xff0e1831);
        g.fill(0,0,4,20,channel==3?0xfffe6c69:channel==4?0xff53ddee:0xfffbc952);
        g.text(f,"0"+channel+"  /  "+name,11,6,0xfff1f7ff,false);
        g.text(f,"Esc",292,6,0xffaebfdf,false);
        g.pose().popMatrix();
    }

    private static void cloud(GuiGraphicsExtractor g,int x,int y,int color) {
        g.fill(x-21,y,x+21,y+7,color);
        g.fill(x-14,y-6,x+12,y,color);
        g.fill(x-6,y-11,x+7,y-6,color);
    }

    private static void news(GuiGraphicsExtractor g,Font f,TvBulletin b,long time) {
        g.fill(0,20,320,116,0xff82cee6);
        for (int i=0;i<4;i++) cloud(g,Math.floorMod(time/4+96*i,384)-32,42+i%2*13,0xffdef5ff);
        g.fill(0,95,320,127,0xff648954);
        for (int x=4;x<320;x+=54) {
            int y=66+(x%7)*2;
            g.fill(x+4,y,x+42,109,0xffdfb67c);
            g.fill(x+30,y-16,x+35,y,0xff654543);
            g.fill(x+14,y-10,x+32,y,0xffa14d3d);
            g.fill(x+7,y-5,x+39,y,0xffb75540);
            g.fill(x,y,x+46,y+6,0xff7c3930);
            g.fill(x+9,y+10,x+18,y+18,0xffffef9b);
            g.fill(x+25,90,x+35,109,0xff744b37);
        }
        g.fill(0,110,320,180,0xff111e38);
        g.fill(0,110,320,113,b.status()==2?0xffff4747:0xff61e6c1);
        center(g,f,text("Village"+b.status()),160,121,0xffffffff);
        center(g,f,text("Residents",b.first(),b.second()),160,140,0xff9df2dd);
        center(g,f,text("Coverage"),160,160,0xffabbede);
    }

    private static void weather(GuiGraphicsExtractor g,Font f,TvBulletin b,long time,long elapsed) {
        int now=b.status();
        boolean wet=now>=1 && now<=3;
        g.fill(0,20,320,180,wet?0xff283756:0xff1a527a);
        if (now==TvBulletin.UNAVAILABLE) {
            center(g,f,text("Sky5"),160,90,0xffdfedff);
            return;
        }
        if (!wet) {
            g.fill(143,43,177,73,0xffffb544);
            g.fill(148,38,172,78,0xffffdb6d);
            g.fill(143,48,177,68,0xffffdb6d);
            cloud(g,186+(int)(6*Math.cos(time*.04)),75,0xffe6f4ff);
        } else {
            for (int i=0;i<20;i++) {
                int x=125+i*47%70,y=60+Math.floorMod(time*(now==2?1:3)+7*i,31);
                g.fill(x,y,x+2,y+(now==2?2:5),now==2?0xffffffff:0xff71cffe);
            }
            cloud(g,149,55,0xff92aac7);
            cloud(g,173,51,0xffc7d8ed);
            if (now==TvBulletin.STORM) {
                g.fill(157,57,165,71,0xffffda5a);
                g.fill(162,68,169,83,0xffffda5a);
            }
        }
        center(g,f,text("Sky"+now),160,101,0xffffffff);
        g.fill(14,122,306,166,0xff11223d);
        center(g,f,text("Forecast"),160,130,0xff8fcfeb);
        long seconds=Math.max(0,b.second()-elapsed+19)/20;
        String next=b.second()<0?text("Stable"):seconds==0?text("Loading"):
            text(b.first()==now?"AtLeast":"Next",text("Sky"+b.first()),seconds);
        center(g,f,next,160,148,0xffffffff);
    }

    // One world clock drives the chase, the catch and the short bakery spot.
    private static void cartoon(GuiGraphicsExtractor g,Font f,int t) {
        if (t>=500) {
            g.fill(0,20,320,180,0xff553452);
            g.fill(12,30,308,170,0xff733b50);
            int y=73+(int)(4*Math.sin(t*.16));
            g.fill(129,y,191,y+22,0xffc46934);
            g.fill(135,y-6,185,y+16,0xffffb956);
            for (int x=143;x<=175;x+=16) g.fill(x,y-6,x+6,y+6,0xffffde8e);
            center(g,f,text("Ad"),160,42,0xffffc786);
            center(g,f,text("Bakery"),160,113,0xffffffff);
            center(g,f,text("Bread"),160,133,0xffffdba6);
            return;
        }
        g.fill(0,20,320,180,0xff292856);
        for (int i=0;i<41;i++) {
            int x=i*59%318,y=26+i*23%79;
            g.fill(x,y,x+2,y+2,(t/12+i)%5==0?0xffffeeba:0xff8989c5);
        }
        g.fill(254,39,277,62,0xffffedba);
        g.fill(251,36,272,56,0xff292856);
        for (int i=0;i<12;i++) {
            int x=Math.floorMod(i*34-Math.min(t,340)/3,408)-44;
            int y=79+(i*19)%35;
            g.fill(x+16,y,x+23,142,0xff101c36);
            for (int k=0;k<4;k++) g.fill(x+15-5*k,y+8*k,x+24+5*k,y+8*k+11,0xff154451);
        }
        g.fill(0,138,320,180,0xff122738);
        g.fill(0,138,320,142,0xff397469);
        int x=20+Math.min(t,340)*209/340;
        int hop=t<340?(int)(6*Math.abs(Math.sin(t*.18))):0;
        int y=133-hop;
        g.fill(x-14,y-11,x+1,y-4,0xffe2703b);
        g.fill(x-18,y-14,x-11,y-6,0xffffedce);
        g.fill(x,y-12,x+24,y,0xffff883e);
        for (int i=0;i<2;i++) {
            int leg=x+3+13*i+(t<340?(i*2-1)*(int)(3*Math.sin(t*.18)):0);
            g.fill(leg,y,leg+5,y+5,0xff602e34);
        }
        g.fill(x+14,y-26,x+19,y-18,0xffd26032);
        g.fill(x+25,y-26,x+30,y-18,0xffd26032);
        g.fill(x+13,y-21,x+31,y-7,0xffff973d);
        g.fill(x+23,y-13,x+36,y-7,0xffffedce);
        g.fill(x+33,y-14,x+37,y-11,0xff201c2b);
        g.fill(x+25,y-18,x+28,y-15,0xff201c2b);
        double settle=Math.clamp((t-340)/60.0,0,1);
        int fx=x+35+(int)((1-settle)*(26+11*Math.sin(t*.08)));
        int fy=y-17-(int)((1-settle)*(20+13*Math.cos(t*.09)));
        g.fill(fx-6,fy-6,fx+7,fy+7,0x44ffdb62);
        g.fill(fx-2,fy-2,fx+3,fy+3,0xfffff590);
        center(g,f,text(t<160?"Fox":t<400?"Chase":"Friend"),160,156,0xffffedce);
    }
}
