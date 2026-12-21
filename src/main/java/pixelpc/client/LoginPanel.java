package pixelpc.client;

import java.util.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import pixelpc.client.apps.minecord.ProfileTextures;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import pixelpc.MineIdRequest;

final class LoginPanel {
    private static final int WHITE=0xfff5f6ff, MINT=0xff78ffd1, MUTED=0xffb3bfdc;
    private static final int LEFT=118, RIGHT=306, MID=212;
    private final LoginForm form=new LoginForm();
    private final Font font;
    final UUID token;
    private int ticks,selected;
    private int noticePage;
    private boolean quick,remember,started;
    private final boolean terminal;
    private record Saved(String name,String avatar,boolean remembered) {}
    private final List<Saved> saved=new ArrayList<>();
    final ProfileTextures textures=new ProfileTextures();

    void saved(String value) {
        String[] parts=value.split("\\|",-1);
        if (parts.length!=3 || !parts[0].matches("[A-Za-z0-9_]{3,16}")) return;
        saved.add(new Saved(parts[0],parts[1],!parts[2].equals("locked")));
        if (!started && !form.pending && saved.size()==1) select(0);
    }

    private void select(int index) {
        selected=Math.floorMod(index,saved.size());
        Saved user=saved.get(selected);
        quick=true;
        remember=user.remembered;
        form.name=user.name;
        form.mode(false);
    }

    private void other() {
        quick=remember=false;
        form.name="";
        form.mode(false);
    }

    void dispose() { textures.trim(0); form.clearSecrets(); }
    boolean showingNotice() { return noticePage!=0; }
    boolean closeNotice() {
        if (noticePage==0) return false;
        noticePage=0;
        return true;
    }

    boolean escape() {
        if (closeNotice()) return true;
        if (!quick || form.pending) return false;
        other();
        return true;
    }
    void avatar(GuiGraphicsExtractor g,String name,String pixels,int x,int y,int size) {
        g.fill(x-1,y-1,x+size+1,y+size+1,MINT);
        g.fill(x,y,x+size,y+size,0xff394575);
        if (pixels.isEmpty()) center(g,name.substring(0,1).toUpperCase(Locale.ROOT),x+size/2,y+size/2-4,WHITE);
        else textures.draw(g,pixels,x,y,size,size);
    }


    boolean retro;
    LoginPanel(Font font,UUID token) { this(font,token,false); }
    LoginPanel(Font font,UUID token,boolean terminal) { this.font=font; this.token=token; this.terminal=terminal; }
    static String tr(String key) { return Component.translatable("gui.pixelpc.id."+key).getString(); }
    private void center(GuiGraphicsExtractor g,String text,int x,int y,int color) {
        g.text(font,text,x-font.width(text)/2,y,color,false);
    }

    void tick() {
        ticks++;
        if (form.pending && ticks>400) fail("timeout");
    }

    void fail(String status) {
        form.pending=false;
        form.error=status;
        form.clearSecrets();
        form.field=status.equals("taken") || status.equals("name")?0:1;
    }

    void send(String action) {
        if (!ClientPlayNetworking.canSend(MineIdRequest.TYPE)) { fail("timeout"); return; }
        boolean credentials=action.equals("register") || action.equals("login");
        var packet=new MineIdRequest(token,action,credentials?form.name:"",credentials?form.pin:"",credentials && remember?"remember":"");
        form.clearSecrets();
        form.pending=true;
        ticks=0;
        ClientPlayNetworking.send(packet);
    }

    private void submit() {
        if (form.valid()) send(form.register?"register":"login");
    }

    private static boolean noticeLink(double x,double y) {
        return x>=6 && x<100 && y>=199 && y<222;
    }

    void click(double x,double y) {
        if (form.pending) return;
        if (noticePage!=0) {
            if (y>=194 && y<216) {
                if (x>=40 && x<150) closeNotice();
                else if (x>=274 && x<384) noticePage=3-noticePage;
            }
            return;
        }
        if (noticeLink(x,y)) { noticePage=1; return; }
        started=true;
        if (quick) {
            if (saved.size()>1 && y>=88 && y<112 && x>=142 && x<166) select(selected-1);
            else if (saved.size()>1 && y>=88 && y<112 && x>=258 && x<282) select(selected+1);
            else if (y>=166 && y<188 && x>=154 && x<270) submit();
            else if (y>=207 && y<228 && x>=136 && x<288) other();
            return;
        }
        if (!saved.isEmpty() && x>=105 && x<136 && y>=14 && y<40) { select(selected); return; }
        if (x<LEFT || x>=RIGHT) return;
        if (y>=43 && y<63) form.mode(x>=MID);
        else if (y>=173 && y<195) submit();
        else if (!terminal && y>=199 && y<218) send(x<236?"local":"guest");
        else if (!terminal && y>=153 && y<172) remember=!remember;
        else for (int i=0;i<form.fields();i++) {
            int top=66+i*29;
            if (y>=top && y<top+26) form.field=i;
        }
    }

    void type(String value) { if (noticePage!=0) return; started=true; form.type(value); }
    void key(KeyEvent event) {
        if (form.pending) return;
        if (event.key()==290) { noticePage=1; return; }
        if (noticePage!=0) {
            if (event.key()==263) noticePage=1;
            if (event.key()==262) noticePage=2;
            if (event.key()==257 || event.key()==335) {
                if (noticePage==1) noticePage=2;
                else closeNotice();
            }
            return;
        }
        started=true;
        if (quick && saved.size()>1 && (event.key()==263 || event.key()==262)) {
            select(selected+(event.key()==263?-1:1));
            return;
        }
        if (quick && event.key()==258) return;
        switch (event.key()) {
            case 258 -> form.tab((event.modifiers()&1)!=0);
            case 259 -> form.erase();
            case 257,335 -> {
                if (form.field<form.fields()-1) form.tab(false);
                else submit();
            }
        }
    }

    private void noticeSection(GuiGraphicsExtractor g,String key,int y) {
        g.text(font,tr(key),40,y,MINT,false);
        for (var line:font.split(Component.literal(tr(key+"Body")),344)) {
            y+=11;
            g.text(font,line,40,y,WHITE,false);
        }
    }

    private void drawNotice(GuiGraphicsExtractor g,int mx,int my) {
        g.fill(0,0,424,240,0xa0060a1b);
        g.fill(24,12,400,228,0xff12182a);
        g.fill(24,12,400,14,MINT);
        g.text(font,tr("noticeTitle"),40,26,WHITE,false);
        g.text(font,noticePage+" / 2",350,26,MUTED,false);
        g.fill(40,41,384,42,0xff354276);
        noticeSection(g,noticePage==1?"noticeStorage":"noticeVoice",51);
        noticeSection(g,noticePage==1?"noticeDelete":"noticeWeb",121);
        boolean hover=my>=194 && my<216;
        g.fill(40,194,150,216,hover && mx>=40 && mx<150?0xff354276:0xff20283f);
        center(g,tr("noticeClose"),95,201,WHITE);
        g.fill(274,194,384,216,hover && mx>=274 && mx<384?0xff727cf5:0xff555fcb);
        center(g,tr(noticePage==1?"noticeNext":"noticeBack"),329,201,WHITE);
    }

    void render(GuiGraphicsExtractor g,int mx,int my) {
        if (noticePage!=0) { drawNotice(g,mx,my); return; }
        drawLogin(g,mx,my);
        if (!form.pending) {
            g.fill(6,199,100,222,noticeLink(mx,my)?0xff354276:0xff12182a);
            center(g,tr("noticeLink")+"  F1",53,206,MINT);
        }
    }

    private void drawLogin(GuiGraphicsExtractor g,int mx,int my) {
        if (quick) { lockScreen(g,mx,my); return; }
        g.fill(0,0,424,240,0x70060a1b);
        g.fill(108,17,322,230,0x55040a1c);
        if (retro) {
            Retro.bar(g,103,11,321,228,0xff3865bc,0xff1a4085);
            Retro.bar(g,105,13,319,42,0xff569afa,0xff1251b7);
        } else g.fill(105,13,319,226,0xff12182a);
        g.fill(105,13,319,15,retro?0xff9adfff:0xff818bff);
        if (!saved.isEmpty()) g.text(font,"<",116,25,MINT,false);
        g.fill(184,24,196,36,MINT);
        g.fill(187,27,193,33,0xff12182a);
        g.text(font,"MineID",202,26,WHITE,false);
        boolean inside=mx>=LEFT && mx<RIGHT && !form.pending;
        for (int i=0;i<2;i++) {
            int x=LEFT+i*94;
            boolean active=(i==1)==form.register;
            boolean hover=inside && mx>=x && mx<x+94 && my>=43 && my<63;
            g.fill(x,43,x+94,63,active?0xff354276:hover?0xff2c3653:0xff20283f);
            if (active) g.fill(x,61,x+94,63,MINT);
            center(g,tr(i==0?"login":"register"),x+47,49,active?WHITE:MUTED);
        }
        for (int i=0;i<form.fields();i++) {
            int y=66+i*29;
            boolean focus=i==form.field && !form.pending;
            g.fill(LEFT,y,RIGHT,y+26,focus?0xff8493ff:0xff323d5a);
            g.fill(LEFT+1,y+1,RIGHT-1,y+25,0xff1c243b);
            String title=tr(i==0?"username":i==1?"code":"repeat");
            g.text(font,title,LEFT+6,y+4,focus?MINT:MUTED,false);
            String value=i==0?form.name:"*".repeat((i==1?form.pin:form.confirm).length());
            g.text(font,value+(focus && ticks%20<12?"_":""),LEFT+6,y+15,WHITE,false);
        }
        if (!form.register) center(g,tr("scope"),MID,132,MUTED);
        if (!terminal) {
            g.fill(119,156,130,167,remember?MINT:0xff4a5678);
            if (remember) g.text(font,"x",122,157,0xff14192b,false);
            float size=Math.min(1f,169f/font.width(tr("remember")));
            g.pose().pushMatrix();
            g.pose().translate(136,158).scale(size,size);
            g.text(font,tr("remember"),0,0,WHITE,false);
            g.pose().popMatrix();
        }
        g.fill(LEFT,173,RIGHT,195,form.pending?0xff394467:inside && my>=173 && my<195?0xff727cf5:retro?0xff33843c:0xff555fcb);
        center(g,form.pending?tr("waiting"):tr(form.register?"create":"enter"),MID,180,WHITE);
        if (terminal) center(g,"MineBank  /  ATM",MID,205,MINT);
        else {
            if (inside && my>=199 && my<218) g.fill(mx<236?LEFT:236,199,mx<236?236:RIGHT,218,0xff283351);
            center(g,tr("local"),177,205,MINT);
            g.fill(235,203,236,215,0xff4a5678);
            center(g,tr("guest"),271,205,MINT);
        }
        if (!form.error.isEmpty()) {
            g.fill(105,16,319,42,0xff452335);
            center(g,tr(form.error),MID,25,0xffffbdc2);
        }
    }

    private void lockScreen(GuiGraphicsExtractor g,int mx,int my) {
        var now=LocalDateTime.now();
        var user=saved.get(selected);
        g.fill(0,0,424,240,0x65060a1c);
        g.pose().pushMatrix();
        g.pose().translate(MID,14).scale(3.5f,3.5f);
        String time=now.format(DateTimeFormatter.ofPattern("HH:mm"));
        g.text(font,time,-font.width(time)/2,0,WHITE);
        g.pose().popMatrix();
        String lang=net.minecraft.client.Minecraft.getInstance().getLanguageManager().getSelected();
        Locale locale=Locale.forLanguageTag(lang.replace('_','-'));
        String date=now.format(DateTimeFormatter.ofPattern("EEEE, d MMMM",locale));
        g.text(font,date,MID-font.width(date)/2,50,WHITE);
        if (retro) Retro.bar(g,133,69,291,229,0xff3865bc,0xff133574);
        else g.fill(133,69,291,229,0xe6111729);
        avatar(g,user.name,user.avatar,192,77,40);
        if (saved.size()>1) {
            center(g,"<",154,96,MINT);
            center(g,">",270,96,MINT);
            center(g,(selected+1)+" / "+saved.size(),MID,192,MUTED);
        }
        center(g,user.name,MID,124,WHITE);
        g.fill(154,139,270,160,0xff8795e1);
        g.fill(155,140,269,159,0xff202a43);
        String pin=form.pin.isEmpty()?tr("code"):"*".repeat(form.pin.length());
        center(g,pin,MID,146,form.pin.isEmpty()?MUTED:WHITE);
        g.fill(154,166,270,188,mx>=154 && mx<270 && my>=166 && my<188?0xff727cf5:retro?0xff33843c:0xff555fcb);
        center(g,tr(form.pending?"waiting":"enter"),MID,173,WHITE);
        if (!form.error.isEmpty()) {
            g.fill(112,189,312,205,0xff452335);
            center(g,tr(form.error),MID,193,0xffffbdc2);
        }
        center(g,tr("other"),MID,212,MINT);
    }
}
