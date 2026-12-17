package pixelpc.client.apps.mineium;

import java.util.concurrent.CompletableFuture;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import pixelpc.Control;
import pixelpc.MineProfile;
import pixelpc.client.DesktopApp;
import pixelpc.client.apps.minecord.ProfileCard;
import pixelpc.client.apps.minecord.ProfileTextures;

final class MailProfileEditor {
    private static final int INK=0xff1b3051, BLUE=0xff305dc7, WHITE=0xffffffff, PALE=0xffe5edfc;
    private static final int[] COLORS={0xffadacff,0xff71d6ff,0xff54e7bc,0xffffce70,0xffff8c9d,0xffe198ff};
    private final DesktopApp.Context ctx;
    private final ProfileTextures textures=new ProfileTextures();
    private MineProfile saved;
    private CompletableFuture<String> picker;
    private boolean editing,selected;
    private int color,timeout;
    private String name="",avatar="",error="",pending="";

    MailProfileEditor(DesktopApp.Context ctx) { this.ctx=ctx; }
    static String label(String key) { return Component.translatable("gui.pixelpc.profile."+key).getString(); }
    boolean open() { return editing; }
    void close() { editing=false; picker=null; error=""; }
    void dispose() { close(); textures.trim(0); }
    private void send(String op,String value) {
        if (!ClientPlayNetworking.canSend(Control.TYPE)) { error=label("error"); return; }
        error="";
        pending=op;
        timeout=120;
        ClientPlayNetworking.send(new Control("mailProfile",op,value));
    }
    void load() {
        if (pending.isEmpty()) send("load","");
    }
    void receive(Control cmd) {
        if (!cmd.target().equals(ctx.account().toString()) || pending.isEmpty()) return;
        String op=pending;
        if (!cmd.value().equals("error") && !cmd.value().startsWith(op+"\n")) return;
        pending="";
        timeout=0;
        if (cmd.value().equals("error")) { error=label("error"); return; }
        try {
            saved=MineProfile.decode(cmd.value().substring(op.length()+1));
            if (op.equals("save")) close();
            else if (editing) copySaved();
        } catch (IllegalArgumentException ex) { error=label("error"); }
    }
    private void copySaved() {
        selected=false;
        name=saved.name();
        avatar=saved.avatar();
        color=saved.color();
    }
    void edit() {
        editing=true;
        error="";
        if (saved==null) load();
        else copySaved();
    }
    void tick() {
        if (timeout>0 && --timeout==0) { pending=""; error=label("error"); }
        if (picker!=null && picker.isDone()) {
            try {
                String result=picker.join();
                if (result!=null) avatar=result;
            } catch (RuntimeException ex) { error=label("imageError"); }
            picker=null;
        }
        textures.trim(3);
    }
    private boolean ready() { return saved!=null && pending.isEmpty() && picker==null; }
    void type(String text) {
        if (!ready()) return;
        String next=(selected?"":name)+text;
        if (next.length()<=MineProfile.NAME && next.codePoints().noneMatch(c->Character.isISOControl(c) || c=='§')) {
            name=next;
            selected=false;
        }
    }
    private void save() {
        if (!ready() || name.isBlank()) return;
        var value=new MineProfile(name,"",color,MineProfile.ONLINE,"",avatar,"");
        send("save",value.encode());
    }
    void key(KeyEvent e) {
        if (e.key()==256) { close(); return; }
        if (!ready()) return;
        if (e.isPaste()) type(ctx.mc().keyboardHandler.getClipboard().strip());
        else if (e.key()==65 && (e.modifiers()&2)!=0) selected=true;
        else if (e.key()==259 && !name.isEmpty()) {
            name=selected?"":name.substring(0,name.offsetByCodePoints(name.length(),-1));
            selected=false;
        }
        else if (e.key()==257 || e.key()==335) save();
    }
    void click(double x,double y) {
        if (y>=176 && y<196 && x>=217 && x<300) { close(); return; }
        if (!ready()) return;
        if (y>=103 && y<122 && x>=210 && x<390) selected=true;
        if (y>=176 && y<196 && x>=305 && x<390) save();
        if (y>=141 && y<159 && x>=210 && x<390 && (x-210)%30<24) color=(int)(x-210)/30;
        if (y>=143 && y<161 && x>=90 && x<155) {
            error="";
            picker=ProfileCard.chooseImage(true);
        }
        if (y>=143 && y<161 && x>=158 && x<176) avatar="";
    }
    private void face(GuiGraphicsExtractor g,String pixels,String title,int tint,int x,int y,int size) {
        g.fill(x,y,x+size,y+size,COLORS[tint]);
        if (!pixels.isEmpty()) textures.draw(g,pixels,x+2,y+2,size-4,size-4);
        else if (!title.isBlank()) g.text(ctx.mc().font,title.substring(0,title.offsetByCodePoints(0,1)),
            x+size/2-3,y+size/2-4,INK,false);
    }
    boolean loaded() { return saved!=null; }
    String displayName() { return saved==null?"MineMail":saved.name(); }
    void circle(GuiGraphicsExtractor g,int x,int y,int background) {
        face(g,saved==null?"":saved.avatar(),saved==null?"M":saved.name(),saved==null?1:saved.color(),x,y,20);
        // Mask the square texture and draw the two-tone ring at native GUI resolution.
        for (int row=0;row<20;row++) {
            double dy=row-9.5;
            int outer=10-(int)Math.round(Math.sqrt(100-dy*dy));
            int inner=10-(int)Math.round(Math.sqrt(Math.max(0,64-dy*dy)));
            int color=row<10?0xff548bff:0xff9265ed;
            int a=y+row;
            if (outer>0) {
                g.fill(x,a,x+outer,a+1,background);
                g.fill(x+20-outer,a,x+20,a+1,background);
            }
            g.fill(x+outer,a,x+inner,a+1,color);
            g.fill(x+20-inner,a,x+20-outer,a+1,color);
        }
    }
    void badge(GuiGraphicsExtractor g) {
        if (saved!=null) face(g,saved.avatar(),saved.name(),saved.color(),383,58,24);
    }
    void summary(GuiGraphicsExtractor g) {
        if (saved==null) return;
        var f=ctx.mc().font;
        g.fill(70,177,73,190,COLORS[saved.color()]);
        g.text(f,f.plainSubstrByWidth(saved.name(),78),77,180,INK,false);
    }
    private void button(GuiGraphicsExtractor g,String text,int x,int y,int w,int h,boolean active) {
        var f=ctx.mc().font;
        g.fill(x,y,x+w,y+h,active?BLUE:PALE);
        String s=f.plainSubstrByWidth(text,w-4);
        g.text(f,s,x+(w-f.width(s))/2,y+(h-8)/2,active?WHITE:INK,false);
    }
    void draw(GuiGraphicsExtractor g) {
        var f=ctx.mc().font;
        g.fill(75,86,405,205,WHITE);
        if (saved!=null) {
            face(g,avatar,name,color,109,91,48);
            button(g,label("avatar"),90,143,65,18,false);
            button(g,"×",158,143,18,18,false);
            g.text(f,label("name"),210,92,INK,false);
            g.fill(210,103,390,122,selected?BLUE:PALE);
            g.text(f,f.plainSubstrByWidth(selected?name:name+"_",170,true),215,109,selected?WHITE:INK,false);
            g.text(f,label("style"),210,128,INK,false);
            for (int i=0;i<COLORS.length;i++) {
                int x=210+30*i;
                if (color==i) g.fill(x-2,139,x+26,161,INK);
                g.fill(x,141,x+24,159,COLORS[i]);
            }
        }
        String info=!pending.isEmpty() || picker!=null?"...":error;
        g.text(f,f.plainSubstrByWidth(info,126),84,182,0xffae3749,false);
        button(g,Component.translatable("gui.pixelpc.bank.cancel").getString(),217,176,83,20,false);
        button(g,label("save"),305,176,85,20,ready() && !name.isBlank());
    }
}
