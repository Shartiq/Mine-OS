package pixelpc.client.apps.minestudio;

import java.io.*;
import java.nio.file.Path;
import java.util.concurrent.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;

final class ProjectBrowser {
    private static final int WHITE=0xffeff3ff, DIM=0xffacb5d0, MINT=0xff68ead0, RED=0xffff8798;
    private static final int ROWS=6;
    private final App app;
    private StudioLibrary lib;
    private int index,first;
    private String mode="",input="",message="";
    private boolean replace,warning;
    private Project candidate;
    private CompletableFuture<Path> export;
    private CompletableFuture<byte[]> rendering;
    private CompletableFuture<Boolean> publishing;
    private String releaseName;
    private boolean uploading() { return rendering!=null || publishing!=null; }
    void dispose() { rendering=null; publishing=null; }
    boolean visible;

    ProjectBrowser(App app) { this.app=app; }
    void show(StudioLibrary library) {
        lib=library;
        visible=true;
        select(lib.current());
        cancel();
    }
    Project selected() { return lib.get(index).project(); }
    void hide() { if (visible) app.stop(); visible=false; cancel(); }
    private void cancel() { mode=input=message=""; candidate=null; replace=warning=false; }
    private void fail(String key) { message=app.tr(key); warning=true; }
    private void select(int i) {
        if (i!=index) app.stop();
        index=Math.clamp(i,0,lib.size()-1);
        first=Math.clamp(first,Math.max(0,index-ROWS+1),Math.min(index,Math.max(0,lib.size()-ROWS)));
    }
    void scroll(double delta) {
        if (mode.isEmpty()) select(index+(delta>0?-1:1));
    }
    private void begin(String action,Project source,String name) {
        app.stop();
        if (source!=null && lib.size()>=StudioLibrary.LIMIT) { fail("full"); return; }
        cancel();
        mode=action;
        candidate=source;
        input=source==null?name:lib.suggest(name);
        replace=true;
    }
    void type(String s) {
        if (mode.isEmpty() || mode.equals("delete")) return;
        String next=(replace?"":input)+s;
        if (next.length()<=StudioLibrary.NAME && next.codePoints().noneMatch(c->Character.isISOControl(c) || c=='§')) {
            input=next;
            replace=false;
            message="";
        }
    }
    void key(KeyEvent e) {
        int key=e.key();
        if (key==256) { if (mode.isEmpty()) hide(); else cancel(); return; }
        if (key==257 || key==335) { confirm(); return; }
        if (mode.isEmpty()) {
            if (key==32) app.listen();
            if (key==265 || key==264) select(index+(key==265?-1:1));
            if (e.isPaste()) paste();
            if (e.isCopy()) share();
        } else if (!mode.equals("delete")) {
            if (e.isPaste()) type(app.ctx.mc().keyboardHandler.getClipboard());
            else if ((e.modifiers()&2)!=0 && key==65) replace=true;
            else if (key==259 && !input.isEmpty()) {
                input=replace?"":input.substring(0,input.offsetByCodePoints(input.length(),-1));
                replace=false;
            }
        }
    }
    private void confirm() {
        try {
            if (mode.isEmpty()) {
                if (index!=lib.current()) { lib.select(index); app.activate(); }
                hide();
                return;
            }
            if (mode.equals("delete")) {
                boolean active=index==lib.current();
                lib.remove(index);
                if (active) app.activate();
                select(lib.current());
                cancel();
                return;
            }
            String name=input.strip();
            if (!StudioLibrary.valid(name)) { fail("badName"); return; }
            if (mode.equals("publish")) {
                if (name.contains("|")) { fail("badName"); return; }
                byte[] snapshot=selected().pack();
                releaseName=name;
                rendering=CompletableFuture.supplyAsync(()->{
                    try { return WaveExport.release(snapshot); }
                    catch (IOException ex) { throw new CompletionException(ex); }
                });
                cancel();
                return;
            }
            if (lib.taken(name,candidate==null?index:-1)) { fail("taken"); return; }
            if (candidate==null) { lib.rename(index,name); cancel(); }
            else { lib.add(name,candidate); app.activate(); hide(); }
        } catch (IOException ex) { fail("writeError"); }
    }
    private void paste() {
        try {
            var code=app.ctx.mc().keyboardHandler.getClipboard().strip();
            begin("import",StudioLibrary.parse(code),app.tr("imported"));
        } catch (IOException | RuntimeException ex) { fail("badCode"); }
    }
    private void share() {
        try {
            app.ctx.mc().keyboardHandler.setClipboard(StudioLibrary.share(lib.get(index).project()));
            message=app.tr("copied");
            warning=false;
        } catch (IOException | RuntimeException ex) { fail("writeError"); }
    }
    private void renderAudio() {
        if (export!=null) return;
        var song=lib.get(index);
        var data=song.project().pack();
        Path folder=lib.exports();
        export=CompletableFuture.supplyAsync(()->{
            try { return WaveExport.write(folder,song.name(),data); }
            catch (IOException ex) { throw new CompletionException(ex); }
        });
    }
    void tick() {
        if (rendering!=null && rendering.isDone()) {
            try {
                publishing=pixelpc.client.apps.minetify.Minetify.INSTANCE.publishStudio(releaseName,rendering.join());
            } catch (CompletionException ex) { fail("publishError"); }
            rendering=null;
        }
        if (publishing!=null && publishing.isDone()) {
            if (publishing.join()) { message=app.tr("published")+" · "+releaseName; warning=false; }
            else fail("publishError");
            publishing=null;
        }
        if (export==null || !export.isDone()) return;
        try {
            message="config/minestudio/exports/"+export.join().getFileName();
            warning=false;
        } catch (CompletionException ex) { fail("writeError"); }
        export=null;
    }
    void click(int x,int y) {
        if (!mode.isEmpty()) {
            if (y>=133 && y<149) {
                if (x>=102 && x<203) cancel();
                else if (x>=211 && x<318) confirm();
            } else if (y>=104 && y<125) replace=true;
            return;
        }
        message=""; warning=false;
        var song=lib.get(index);
        if (y>=25 && y<41 && x>=333 && x<413) { hide(); return; }
        if (x>=10 && x<204) {
            if (y>=47 && y<173 && first+(y-47)/21<lib.size()) select(first+(y-47)/21);
            if (y>=177 && y<193) {
                if (x<71) begin("new",new Project(),app.tr("new"));
                else if (x>=74 && x<134) { var p=new Project(); p.demo(); begin("demo",p,app.tr("demo")); }
                else if (x>=137) paste();
            }
        } else if (x>=213 && x<413) {
            if (y>=177 && y<193 && !uploading()) { begin("publish",null,song.name()); return; }
            if (y>=62 && y<97) { app.listen(); return; }
            boolean left=x<311;
            if (x>=311 && x<315) return;
            if (y>=116 && y<132) {
                if (left) confirm();
                else begin("rename",null,song.name());
            } else if (y>=136 && y<152) {
                if (left) begin("duplicate",song.project(),song.name());
                else if (lib.size()>1) begin("delete",null,song.name());
                else fail("last");
            } else if (y>=156 && y<172) {
                if (left) share();
                else renderAudio();
            }
        }
    }
    private void btn(GuiGraphicsExtractor g,int x,int end,int y,String key,boolean active) {
        app.button(g,x,end,y,app.tr(key),active);
    }
    void render(GuiGraphicsExtractor g,int mx,int my) {
        app.text(g,app.tr("projects")+"   "+lib.size()+" / "+StudioLibrary.LIMIT,12,30,300,MINT);
        btn(g,333,413,25,"back",false);
        for (int r=0;r<ROWS && first+r<lib.size();r++) {
            int i=first+r,y=47+21*r;
            var song=lib.get(i);
            boolean hover=mx>=10 && mx<204 && my>=y && my<y+20;
            g.fill(10,y,200,y+19,i==index?0xff354462:hover?0xff2e374f:0xff20263b);
            if (i==lib.current()) g.fill(10,y,13,y+19,MINT);
            app.text(g,song.name(),17,y+6,133,i==index?MINT:WHITE);
            app.text(g,song.project().bpm+" BPM",151,y+6,48,DIM);
        }
        if (lib.size()>ROWS) {
            int top=47+126*first/lib.size();
            g.fill(201,top,204,top+126*ROWS/lib.size(),MINT);
        }
        btn(g,10,71,177,"new",true);
        btn(g,74,134,177,"demo",false);
        btn(g,137,204,177,"import",false);
        var song=lib.get(index);
        var p=song.project();
        app.text(g,song.name(),214,49,198,WHITE);
        g.fill(213,62,413,97,0xff1c2033);
        int steps=p.bars*16;
        for (int lane=0;lane<8;lane++) for (int step=0;step<steps;step++) {
            int length=0;
            for (byte d:p.notes[lane][step]) length=Math.max(length,d);
            if (length==0) continue;
            int y=64+lane*4;
            g.fill(215+196*step/steps,y,214+196*(step+length)/steps,y+3,
                !p.audible(lane)?0xff555d75:lane<4?0xffffa578:MINT);
        }
        if (app.playhead()>=0) {
            int x=215+196*app.playhead()/steps;
            g.fill(x,62,x+2,97,WHITE);
        }
        app.text(g,(app.playhead()<0?">  ":"II  ")+p.bpm+" BPM   /   "+p.bars+" × 16   /   "+Math.round(2400.0*p.bars/p.bpm)/10.0+" s",214,101,198,DIM);
        btn(g,213,311,116,"open",true);
        btn(g,315,413,116,"rename",false);
        btn(g,213,311,136,"duplicate",false);
        btn(g,315,413,136,"delete",false);
        btn(g,213,311,156,"share",false);
        app.button(g,315,413,156,export==null?"WAV":"WAV …",false);
        app.button(g,213,413,177,uploading()?"Minetify …":app.tr("publish"),!uploading());
        if (!mode.isEmpty()) {
            g.fill(4,21,420,216,0xbb090b13);
            g.fill(92,75,328,159,0xff333c57);
            boolean delete=mode.equals("delete");
            String title=delete?"confirmDelete":mode.equals("publish")?"world":mode;
            app.text(g,app.tr(title),103,86,215,delete?RED:MINT);
            g.fill(102,103,318,124,replace && !delete?0xff426183:0xff15192a);
            app.text(g,input+(delete || replace?"":"_"),107,109,206,WHITE);
            btn(g,102,203,133,"cancel",false);
            btn(g,211,318,133,delete?"delete":mode.equals("publish")?"send":"save",!delete);
        }
        app.text(g,message.isEmpty() && mode.isEmpty()?app.tr("libraryHint"):message,11,201,400,warning?RED:DIM);
    }
}
