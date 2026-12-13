package pixelpc.client;

import java.util.UUID;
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
    private int ticks;


    LoginPanel(Font font,UUID token) { this.font=font; this.token=token; }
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
        var packet=new MineIdRequest(token,action,credentials?form.name:"",credentials?form.pin:"");
        form.clearSecrets();
        form.pending=true;
        ticks=0;
        ClientPlayNetworking.send(packet);
    }

    private void submit() {
        if (form.valid()) send(form.register?"register":"login");
    }

    void click(double x,double y) {
        if (form.pending || x<LEFT || x>=RIGHT) return;
        if (y>=43 && y<63) form.mode(x>=MID);
        else if (y>=173 && y<195) submit();
        else if (y>=199 && y<218) send("local");
        else for (int i=0;i<form.fields();i++) {
            int top=68+i*30;
            if (y>=top && y<top+26) form.field=i;
        }
    }

    void type(String value) { form.type(value); }
    void key(KeyEvent event) {
        if (form.pending) return;
        switch (event.key()) {
            case 258 -> form.tab((event.modifiers()&1)!=0);
            case 259 -> form.erase();
            case 257,335 -> {
                if (form.field<form.fields()-1) form.tab(false);
                else submit();
            }
        }
    }

    void render(GuiGraphicsExtractor g,int mx,int my) {
        g.fill(0,0,424,240,0x70060a1b);
        g.fill(108,17,322,230,0x55040a1c);
        g.fill(105,13,319,226,0xff12182a);
        g.fill(105,13,319,15,0xff818bff);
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
            int y=68+i*30;
            boolean focus=i==form.field && !form.pending;
            g.fill(LEFT,y,RIGHT,y+26,focus?0xff8493ff:0xff323d5a);
            g.fill(LEFT+1,y+1,RIGHT-1,y+25,0xff1c243b);
            String title=tr(i==0?"username":i==1?"code":"repeat");
            g.text(font,title,LEFT+6,y+4,focus?MINT:MUTED,false);
            String value=i==0?form.name:"*".repeat((i==1?form.pin:form.confirm).length());
            g.text(font,value+(focus && ticks%20<12?"_":""),LEFT+6,y+15,WHITE,false);
        }
        if (!form.register) center(g,tr("scope"),MID,135,MUTED);
        center(g,form.error.isEmpty()?tr("hint"):tr(form.error),MID,158,form.error.isEmpty()?MUTED:0xffff909a);
        g.fill(LEFT,173,RIGHT,195,form.pending?0xff394467:inside && my>=173 && my<195?0xff727cf5:0xff555fcb);
        center(g,form.pending?tr("waiting"):tr(form.register?"create":"enter"),MID,180,WHITE);
        if (inside && my>=199 && my<218) g.fill(LEFT,199,RIGHT,218,0xff283351);
        center(g,tr("local"),MID,205,MINT);
    }
}
