package pixelpc.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

final class DesktopTray {
    private static final int WHITE=0xfff4f7ff, SOFT=0xffb5c7df, PANEL=0xff161f32;
    private final Apps apps;
    private final NotificationLog log;
    private final DesktopPreferences prefs;
    private final Font font;
    private final boolean guest;
    private final Runnable settings;
    private int panel;
    private boolean sliding;

    DesktopTray(Apps apps,Font font,DesktopPreferences prefs,boolean guest,Runnable settings) {
        this.apps=apps;
        log=apps.notifications;
        this.font=font;
        this.prefs=prefs;
        this.guest=guest;
        this.settings=settings;
    }
    private String tr(String key) { return Component.translatable("gui.pixelpc.fs."+key).getString(); }
    boolean active() { return panel!=0; }
    void toggle(int value) {
        boolean hide=panel==value;
        close();
        if (!hide) panel=value;
        if (panel==2) log.open();
    }
    void close() { release(); panel=0; log.viewing=false; }
    private void apply() {
        DesktopAudio.set(prefs.output());
        if (!guest && !sliding) prefs.save();
    }
    boolean drag(double x) {
        if (!sliding) return false;
        prefs.volume=Math.clamp((int)Math.round((x-212)/2),0,100);
        prefs.muted=false;
        apply();
        return true;
    }
    void release() { if (sliding) { sliding=false; apply(); } }
    void scroll(double delta) {
        int step=(int)Math.signum(delta);
        if (panel==2) log.scroll(-step);
        else if (panel==1 && step!=0) {
            prefs.volume=Math.clamp(prefs.output()+step*5,0,100);
            prefs.muted=false;
            apply();
        }
    }
    void click(double x,double y) {
        if (panel>=3) { close(); return; }
        if (x<204 || x>=420 || y>=216 || y<(panel==1?116:10)) { close(); return; }
        if (panel==2) {
            if (y<33) {
                if (x>=348) log.clear();
            } else if (y<56) {
                if (x<302) log.filter(); else log.readAll();
            } else if (y<211) {
                var n=log.at(log.offset+(int)(y-56)/31);
                if (n==null) return;
                if (x>=396) log.dismiss(n);
                else {
                    log.read(n);
                    if (n.target()!=null) {
                        close();
                        apps.openNotification(n.target());
                    }
                }
            }
        } else if (y>=137 && y<157) {
            sliding=true;
            drag(x);
        } else if (y>=160 && y<182) {
            if (x<310) {
                if (prefs.volume==0) { prefs.volume=50; prefs.muted=false; }
                else prefs.muted=!prefs.muted;
            } else prefs.quiet=!prefs.quiet;
            apply();
        } else if (y>=186 && y<210) {
            close();
            settings.run();
        }
    }
    void draw(GuiGraphicsExtractor g,int x,int y,boolean toast,String language) {
        int accent=prefs.color();
        for (int i=0;i<2;i++) {
            int l=330+i*23;
            if (panel==i+1 || (y>=220 && x>=l && x<l+23)) g.fill(l,222,l+23,240,0xff344463);
        }
        if (panel>=3 || (y>=220 && x>=284 && x<330)) {
            boolean lang=panel==4 || (panel!=3 && x<310);
            g.fill(lang?284:310,222,lang?310:330,240,0xff344463);
        }
        g.text(font,language,297-font.width(language)/2,226,WHITE,false);
        for (int i=0;i<3;i++) {
            int top=225+4*i, radius=6-2*i;
            g.fill(320-radius,top,321+radius,top+2,SOFT);
            g.fill(318-radius,top+1,320-radius,top+3,SOFT);
            g.fill(321+radius,top+1,323+radius,top+3,SOFT);
        }
        g.fill(319,236,322,238,SOFT);
        int sound=DesktopAudio.muted()?SOFT:accent;
        g.fill(335,229,338,233,sound);
        for (int i=0;i<4;i++) g.fill(338+i,229-i,339+i,233+i,sound);
        if (DesktopAudio.muted()) g.text(font,"x",344,226,0xffff8998,false);
        else { g.fill(344,229,345,233,sound); g.fill(347,227,348,235,sound); }
        int bell=prefs.quiet?SOFT:WHITE;
        g.fill(361,227,368,234,bell);
        g.fill(363,225,366,228,bell);
        g.fill(359,233,370,235,bell);
        g.fill(363,236,366,237,bell);
        if (log.unread>0) {
            g.fill(364,221,377,232,accent);
            String count=String.valueOf(log.unread);
            g.text(font,count,371-font.width(count)/2,223,0xff111827,false);
        }
        if (panel==0 && (!toast || prefs.quiet || log.ticks<=0 || log.items.isEmpty())) return;
        g.nextStratum();
        int top=panel==2?10:panel==1?116:181;
        g.fill(204,top,420,216,PANEL);
        g.fill(204,top,420,top+1,accent);
        if (panel>=3) {
            g.text(font,panel==3?"Wi-Fi":tr("layout")+"   "+language,212,187,accent,false);
            g.text(font,tr(panel==3?"wifi":language.equals("--")?"unknownLayout":"winSpace"),212,201,WHITE,false);
            return;
        }
        if (panel==0) { row(g,log.items.getFirst(),184,false); return; }
        if (panel==2) {
            g.text(font,tr("alerts")+" ("+log.count()+")",212,19,WHITE,false);
            g.text(font,tr("clearLog"),352,19,x>=348 && y<33?accent:SOFT,false);
            g.fill(208,34,300,52,log.onlyNew?accent:0xff283955);
            g.text(font,tr("unread")+" "+log.unread,213,39,log.onlyNew?PANEL:WHITE,false);
            g.text(font,tr("readAll"),306,39,x>=302 && y>=33 && y<56?accent:SOFT,false);
            if (log.count()==0) g.text(font,tr("noAlerts"),212,68,SOFT,false);
            for (int i=0;i<5 && i+log.offset<log.count();i++) {
                int t=56+i*31;
                boolean over=x>=204 && x<420 && y>=t && y<t+31;
                row(g,log.at(log.offset+i),t,over);
                g.text(font,"x",402,t+10,over && x>=396?0xffff8998:SOFT,false);
            }
            if (log.count()>5) {
                int t=56+130*log.offset/(log.count()-5);
                g.fill(417,t,419,t+25,accent);
            }
        } else {
            g.text(font,tr("volume"),212,124,WHITE,false);
            g.text(font,prefs.output()+"%",384,124,accent,false);
            int end=212+2*prefs.output();
            g.fill(212,145,412,149,0xff405171);
            g.fill(212,145,end,149,accent);
            g.fill(end-2,141,end+2,153,WHITE);
            g.fill(210,160,308,182,DesktopAudio.muted()?0xff47598a:0xff253450);
            g.fill(311,160,414,182,prefs.quiet?0xff47598a:0xff253450);
            g.text(font,tr("silent"),216,167,DesktopAudio.muted()?accent:WHITE,false);
            g.text(font,tr("quiet"),316,167,prefs.quiet?accent:WHITE,false);
            g.fill(210,186,414,210,y>=186 && y<210?0xff35496a:0xff23304a);
            g.text(font,tr("personalize")+"  >",216,194,accent,false);
        }
    }
    private void row(GuiGraphicsExtractor g,NotificationLog.Notice n,int t,boolean hover) {
        g.fill(208,t,416,t+29,hover?0xff35496a:0xff23304a);
        if (n.fresh()) g.fill(208,t,210,t+29,prefs.color());
        g.text(font,font.plainSubstrByWidth(n.title(),140),214,t+4,n.fresh()?prefs.color():SOFT,false);
        g.text(font,n.time(),361,t+4,SOFT,false);
        g.text(font,font.plainSubstrByWidth(n.detail(),180),214,t+16,WHITE,false);
    }
}
