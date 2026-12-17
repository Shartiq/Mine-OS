package pixelpc.client.apps.mineium;

import java.util.Locale;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import pixelpc.Control;
import pixelpc.client.DesktopApp;

// Mineium's internal sites never pass mail, codes or login actions to Chromium.
final class MailSite {
    private static final int INK=0xff1b3051, BLUE=0xff305dc7, WHITE=0xffffffff, GOLD=0xffffcc64;
    private final DesktopApp.Context ctx;
    private final Runnable inbox,dime;
    private String address="",code="",input="",status="",pending="";
    private boolean linked,read;
    boolean auth;
    private int timeout;
    private final MailProfileEditor profile;
    private final MailNewsView news;
    MailSite(DesktopApp.Context ctx,Runnable inbox,Runnable dime,MailProfileEditor profile,MailNewsView news) {
        this.news=news;
        this.profile=profile;
        this.ctx=ctx; this.inbox=inbox; this.dime=dime;
    }
    boolean registered() { return linked; }
    boolean hasAddress() { return !address.isEmpty(); }
    String profileLabel() {
        if (hasAddress()) return address;
        if (status.equals("login") || status.equals("io")) return tr(status);
        return pending.isEmpty()?"MineMail  +  "+tr("create"):"MineMail …";
    }
    String badge() { return linked?address.split("@")[0]:tr("enter"); }
    private static String tr(String key) {
        return Component.translatable("gui.pixelpc.mail."+key).getString();
    }
    void clearInput() { input=code=""; auth=read=false; profile.close(); }
    void tick() {
        news.tick();
        profile.tick();
        if (timeout>0 && --timeout==0) { pending=""; status="io"; }
    }
    private void request(String op,String value) {
        if (!ClientPlayNetworking.canSend(Control.TYPE)) { status="io"; return; }
        pending=op;
        timeout=120;
        status="";
        ClientPlayNetworking.send(new Control("mail",op,value));
    }
    void refresh(boolean mail) {
        if (mail) { read=false; code=""; profile.close(); news.close(); }
        request(mail?"inbox":"status","");
    }
    boolean receive(Control cmd) {
        if (!cmd.target().equals(ctx.account().toString())) return false;
        String[] fields=cmd.value().split("[|]",-1);
        if (fields.length!=4) return false;
        boolean inboxRequest=pending.equals("inbox");
        pending="";
        timeout=0;
        address=fields[0];
        linked=fields[1].equals("1");
        status=fields[2];
        code=fields[3];
        if (status.equals("created") || status.equals("sent") || status.equals("wrong")) input="";
        if (linked) clearInput();
        if (hasAddress() && (!profile.loaded() || inboxRequest || status.equals("created"))) profile.load();
        return status.equals("created") && hasAddress();
    }
    void login() {
        if (linked) { inbox.run(); return; }
        auth=true;
        input="";
        refresh(false);
    }
    boolean type(String text,boolean mail) {
        if (mail && profile.open()) { profile.type(text); return true; }
        if (mail && !address.isEmpty() || !mail && address.isEmpty()) return true;
        String s=(input+text).toLowerCase(Locale.ROOT);
        if (mail && s.endsWith("@minemail")) s=s.substring(0,s.length()-9);
        if (s.matches(mail?"[a-z0-9._-]{0,20}":"[0-9]{0,6}")) input=s;
        return true;
    }
    boolean key(KeyEvent e,boolean mail) {
        if (mail && profile.open()) { profile.key(e); return true; }
        if (e.key()==256) {
            if (mail && news.back()) return true;
            if (mail && read) { read=false; return true; }
            if (!mail) { clearInput(); return true; }
            return false;
        }
        if (e.isPaste()) type(ctx.mc().keyboardHandler.getClipboard().strip(),mail);
        else if (e.key()==259 && !input.isEmpty()) input=input.substring(0,input.length()-1);
        else if (e.key()==257 || e.key()==335) {
            if (mail && address.isEmpty()) submit(true);
            else if (!mail && !address.isEmpty()) submit(false);
        }
        return true;
    }
    private void submit(boolean mail) {
        if (!pending.isEmpty()) return;
        if (mail) request("create",input);
        else if (input.length()==6) request("verify",input);
        else status="digits";
    }
    void click(double x,double y,boolean mail) {
        if (mail && profile.open()) { profile.click(x,y); return; }
        if (!pending.isEmpty()) return;
        if (mail) {
            if (hasAddress() && x>=383 && x<407 && y>=58 && y<82) { profile.edit(); return; }
            if (address.isEmpty()) {
                if (x>=136 && x<344 && y>=151 && y<171) submit(true);
                return;
            }
            if (x>=70 && x<155 && y>=79 && y<97) { news.show(); return; }
            if (news.open() && x>=156) { news.click(x,y); return; }
            if (x<156) {
                if (y>=153 && y<173) profile.edit();
                if (y>=99 && y<118) refresh(true);
                if (y>=126 && y<146) { input=""; auth=!linked; dime.run(); }
            } else if (y>=99 && y<128 && !read) read=true;
            else if (read && !code.isEmpty() && y>=161 && y<182 && x>=170 && x<398) {
                input=code; code=""; auth=true; dime.run();
            }
        } else {
            if (x>=373 && y<80) { clearInput(); return; }
            if (x<128 || x>=352) return;
            if (address.isEmpty()) {
                if (y>=125 && y<147) { input=""; inbox.run(); }
                return;
            }
            if (y>=102 && y<120) {
                if (x<239) request("send","");
                else inbox.run();
            } else if (y>=149 && y<169) submit(false);
        }
    }
    private void text(GuiGraphicsExtractor g,String value,int x,int y,int width,int color) {
        var f=ctx.mc().font;
        g.text(f,f.plainSubstrByWidth(value,width),x,y,color,false);
    }
    private void button(GuiGraphicsExtractor g,String value,int x,int y,int w,int h,int bg,int fg) {
        var f=ctx.mc().font;
        g.fill(x,y,x+w,y+h,bg);
        String s=f.plainSubstrByWidth(value,w-6);
        g.text(f,s,x+(w-f.width(s))/2,y+(h-8)/2,fg,false);
    }
    void draw(GuiGraphicsExtractor g,boolean mail) {
        g.fill(64,53,416,214,mail?0xffeef4ff:0xff131524);
        String notice=!pending.isEmpty()?"...":status.isEmpty()?"":tr(status);
        if (mail) {
            g.fill(75,65,92,77,BLUE);
            for (int i=0;i<8;i++) {
                int y=66+i*3/4;
                g.fill(76+i,y,77+i,y+2,WHITE);
                g.fill(90-i,y,91-i,y+2,WHITE);
            }
            text(g,"MineMail",98,67,67,INK);
            text(g,address,169,67,205,BLUE);
            if (hasAddress()) profile.badge(g);
            if (hasAddress() && profile.open()) { profile.draw(g); return; }
            if (address.isEmpty()) {
                g.fill(114,86,366,186,WHITE);
                text(g,tr("new"),136,94,220,INK);
                text(g,tr("format"),136,109,217,BLUE);
                g.fill(136,124,344,143,0xffe5edfc);
                text(g,input+"_",141,130,136,INK);
                text(g,"@minemail",279,130,65,BLUE);
                button(g,tr("create"),136,151,208,20,BLUE,WHITE);
            } else {
                button(g,tr("news"),70,79,85,18,news.open()?BLUE:0xffd5e5ff,news.open()?WHITE:BLUE);
                button(g,tr("inbox"),70,99,85,19,0xffd5e5ff,BLUE);
                button(g,MailProfileEditor.label("title"),70,153,85,20,0xffd5e5ff,BLUE);
                profile.summary(g);
                button(g,"Dime Casino",70,126,85,20,0xff272143,GOLD);
                if (news.open()) { news.draw(g); return; }
                g.fill(161,87,408,191,WHITE);
                text(g,linked || !code.isEmpty()?"Dime Casino":"MineMail",170,101,160,INK);
                text(g,tr(linked?"connected":code.isEmpty()?"welcome":"subject"),170,115,230,BLUE);
                if (!read) {
                    g.fill(169,129,399,130,0xffe7edf8);
                    text(g,tr("read"),170,143,229,INK);
                } else if (!code.isEmpty()) {
                    text(g,code,170,133,112,INK);
                    text(g,tr("expiry"),170,146,230,INK);
                    button(g,tr("use"),170,161,228,21,BLUE,WHITE);
                } else text(g,tr(linked?"done":"invite"),170,141,230,INK);
            }
            text(g,notice,76,198,333,INK);
        } else {
            g.fill(101,62,380,202,0xff23253a);
            text(g,"DIME   /   MineMail",128,73,214,GOLD);
            button(g,"×",373,61,21,19,0xff473e63,WHITE);
            if (address.isEmpty()) {
                text(g,tr("need"),128,100,225,WHITE);
                button(g,tr("goMail"),128,125,224,22,BLUE,WHITE);
            } else {
                text(g,address,128,88,224,WHITE);
                button(g,tr("send"),128,102,108,18,0xff6851c3,WHITE);
                button(g,tr("open"),240,102,112,18,0xff3c4765,WHITE);
                g.fill(128,125,352,144,0xff121622);
                text(g,tr("code"),134,131,120,WHITE);
                text(g,input+"_",274,131,73,GOLD);
                button(g,tr("verify"),128,149,224,20,GOLD,INK);
            }
            text(g,notice,110,181,263,WHITE);
        }
    }
}
