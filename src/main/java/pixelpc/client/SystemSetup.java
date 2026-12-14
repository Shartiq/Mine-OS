package pixelpc.client;

import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import pixelpc.Edition;
import pixelpc.PcSpecs;

final class SystemSetup {
    private static final int WHITE=0xfff1f6ff, MUTED=0xffb6cbe7, OK=0xff74edc0, WARN=0xffffb48b;
    private final Font font;
    private final PcSpecs pc;
    private final Apps apps;
    private final boolean guest;
    private final Consumer<Edition> submit;
    private Edition selected;
    private boolean programs,waiting;
    private int page,remaining,timeout;
    private String error="";

    SystemSetup(Font font,PcSpecs pc,Apps apps,boolean guest,Consumer<Edition> submit) {
        this.font=font;
        this.pc=pc;
        this.apps=apps;
        this.guest=guest;
        this.submit=submit;
    }
    private static String tr(String key) { return Component.translatable("gui.pixelpc.os."+key).getString(); }
    private int duration() { return pc.installTicks()+20; }
    void fail(String reason) { waiting=false; remaining=0; selected=null; error=reason; }
    void tick() {
        if (waiting && --timeout<=0) fail("timeout");
        if (remaining>0 && --remaining==0) {
            if (!apps.readyForRestart()) { fail("saving"); return; }
            waiting=true;
            timeout=200;
            submit.accept(selected);
        }
    }
    boolean back() {
        if (waiting) return false;
        if (selected==null) return true;
        remaining=0;
        selected=null;
        return false;
    }
    boolean click(double x,double y) {
        if (waiting) return false;
        if (x>=364 && x<383 && y>=14 && y<33) return back();
        if (selected!=null) {
            if (y>=146 && y<166) {
                if (x>=89 && x<201) return back();
                if (x>=215 && x<335 && remaining==0) {
                    if (!apps.readyForRestart()) fail("saving");
                    else remaining=duration();
                }
            }
            return false;
        }
        error="";
        if (x>=46 && x<378 && y>=36 && y<54) {
            programs=x>=212;
            page=0;
        } else if (programs) {
            if (y>=185 && y<204 && x>=315 && x<378)
                page=Math.clamp(page+(x<346?-1:1),0,Math.max(0,(apps.programs().size()-1)/6));
        } else if (x>=46 && x<378 && y>=59 && y<179) {
            var os=Edition.values()[(int)(y-59)/30];
            if (guest) error="guest";
            else if (os.needs.supports(pc) && os!=pc.installed()) selected=os;
        }
        return false;
    }
    private void text(GuiGraphicsExtractor g,String s,int x,int y,int width,int color) {
        g.text(font,font.plainSubstrByWidth(s,width),x,y,color,false);
    }
    private void button(GuiGraphicsExtractor g,String label,int x,int y,int w,int color) {
        g.fill(x,y,x+w,y+18,color);
        text(g,label,x+Math.max(3,(w-font.width(label))/2),y+5,w-6,WHITE);
    }
    void draw(GuiGraphicsExtractor g,int mx,int my) {
        g.fill(0,0,424,220,0x99071224);
        g.fill(38,10,386,209,0xff111e33);
        g.fill(38,10,386,12,OK);
        text(g,"Mine-OS "+pc.system().title+"   /   "+pc.processor()+"   /   "+pc.ram()+" GB",47,19,307,WHITE);
        button(g,"×",364,14,19,0xffac4359);
        button(g,tr("systems"),46,36,165,programs?0xff253858:0xff285fbb);
        button(g,tr("apps"),213,36,165,programs?0xff285fbb:0xff253858);
        if (selected!=null) {
            text(g,"Mine-OS "+pc.system().title+"  →  Mine-OS "+selected.title,64,76,295,OK);
            text(g,tr("restart"),64,96,295,WHITE);
            text(g,tr("keep"),64,110,295,MUTED);
            if (remaining!=0 || waiting) {
                int percent=100-remaining*100/duration();
                g.fill(64,128,357,132,0xff35455d);
                g.fill(64,128,64+293*percent/100,132,OK);
                text(g,percent+"%",250,151,60,OK);
            } else button(g,tr("install"),215,146,120,0xff087862);
            if (!waiting) button(g,tr("cancel"),89,146,112,0xff394f71);
            return;
        }
        if (programs) {
            List<DesktopApp> list=apps.programs();
            for (int i=0;i<6 && page*6+i<list.size();i++) {
                var app=list.get(page*6+i);
                var req=AppSession.requirements(app);
                boolean ok=req.supports(pc);
                int y=59+i*20;
                g.fill(46,y,378,y+18,0xff1c304c);
                text(g,app.title(),52,y+5,103,WHITE);
                text(g,(ok?"✓ ":tr("need")+" ")+req.summary(ok?null:pc),161,y+5,213,ok?OK:WARN);
            }
            text(g,tr("minimum")+"   "+(page+1)+" / "+Math.ceilDiv(list.size(),6),47,190,260,MUTED);
            button(g,"<",315,185,30,0xff304977);
            button(g,">",348,185,30,0xff304977);
            return;
        }
        for (var os:Edition.values()) {
            int y=59+os.ordinal()*30;
            boolean ok=os.needs.supports(pc);
            boolean hover=mx>=46 && mx<378 && my>=y && my<y+30;
            g.fill(46,y,378,y+28,ok && hover?0xff2a4972:0xff1b304c);
            g.fill(46,y,49,y+28,ok?OK:WARN);
            text(g,os.title,56,y+5,66,WHITE);
            text(g,tr(os.name()),130,y+5,240,MUTED);
            String state=os==pc.installed()?(ok?"active":"inactive"):os==pc.system()?"fallback":ok?"install":"need";
            text(g,tr(state),56,y+16,112,ok?OK:WARN);
            text(g,os.needs.summary(ok?null:pc),170,y+16,202,ok?MUTED:WARN);
        }
        String info=!error.isEmpty()?error:guest?"guest":pc.system()!=pc.installed()?"recovery":"hint";
        text(g,tr(info),47,190,330,error.isEmpty()?MUTED:WARN);
    }
}
