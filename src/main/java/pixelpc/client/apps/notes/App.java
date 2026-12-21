package pixelpc.client.apps.notes;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import pixelpc.client.DesktopApp;
import net.minecraft.client.Minecraft;
import pixelpc.Drive;

public final class App implements DesktopApp {
    public String title() { return tr("notes"); }
    public String windowTitle() {
        var doc=notes.get(notes.current());
        return tr("notes")+(doc==null?"":" · "+doc.name());
    }
    public Drive drive() { return notes; }
    public void use(Drive drive) {
        notes.save();
        notes=drive;
        notes.load();
        saveDelay=0;
        documentChanged();
    }
    public void documentChanged() { editor.sync(notes); }
    public void focus(boolean visible) { if (!visible) { editor.dragging=false; notes.save(); } }
    public int order() { return 20; }
    public int preview() { return 2; }

    private static final int INK=0xff183659;
    private Drive notes;
    private final Font font;
    private final Minecraft mc;
    private final Editor editor;
    private final boolean phone;
    private int ticks,saveDelay;
    private static final int LEFT=73, TOP=46, STEP=11;

    public App(Context c) { this(c,false); }
    public App(Context c,boolean guest) {
        mc=c.mc();
        font=mc.font;
        phone=c.phone()!=null;
        editor=new Editor(font::width,phone?171:331,phone?16:13);
        notes=guest?new Notes():new Notes(FabricLoader.getInstance().getConfigDir(),c.device(),c.account());
    }

    public boolean key(net.minecraft.client.input.KeyEvent event) {
        editor.sync(notes);
        int k=event.key();
        boolean ctrl=(event.modifiers()&2)!=0,shift=(event.modifiers()&1)!=0;
        if (k==256 && (editor.dragging || editor.anchor!=editor.caret)) {
            editor.dragging=false;
            editor.place(editor.caret,false);
        } else if (ctrl && k==83) notes.save();
        else if (ctrl && k==65) editor.all();
        else if (ctrl && (k==90 || k==89)) editor.history(k==89 || shift);
        else if (ctrl && (k==67 || k==88)) {
            String selection=editor.selection();
            if (!selection.isEmpty()) {
                mc.keyboardHandler.setClipboard(selection);
                if (k==88) editor.erase(true,false);
            } else if (k==67) mc.keyboardHandler.setClipboard(notes.text);
        } else if (event.isPaste()) return type(mc.keyboardHandler.getClipboard());
        else if (k==259 || k==261) editor.erase(k==259,ctrl);
        else if (k==257 || k==335) return type("\n");
        else if (k>=262 && k<=269) editor.navigate(k,shift,ctrl);
        else return false;
        changed();
        return true;
    }
    public boolean type(String input) {
        editor.sync(notes);
        editor.insert(input);
        changed();
        return true;
    }
    private void changed() {
        ticks=0;
        if (notes.dirty) saveDelay=15;
    }
    public void open() { notes.load(); documentChanged(); }
    public void close() { editor.dragging=false; notes.save(); }
    public void tick(boolean visible) {
        ticks++;
        if (saveDelay>0 && --saveDelay==0) notes.save();
    }
    public boolean scroll(double x,double y,double delta) {
        editor.scroll(-(int)Math.signum(delta)*3);
        return true;
    }
    private void point(double x,double y,boolean extend) {
        int row=editor.top+Math.clamp((int)((y-TOP+1)/STEP),0,editor.visible-1);
        editor.point(row,(int)Math.round(x-LEFT),extend);
    }
    public void click(double x,double y) {
        editor.sync(notes);
        if (y>=23 && y<41 && x>=68 && x<(phone?251:273)) {
            if (x<129) editor.history(false);
            else if (x<191) editor.history(true);
            else editor.all();
            changed();
        } else if (y>=42 && y<(phone?223:190)) {
            point(x,y,false);
            editor.dragging=true;
            ticks=0;
        }
    }
    public void move(double x,double y) {
        editor.sync(notes);
        if (editor.dragging) point(x,y,true);
    }
    public void release(double x,double y,int button) {
        if (button==0 && editor.dragging) { move(x,y); editor.dragging=false; }
    }
    private static String tr(String key) {
        return Component.translatable("gui.pixelpc."+key).getString();
    }
    private void action(GuiGraphicsExtractor g,int x,int w,String key,boolean enabled,int mx,int my) {
        boolean hot=enabled && mx>=x && mx<x+w && my>=23 && my<41;
        g.fill(x,23,x+w,41,hot?0xff345698:enabled?0xffdce6f4:0xffe6ebef);
        String label=font.plainSubstrByWidth(tr("editor."+key),w-5);
        g.text(font,label,x+(w-font.width(label))/2,28,hot?0xffffffff:enabled?INK:0xff78889b,false);
    }
    public void render(GuiGraphicsExtractor g,int mx,int my) {
        editor.sync(notes);
        int right=phone?256:416, bottom=phone?223:190;
        g.fill(64,21,right,bottom,0xfffffce8);
        g.fill(64,21,right,43,0xfff4f7fc);
        action(g,68,59,"undo",editor.canUndo(),mx,my);
        action(g,130,59,"redo",editor.canRedo(),mx,my);
        action(g,192,phone?59:81,"selectAll",!notes.text.isEmpty(),mx,my);
        int row=editor.row();
        int selected=editor.end()-editor.start();
        String location=selected>0?tr("editor.selected")+" "+selected:
            (row+1)+" : "+(1+editor.caret-editor.lines.get(row).start());
        if (!phone) g.text(font,location,408-font.width(location),28,INK,false);
        int size=editor.lines.size();
        for (int i=editor.top;i<Math.min(size,editor.top+editor.visible);i++) {
            int y=TOP+(i-editor.top)*STEP;
            var line=editor.lines.get(i);
            g.fill(69,y+9,right-9,y+10,0xffe4e0cd);
            if (editor.start()<=line.end() && editor.end()>line.start() && selected>0) {
                int a=LEFT+editor.x(line,editor.start()),b=LEFT+editor.x(line,editor.end());
                g.fill(a,y-1,b+(editor.end()>line.end()?3:0),y+9,0xffb7d8ff);
            }
            g.text(font,editor.line(line),LEFT,y,INK,false);
            if (i==row && !notes.readOnly() && ticks%20<12) {
                int x=LEFT+editor.x(line,editor.caret);
                g.fill(x,y-1,x+1,y+9,0xff2352bc);
            }
        }
        if (size>editor.visible) {
            int h=Math.max(7,(bottom-50)*editor.visible/size);
            int y=TOP+(bottom-50-h)*editor.top/(size-editor.visible);
            g.fill(right-6,y,right-3,y+h,0xff789ac2);
        }
        String status=notes.noSpace()?"fs.noSpace":notes.failed?"error":notes.temporary()?"id.temporary":notes.readOnly()?"fs.readonly":
            notes.dirty || notes.pending()?"saving":notes.shared()?"fs.shared":"local";
        g.text(font,font.plainSubstrByWidth(tr(status),phone?109:270),70,bottom+6,notes.failed || notes.noSpace() ? 0xffb22723 : INK,false);
        g.text(font,notes.text.length()+"/1024",right-63,bottom+6,INK,false);
    }

    public void icon(GuiGraphicsExtractor g) {
        g.fill(2,0,20,21,0xffffed9c);
        g.fill(2,0,20,4,0xffed9d32);
        for (int h=7;h<19;h+=4) g.fill(5,h,17,h+1,0xffa49364);
    }
}
