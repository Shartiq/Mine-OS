package pixelpc.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

// The classic shell uses the same session, launcher and window controls as the modern desktop.
final class Retro {
    static final int BLUE=0xff245ed2, WHITE=0xffffffff, INK=0xff11356b;
    private static final int GREEN=0xff268632;
    private Retro() {}

    static void bar(GuiGraphicsExtractor g,int l,int t,int r,int b,int light,int base) {
        g.fill(l,t,r,b,0xff073b98);
        g.fillGradient(l+1,t+1,r-1,b-1,light,base);
        g.fill(l+2,t+1,r-2,t+2,0x70ffffff);
    }

    private static void cube(GuiGraphicsExtractor g,int x,int y,int s) {
        for (int i=0;i<6;i++) {
            int dy=Math.abs(2*i-5)*s/2;
            g.fill(x+i*s,y+dy,x+(i+1)*s,y+dy+3*s,0xffa2ed51);
            g.fill(x+i*s,y+dy+3*s,x+(i+1)*s,y+dy+4*s,i<3?0xff489c32:0xff32752d);
            g.fill(x+i*s,y+dy+4*s,x+(i+1)*s,y+dy+6*s,i<3?0xffc58445:0xff895333);
        }
    }

    static void boot(GuiGraphicsExtractor g,Font font,float time,pixelpc.PcSpecs specs) {
        g.fill(0,0,320,240,0xff030408);
        cube(g,145,49,5);
        g.pose().pushMatrix();
        g.pose().translate(160,101).scale(2.1f,2.1f);
        g.text(font,"Mine-OS",-font.width("Mine-OS")/2,0,WHITE,false);
        g.pose().popMatrix();
        g.text(font,"Retro",182,120,0xffffa04c,false);
        g.fill(112,152,208,164,0xffadbbcb);
        g.fill(113,153,207,163,0xff090c12);
        for (int i=0;i<4;i++) {
            int x=114+(int)(time*2.8f)%120-24+i*6;
            if (x>=114 && x<=201) g.fillGradient(x,154,x+5,162,0xff91c7ff,0xff1748ed);
        }
        g.text(font,specs.processor()+"   /   "+specs.ram()+" GB   /   "+specs.graphics(),12,218,0xffb4bbcb,false);
    }

    static void taskbar(GuiGraphicsExtractor g,Font font,String start,int tint,boolean hover) {
        bar(g,-1,220,425,241,tint==0?0xff4797ff:tint+0x242424,tint==0?0xff114cc4:tint);
        g.fill(0,224,424,226,0x25002a98);
        bar(g,283,220,427,241,tint==0?0xff44c5ff:tint+0x383838,tint==0?0xff0274bc:tint);
        g.fill(284,222,285,239,0xffb1e9ff);
        bar(g,-2,220,58,241,hover?0xffa8f579:0xff7fcd50,hover?0xff20862a:0xff116d28);
        g.fill(56,224,59,237,0xff227b2c);
        cube(g,4,222,2);
        g.text(font,font.plainSubstrByWidth(start,36),19,226,WHITE);
    }

    static void frame(GuiGraphicsExtractor g,int l,int t,int r,int b,boolean active,int mx,int my) {
        g.fill(l,t,r,b,active?0xff064cc9:0xff7493c9);
        bar(g,l,t,r,t+17,active?0xff589eff:0xff9eb8e5,active?0xff0345cf:0xff5275af);
        for (int i=0;i<3;i++) {
            int x=r-59+i*20;
            boolean hover=mx>=x-1 && mx<x+19 && my>=t && my<t+17;
            int light=i==2?0xffff9871:0xff7db3ff;
            int base=i==2?0xffc6320b:0xff1b59c3;
            bar(g,x,t+1,x+18,t+16,hover?0xffffdeae:light,base);
        }
    }

    static void start(GuiGraphicsExtractor g,Font font,String user,boolean signed,int mx,int my) {
        g.fill(3,29,271,220,0x55002158);
        g.fill(0,26,268,220,0xff0753c4);
        bar(g,0,26,268,53,0xff559eff,0xff1656b8);
        g.fill(3,53,141,191,WHITE);
        g.fill(142,53,265,191,0xffd5e8ff);
        g.fill(3,51,265,53,0xffffb140);
        g.fill(7,29,29,50,WHITE);
        g.fill(8,30,28,49,0xff4881d6);
        cube(g,12,31,2);
        g.text(font,font.plainSubstrByWidth(user,135),36,35,WHITE);
        g.text(font,"Mine-OS Retro",181,36,0xffd2edff,false);
        g.text(font,Component.translatable("gui.pixelpc.start").getString(),10,58,INK,false);
        g.fill(9,70,135,71,0xffc8d5e4);
        String[] labels={Component.translatable("gui.pixelpc.fs.title").getString(),
            Component.translatable("gui.pixelpc.fs.search").getString(),
            Component.translatable("gui.pixelpc.settings").getString(),
            Component.translatable("gui.pixelpc.about").getString(),LoginPanel.tr("switch")};
        int[] colors={0xffffb329,0xff388acb,0xff6597b2,0xff1a74dd,0xff41a843};
        for (int i=0;i<5;i++) {
            int y=55+i*27;
            boolean hot=mx>=142 && mx<265 && my>=y && my<y+27;
            if (hot) g.fill(142,y,265,y+27,BLUE);
            g.fill(149,y+7,162,y+20,0xff3562a2);
            g.fillGradient(149,y+7,161,y+19,0xffffffff,colors[i]);
            g.fill(151,y+9,159,y+17,colors[i]);
            g.text(font,font.plainSubstrByWidth(labels[i],94),167,y+9,hot?WHITE:INK,false);
        }
        bar(g,0,191,268,221,0xff559eff,0xff0a56bf);
        for (int i=0;i<3;i++) {
            if (i<2 && !signed) continue;
            int x=5+i*87;
            if (mx>=x && mx<x+87 && my>=191 && my<220) g.fill(x,194,x+85,217,0xff124795);
            bar(g,x+3,198,x+19,214,0xffffeea2,i==2?0xffe33414:i==1?0xffe49205:GREEN);
            g.text(font,i==2?"×":i==1?"#":"i",x+8,202,WHITE,false);
            String label=i==0?"MineID":i==1?LoginPanel.tr("lock"):Component.translatable("gui.pixelpc.exit").getString();
            g.text(font,font.plainSubstrByWidth(label,60),x+22,202,WHITE,false);
        }
    }
}
