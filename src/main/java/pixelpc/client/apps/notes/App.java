package pixelpc.client.apps.notes;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import pixelpc.client.TextApp;
import pixelpc.Drive;

public final class App extends TextApp {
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
        saveDelay=noteScroll=0;
    }
    public void documentChanged() { noteScroll=0; }
    public void focus(boolean visible) { if (!visible) notes.save(); }
    public int order() { return 20; }
    public int preview() { return 2; }

    private static final int INK=0xff183659;
    private Drive notes;
    private final Font font;
    private int ticks, noteScroll, saveDelay;

    public App(Context c) { this(c,false); }
    public App(Context c,boolean guest) {
        super(c);
        font=mc.font;
        notes=guest?new Notes():new Notes(FabricLoader.getInstance().getConfigDir(),c.device());
    }

    public boolean key(net.minecraft.client.input.KeyEvent event) {
        if (event.key()==83 && (event.modifiers()&2)!=0) {
            notes.save();
            return true;
        }
        return super.key(event);
    }

    public void open() { notes.load(); }
    public void close() { notes.save(); }
    public void tick(boolean visible) {
        ticks++;
        if (saveDelay>0 && --saveDelay==0) notes.save();
    }
    public boolean scroll(double x,double y,double delta) {
        noteScroll+=(int)Math.signum(delta)*3;
        return true;
    }

    protected boolean multiline() { return true; }
    protected String text() { return notes.text; }
    protected int limit() { return Notes.LIMIT; }
    protected void update(String value) {
        noteScroll=0;
        notes.edit(value);
        saveDelay=15;
    }

    private static String tr(String key) {
        return Component.translatable("gui.pixelpc."+key).getString();
    }

    private record Row(String text,int color) {}

    private void wrap(List<Row> rows,String text,int color,int width) {
        do {
            String line=font.plainSubstrByWidth(text,width);
            rows.add(new Row(line,color));
            if (line.isEmpty()) break;
            text=text.substring(line.length());
        } while (!text.isEmpty());
    }

    private String cursor() { return ticks%20<12 ? "_" : " "; }

    public void render(GuiGraphicsExtractor g,int mx,int my) {
        g.fill(64,21,416,190,0xfffffce8);
        List<Row> rows=new ArrayList<>();
        for (String line:(notes.text+cursor()).split("\n",-1)) wrap(rows,line,INK,333);
        noteScroll=Math.clamp(noteScroll,0,Math.max(0,rows.size()-14));
        int end=rows.size()-noteScroll;
        int y=32;
        for (int i=Math.max(0,end-14);i<end;i++,y+=11) {
            g.fill(69,y+9,410,y+10,0xffe4e0cd);
            g.text(font,rows.get(i).text(),72,y,INK,false);
        }
        String status=notes.noSpace()?"fs.noSpace":notes.failed?"error":notes.temporary()?"id.temporary":notes.readOnly()?"fs.readonly":
            notes.dirty || notes.pending()?"saving":notes.shared()?"fs.shared":"local";
        g.text(font,tr(status),70,196,notes.failed || notes.noSpace() ? 0xffb22723 : INK,false);
        g.text(font,notes.text.length()+"/1024",353,196,INK,false);
    }

    public void icon(GuiGraphicsExtractor g) {
        g.fill(2,0,20,21,0xffffed9c);
        g.fill(2,0,20,4,0xffed9d32);
        for (int h=7;h<19;h+=4) g.fill(5,h,17,h+1,0xffa49364);
    }
}
