package pixelpc.client.apps.minestudio;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import pixelpc.client.DesktopApp;
import pixelpc.client.VoiceAudio;
import pixelpc.client.apps.steamine.SteamineGame;

public final class App implements DesktopApp,SteamineGame {
    private static final int BG=0xff111420, PANEL=0xff24293e, FG=0xffeff3ff, DIM=0xffacb5d0, MINT=0xff68ead0;
    private static final int[] COLOR={0xffff9268,0xffffc366,0xfffc8298,0xffe5a4fa,0xff8daeff,0xff65dfb0,0xffba94ff,0xff6dd7f7};
    private static final String[] PITCH={"C","C#","D","D#","E","F","F#","G","G#","A","A#","B"};
    final Context ctx;
    private final Synth synth=new Synth();
    private final VoiceAudio audio=new VoiceAudio();
    private final Deque<byte[]> history=new ArrayDeque<>();
    private Project p=new Project();
    private int bar, lane, octave=1, drag=-1, pitch, saveIn;
    private boolean gainDrag, loaded, error;
    private StudioLibrary library;
    private final ProjectBrowser browser=new ProjectBrowser(this);
    public App(Context ctx) { this.ctx=ctx; }
    public String title() { return "MineStudio"; }
    public String windowTitle() { return library==null?"MineStudio":"MineStudio · "+library.active().name(); }
    public int order() { return 51; }
    public Window window() { return Window.FULL; }
    public String steamineId() { return "minestudio"; }
    public String record() { return ""; }
    public int background() { return BG; }
    String tr(String id) { return Component.translatable("gui.pixelpc.studio."+id).getString(); }
    public void open() {
        if (loaded) return;
        loaded=true;
        var file=FabricLoader.getInstance().getConfigDir().resolve("minestudio").resolve(ctx.account()+"-"+ctx.device()+".mstudio");
        try {
            library=StudioLibrary.load(file,tr("draft"),tr("demo"));
            activate();
        } catch (IOException ex) { error=true; loaded=false; }
    }
    void activate() {
        stop();
        focus(false);
        history.clear();
        bar=lane=saveIn=0;
        octave=1;
        p=library.active().project();
        error=false;
    }
    private void projects() {
        stop();
        focus(false);
        if (library==null) { open(); return; }
        if (saveIn>0 || error) save();
        if (!error) browser.show(library);
    }
    private void edit() {
        if (history.size()==32) history.removeFirst();
        history.addLast(p.pack());
        saveIn=30;
    }
    private void undo() {
        if (history.isEmpty()) return;
        try {
            p=Project.unpack(history.removeLast());
            bar=Math.min(bar,p.bars-1);
            saveIn=30;
            stop();
        } catch (IOException ex) { error=true; }
    }
    private void save() {
        if (library==null) return;
        try { library.save(p); error=false; }
        catch (IOException ex) { error=true; }
        saveIn=0;
    }
    void stop() { synth.stop(); audio.close(); }
    int playhead() { return synth.step; }
    void listen() {
        if (synth.playing) stop();
        else { audio.resetFailure(); synth.start(0); }
    }
    private void play() {
        if (synth.playing) stop();
        else { audio.resetFailure(); synth.start(bar); }
    }
    public void focus(boolean visible) { if (!visible) { drag=-1; gainDrag=false; } }
    public void close() { browser.hide(); focus(false); stop(); if (saveIn>0 || error) save(); }
    public void dispose() { browser.dispose(); close(); }
    public void tick(boolean visible) {
        browser.tick();
        if (synth.active()) audio.play(ctx.account(),synth.frame(browser.visible?browser.selected():p));
        if (saveIn>0 && --saveIn==0) save();
    }
    private void preview(int key) { if (!synth.playing) synth.note(p,lane,key,5200); }
    private void cycle(int delta) {
        edit();
        int first=lane<4?0:4;
        p.sound[lane]=first+Math.floorMod(p.sound[lane]-first+delta,lane<4?4:8);
        preview(octave*12);
    }
    private void tempo(int delta) { edit(); p.bpm=Math.clamp(p.bpm+delta,60,200); }
    private void grid(int x,int y,boolean erase) {
        if (y<64 || y>=196 || x<113 || x>=418) return;
        int row=(y-64)/(lane<4?33:11);
        if (lane<4) lane=row;
        int key=lane<4?0:octave*12+11-row;
        if (x<146) { preview(key); return; }
        int step=bar*16+(x-146)/17;
        int start=p.start(lane,step,key);
        if (erase && start<0) return;
        edit();
        if (start>=0 && (erase || lane<4)) p.notes[lane][start][key]=0;
        else {
            if (lane>=4) { drag=start<0?step:start; pitch=key; }
            if (start<0) { p.put(lane,step,key,1); preview(key); }
        }
    }
    public boolean press(double x,double y,int button) {
        if (browser.visible || library==null) return button!=0;
        if (button!=1) return false;
        grid((int)x,(int)y,true);
        return true;
    }
    public void click(double dx,double dy) {
        int x=(int)dx,y=(int)dy;
        if (library==null) { open(); return; }
        if (browser.visible) { browser.click(x,y); return; }
        if (y>=22 && y<44) {
            if (x<37) play();
            else if (x<66) stop();
            else if (x<87) tempo(-1);
            else if (x>=138 && x<158) tempo(1);
            else if (x>=162 && x<230) undo();
            else if (x>=232 && x<362) projects();
            else if (x>=364) save();
        } else if (y>=45 && y<63) {
            if (x<110 && x>=6) {
                bar=(x-6)/26;
                if (bar>=p.bars) { edit(); p.bars=bar+1; }
            } else if (x>=112 && x<172) {
                if (bar<3) { edit(); p.copy(bar,bar+1); bar++; }
            } else if (x>=174 && x<234) { edit(); p.clear(lane,bar); }
            else if (x>=236 && x<294) { edit(); p.bars=bar+1; }
            else if (x>=296 && lane>=4) octave=Math.clamp(octave+(x<357?-1:1),0,2);
        } else if (y>=64 && y<196 && x>=6 && x<111) {
            lane=(y-64)/17;
            if (x>=91) { edit(); p.solo=p.solo==lane?-1:lane; }
            else if (x>=73) { edit(); p.mute[lane]=!p.mute[lane]; }
        } else if (y>=198 && y<216) {
            if (x<111) cycle(x<56?-1:1);
            else if (x>=115 && x<=215) { edit(); gainDrag=true; move(x,y); }
        } else grid(x,y,false);
    }
    public void move(double x,double y) {
        if (browser.visible || library==null) return;
        if (gainDrag) { p.volume[lane]=Math.clamp((int)x-115,0,100); saveIn=30; }
        if (drag>=0) {
            int end=bar*16+Math.clamp((int)(x-146)/17,0,15);
            p.put(lane,drag,pitch,Math.max(1,end-drag+1));
            saveIn=30;
        }
    }
    public void release(double x,double y,int button) {
        if (button==0) { drag=-1; gainDrag=false; }
    }
    public boolean scroll(double x,double y,double delta) {
        if (library==null) return true;
        if (browser.visible) { browser.scroll(delta); return true; }
        int n=delta>0?1:-1;
        if (y<44) tempo(n);
        else if (x<112) cycle(n);
        else octave=Math.clamp(octave+n,0,2);
        return true;
    }
    public boolean type(String text) {
        if (!browser.visible) return false;
        browser.type(text);
        return true;
    }
    public boolean key(KeyEvent e) {
        if (library==null) return false;
        if (browser.visible) { browser.key(e); return true; }
        if ((e.modifiers()&2)!=0 && e.key()==79) { projects(); return true; }
        if ((e.modifiers()&2)!=0 && e.key()==83) { save(); return true; }
        if ((e.modifiers()&2)!=0 && e.key()==90) { undo(); return true; }
        if (e.key()==32) { play(); return true; }
        int i="AWSEDFTGYHUJ".indexOf(e.key());
        if (i<0) return false;
        synth.note(p,lane,octave*12+i,5000);
        return true;
    }
    void text(GuiGraphicsExtractor g,String s,int x,int y,int width,int color) {
        var f=ctx.mc().font;
        g.text(f,f.plainSubstrByWidth(s,width),x,y,color,false);
    }
    void button(GuiGraphicsExtractor g,int x,int right,int y,String s,boolean on) {
        int h=y==23?19:16;
        g.fill(x,y,right,y+h,on?MINT:PANEL);
        var f=ctx.mc().font;
        String label=f.plainSubstrByWidth(s,right-x-3);
        g.text(f,label,x+(right-x-f.width(label))/2,y+(h-8)/2,on?BG:FG,false);
    }
    public void render(GuiGraphicsExtractor g,int mx,int my) {
        g.fill(4,21,420,216,BG);
        if (library==null) { text(g,tr("loadError"),18,100,384,FG); return; }
        if (browser.visible) { browser.render(g,mx,my); return; }
        button(g,6,35,23,synth.playing?"II":">",true);
        button(g,37,65,23,"■",false);
        button(g,68,86,23,"-",false);
        text(g,p.bpm+" BPM",90,29,48,FG);
        button(g,138,157,23,"+",false);
        button(g,162,230,23,tr("undo"),false);
        button(g,232,362,23,tr("projects")+"  ·  "+library.size(),true);
        button(g,364,418,23,error?"!":saveIn>0?tr("save")+"*":tr("save"),false);
        for (int i=0;i<4;i++) button(g,6+i*26,30+i*26,46,(i>=p.bars?"+":"")+(i+1),i==bar);
        button(g,112,172,46,tr("copy"),false);
        button(g,174,234,46,tr("clear"),false);
        button(g,236,294,46,tr("end")+" "+(bar+1),bar==p.bars-1);
        if (lane<4) text(g,tr("beats"),306,50,110,COLOR[lane]);
        else {
            button(g,296,356,46,"-  C"+(octave+3),false);
            button(g,358,418,46,"B"+(octave+3)+"  +",false);
        }
        for (int i=0;i<8;i++) {
            int y=64+17*i;
            g.fill(6,y,110,y+14,i==lane?0xff414964:PANEL);
            g.fill(6,y,9,y+14,COLOR[i]);
            text(g,Project.SOUNDS[p.sound[i]],12,y+3,60,p.audible(i)?FG:DIM);
            text(g,"M",77,y+3,10,p.mute[i]?0xffff725d:DIM);
            text(g,"S",96,y+3,10,p.solo==i?MINT:DIM);
        }
        int rows=lane<4?4:12,h=132/rows;
        for (int r=0;r<rows;r++) {
            int y=64+h*r,l=lane<4?r:lane,k=lane<4?0:octave*12+11-r;
            boolean black=PITCH[k%12].endsWith("#");
            g.fill(113,y,145,y+h-1,lane<4?PANEL:black?0xff39415a:0xffcdd6eb);
            text(g,lane<4?Project.SOUNDS[p.sound[l]]:PITCH[k%12]+(3+octave),115,y+(h-8)/2,29,lane<4?COLOR[l]:black?FG:BG);
            for (int i=0;i<16;i++) {
                int x=146+i*17,step=bar*16+i;
                boolean hover=mx>=x && mx<x+17 && my>=y && my<y+h;
                int start=p.start(l,step,k);
                int col=hover?0xff545c76:i/4%2==0?0xff2e354d:0xff20263b;
                if (start>=0) col=p.audible(l)?COLOR[l]:0xff64708a;
                g.fill(x,y,x+(start>=0 && start+p.notes[l][start][k]>step+1?17:16),y+h-1,col);
                if (i%4==0) g.fill(x,y,x+1,y+h-1,0x668996bf);
                if (step==synth.step) g.fill(x,y,x+2,y+h,FG);
            }
        }
        button(g,6,110,199,"< "+Project.SOUNDS[p.sound[lane]]+" >",false);
        g.fill(115,203,215,211,PANEL);
        g.fill(115,203,115+p.volume[lane],211,COLOR[lane]);
        text(g,p.volume[lane]+"%",220,203,32,FG);
        text(g,error?tr("writeError"):audio.failed()?tr("audio"):tr(lane<4?"beatHint":"noteHint"),254,203,163,error?COLOR[2]:DIM);
    }
    public void icon(GuiGraphicsExtractor g) {
        g.fill(0,0,22,21,0xff241b42);
        for (int i=0;i<5;i++) {
            int h=new int[]{3,6,9,4,6}[i];
            g.fill(2+i*4,10-h,4+i*4,10+h,COLOR[7-i]);
        }
    }
}
