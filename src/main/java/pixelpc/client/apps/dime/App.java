package pixelpc.client.apps.dime;

import java.io.IOException;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import pixelpc.client.DesktopApp;
import pixelpc.client.DesktopAudio;

import static pixelpc.client.apps.dime.Lobby.*;

public final class App implements DesktopApp {
    private static final int BG=0xff10151f, NAV=0xff181f2b, TILE=0xff232d3c, HOVER=0xff344357,
        WHITE=0xfff4f7ff, SUB=0xffb3c4da, GOLD=0xffffcc64, BLUE=0xff8965fb;
    private static final int[] ACCENT={0xffffbb55,0xffff709a,0xffbc98ff,0xff58ecc5,0xff7ac4ff};
    private static final String[] PAGES={"home","favorites","recent","settings"};
    private static Identifier texture(String name) {
        return Identifier.fromNamespaceAndPath("pixelpc","textures/gui/dime/"+name+".png");
    }
    private static final Identifier LOGO=texture("logo"), ICON=texture("icon");
    private static final Identifier[] COVER=new Identifier[5], HERO=new Identifier[5];
    static {
        for (int i=0;i<5;i++) { COVER[i]=texture("game"+i); HERO[i]=texture("hero"+i); }
    }
    private final Context ctx;
    private final Lobby ui=new Lobby();
    private final Path prefs;
    private boolean loaded,saveError;
    private int mx,my;
    private long transition;
    public App(Context ctx) {
        this.ctx=ctx;
        prefs=FabricLoader.getInstance().getConfigDir().resolve("dime").resolve(ctx.account()+".properties");
    }
    public String title() { return "Dime Casino"; }
    public int order() { return 53; }
    public Window window() { return Window.FULL; }
    public int background() { return BG; }
    public void open() {
        if (!loaded) {
            try { ui.load(prefs); } catch (IOException | IllegalArgumentException ex) { saveError=true; }
            loaded=true;
        }
        ui.go(HOME);
        feedback();
    }
    public void focus(boolean active) { if (!active) ui.search=false; }
    private void save() {
        try { ui.save(prefs); saveError=false; } catch (IOException ex) { saveError=true; }
    }
    private void feedback() {
        transition=System.nanoTime();
        if (ui.sound && !DesktopAudio.muted()) ctx.mc().getSoundManager().play(
            SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_CHIME.value(),1.62f,.09f));
    }
    private String tr(String id) { return Component.translatable("gui.pixelpc.dime."+id).getString(); }
    private void art(GuiGraphicsExtractor g,Identifier id,int x,int y,int w,int h) {
        g.blit(RenderPipelines.GUI_TEXTURED,id,x,y,0f,0f,w,h,w,h);
    }
    public void icon(GuiGraphicsExtractor g) { art(g,ICON,0,0,21,21); }
    private void text(GuiGraphicsExtractor g,String s,int x,int y,int width,int color) {
        var font=ctx.mc().font;
        g.text(font,font.plainSubstrByWidth(s,width),x,y,color,false);
    }
    private void box(GuiGraphicsExtractor g,int x,int y,int w,int h,int color) {
        g.fill(x+1,y,x+w-1,y+h,color);
        g.fill(x,y+1,x+1,y+h-1,color);
        g.fill(x+w-1,y+1,x+w,y+h-1,color);
    }
    private boolean hover(int x,int y,int w,int h) {
        return mx>=x && mx<x+w && my>=y && my<y+h;
    }
    private void button(GuiGraphicsExtractor g,int x,int y,int w,int h,String label,int bg,int fg) {
        box(g,x,y,w,h,hover(x,y,w,h)?HOVER:bg);
        var font=ctx.mc().font;
        String fit=font.plainSubstrByWidth(label,w-3);
        g.text(font,fit,x+(w-font.width(fit))/2,y+(h-8)/2,fg,false);
    }
    private int edge() { return ui.compact?30:88; }
    private void sidebar(GuiGraphicsExtractor g) {
        int e=edge();
        g.fill(4,21,e,216,NAV);
        if (!ui.compact) art(g,LOGO,10,28,52,16);
        button(g,e-21,27,17,16,ui.compact?">":"<",TILE,WHITE);
        for (int i=0;i<4;i++) {
            int y=i==3?196:50+18*i;
            boolean on=ui.game<0 && ui.section==i;
            if (on || hover(7,y,e-10,16)) box(g,7,y,e-10,16,on?0xff423875:HOVER);
            text(g,switch(i){case 0->"⌂";case 1->"★";case 2->"◷";default->"⚙";},12,y+4,12,on?GOLD:SUB);
            if (!ui.compact) text(g,tr(PAGES[i]),26,y+4,e-30,on?WHITE:SUB);
        }
        g.fill(10,106,e-6,107,TILE);
        for (int i=0;i<5;i++) {
            int y=110+16*i;
            if (ui.game==i || hover(7,y,e-10,15)) box(g,7,y,e-10,15,ui.game==i?HOVER:TILE);
            art(g,COVER[i],11,y+1,11,13);
            if (!ui.compact) text(g,TITLES[i],26,y+4,57,ui.game==i?WHITE:SUB);
        }
    }
    private void settings(GuiGraphicsExtractor g,int x) {
        text(g,tr("settings"),x,36,240,GOLD);
        for (int i=0;i<2;i++) {
            int y=58+i*34;
            boolean on=i==0?ui.sound:ui.animations;
            box(g,x,y,410-x,28,TILE);
            text(g,tr(i==0?"sound":"animations"),x+9,y+10,205,WHITE);
            button(g,345,y+5,57,18,tr(on?"yes":"no"),on?BLUE:BG,WHITE);
        }
        text(g,tr(saveError?"error":"local"),x,137,410-x,saveError?0xffff8383:SUB);
    }
    public void render(GuiGraphicsExtractor g,int mx,int my) {
        this.mx=mx; this.my=my;
        g.fill(4,21,420,216,BG);
        sidebar(g);
        int x=edge()+8;
        if (ui.section==SETTINGS && ui.game<0) settings(g,x);
        else content(g,x);
    }
    private void content(GuiGraphicsExtractor g,int x) {
        art(g,HERO[ui.hero],x,30,316,52);
        for (int i=0;i<5;i++) art(g,COVER[i],x+64*i,98,60,75);
    }
    public void click(double dx,double dy) {
        int x=(int)dx,y=(int)dy;
        if (x<edge()) {
            if (y>=27 && y<43 && x>=edge()-21) { ui.compact=!ui.compact; save(); }
            else if (y>=50 && y<104) ui.go((y-50)/18);
            else if (y>=110 && y<190) ui.view((y-110)/16);
            else if (y>=196 && y<212) ui.go(SETTINGS);
            else return;
            feedback();
        } else if (ui.section==SETTINGS && ui.game<0) {
            if (x<345 || x>=402) return;
            if (y>=63 && y<81) ui.sound=!ui.sound;
            else if (y>=97 && y<115) ui.animations=!ui.animations;
            else return;
            save(); feedback();
        } else select(x,y);
    }
    private void select(int x,int y) {}
}
