package pixelpc.client.apps.mineium;

import java.time.*;
import java.time.format.DateTimeFormatter;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import pixelpc.Control;
import pixelpc.MailNews;
import pixelpc.client.DesktopApp;

final class MailNewsView {
    private static final int BLUE=0xff305dc7, INK=0xff1b3051, PALE=0xffe5edfc, WHITE=0xffffffff;
    private static final DateTimeFormatter DATE=DateTimeFormatter.ofPattern("dd.MM HH:mm").withZone(ZoneId.systemDefault());
    private static final String[] TABS={"news","spam","sources"};
    private final DesktopApp.Context ctx;
    private MailNews feed=MailNews.decode("",0);
    private MailNews.Letter current;
    private int tab,page,wait;
    private boolean open,failed;

    MailNewsView(DesktopApp.Context ctx) { this.ctx=ctx; }
    boolean open() { return open; }
    void close() { open=false; current=null; }
    void show() {
        open=true;
        tab=page=0;
        current=null;
        send("list","");
    }
    boolean back() {
        if (!open) return false;
        if (current!=null) current=null;
        else close();
        return true;
    }
    void tick() { if (wait>0 && --wait==0) failed=true; }
    private void send(String op,String value) {
        if (!ClientPlayNetworking.canSend(Control.TYPE)) { failed=true; return; }
        failed=false;
        wait=120;
        ClientPlayNetworking.send(new Control("mailNews",op,value));
    }
    void receive(Control cmd) {
        if (!cmd.target().equals(ctx.account().toString())) return;
        wait=0;
        try {
            feed=MailNews.decode(cmd.value(),0);
            failed=false;
        } catch (RuntimeException ex) { failed=true; }
    }
    private void toggle(MailNews.Sender sender) {
        send(feed.muted(sender)?"resume":"mute",sender.name());
    }
    void click(double x,double y) {
        if (x<161 || x>=407 || wait>0) return;
        if (failed) { send("list",""); return; }
        if (y>=87 && y<104) {
            tab=(int)(x-161)/82;
            current=null;
            page=0;
            return;
        }
        if (current!=null) {
            if (y>=171 && y<190) {
                if (x<240) current=null;
                else toggle(current.topic().sender);
            }
            return;
        }
        int row=(int)(y-106)/22;
        if (tab==2) {
            if (y>=106 && y<172) toggle(MailNews.Sender.values()[row]);
            return;
        }
        var letters=feed.folder(tab==1);
        int index=page*3+row;
        if (y>=106 && y<172 && index<letters.size()) {
            current=letters.get(index);
            if (!current.read()) send("read",Long.toString(current.id()));
        } else if (y>=173 && y<191) {
            if (x<210 && page>0) page--;
            if (x>=358 && (page+1)*3<letters.size()) page++;
        }
    }
    private static String tr(String key) {
        return Component.translatable("gui.pixelpc.mail."+key).getString();
    }
    private void text(GuiGraphicsExtractor g,String s,int x,int y,int w,int color) {
        var f=ctx.mc().font;
        g.text(f,f.plainSubstrByWidth(s,w),x,y,color,false);
    }
    private void button(GuiGraphicsExtractor g,String s,int x,int y,int w,boolean active) {
        g.fill(x,y,x+w,y+17,active?BLUE:PALE);
        var f=ctx.mc().font;
        String t=f.plainSubstrByWidth(s,w-4);
        g.text(f,t,x+(w-f.width(t))/2,y+5,active?WHITE:BLUE,false);
    }
    private String action(MailNews.Sender s) { return tr(feed.muted(s)?"resume":"mute"); }
    void draw(GuiGraphicsExtractor g) {
        g.fill(161,87,408,192,WHITE);
        for (int i=0;i<3;i++) button(g,tr(TABS[i]),161+i*82,87,81,i==tab);
        if (failed || wait>0) {
            text(g,failed?tr("retry"):"...",172,130,225,BLUE);
            return;
        }
        if (tab==2) {
            int y=108;
            for (var s:MailNews.Sender.values()) {
                text(g,s.name(),170,y+5,94,INK);
                button(g,action(s),268,y,133,!feed.muted(s));
                y+=22;
            }
            return;
        }
        if (current!=null) {
            var topic=current.topic();
            text(g,topic.sender.name()+"   "+DATE.format(Instant.ofEpochSecond(current.time())),169,110,229,BLUE);
            text(g,tr(topic.name()),169,124,229,INK);
            String body=tr(topic.name()+"Body");
            var font=ctx.mc().font;
            int y=137;
            while (!body.isEmpty() && y<167) {
                String line=font.plainSubstrByWidth(body,228);
                if (line.length()<body.length() && line.lastIndexOf(' ')>0) line=line.substring(0,line.lastIndexOf(' '));
                text(g,line,169,y,228,INK);
                body=body.substring(line.length()).stripLeading();
                y+=10;
            }
            button(g,"<",165,172,70,false);
            button(g,action(topic.sender),240,172,161,true);
            return;
        }
        var letters=feed.folder(tab==1);
        if (letters.isEmpty()) { text(g,tr("emptyNews"),172,131,222,INK); return; }
        int pages=(letters.size()+2)/3;
        page=Math.min(page,pages-1);
        for (int i=0;i<3 && page*3+i<letters.size();i++) {
            var l=letters.get(page*3+i);
            int y=106+22*i;
            g.fill(164,y,404,y+21,l.read()?WHITE:PALE);
            if (!l.read()) g.fill(164,y,167,y+21,BLUE);
            text(g,l.topic().sender.name(),171,y+2,126,BLUE);
            text(g,DATE.format(Instant.ofEpochSecond(l.time())),331,y+2,72,BLUE);
            text(g,tr(l.topic().name()),171,y+12,230,INK);
        }
        if (page>0) button(g,"<",165,173,44,false);
        text(g,(page+1)+" / "+pages,270,178,66,INK);
        if (page+1<pages) button(g,">",358,173,44,false);
    }
}
