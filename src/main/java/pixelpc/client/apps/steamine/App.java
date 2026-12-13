package pixelpc.client.apps.steamine;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.client.input.KeyEvent;

import pixelpc.client.DesktopApp;

public final class App implements DesktopApp {
    private static final int INK=0xff0c1525, PANEL=0xff192e46, WHITE=0xfff0f7ff,
        MUTED=0xffb3c9df, MINT=0xff63ebc6, BLUE=0xff68c9ff;
    private static final Box STORE=new Box(158,27,246,51), LIBRARY=new Box(251,27,405,51),
        ACTION=new Box(217,141,390,166);

    private record Box(int left,int top,int right,int bottom) {
        boolean contains(double x,double y) {
            return x>=left && x<right && y>=top && y<bottom;
        }
    }

    private static final int LEFT=263, RIGHT=262, ENTER=257, KP_ENTER=335;
    private static final int CTRL=2, ALT=4, SUPER=8;
    private final Context context;
    private boolean library, added;

    public App(Context context) { this.context=context; }
    public String title() { return "Steamine"; }
    public int background() { return INK; }
    boolean inLibrary() { return added; }
    boolean showingLibrary() { return library; }

    public void close() {
        library=false;
        added=false;
    }

    public void click(double x,double y) {
        if (STORE.contains(x,y)) library=false;
        else if (LIBRARY.contains(x,y)) library=true;
        else if (ACTION.contains(x,y)) activate();
    }

    private void activate() {
        if (library) {
            if (!added) library=false;
        } else if (added) library=true;
        else added=true;
    }

    public boolean key(KeyEvent event) {
        if ((event.modifiers() & (CTRL | ALT | SUPER))!=0) return false;
        switch (event.key()) {
            case LEFT -> library=false;
            case RIGHT -> library=true;
            case ENTER, KP_ENTER -> activate();
            default -> { return false; }
        }
        return true;
    }

    public void icon(GuiGraphicsExtractor g) {
        g.fill(0,0,22,21,INK);
        for (int i=0;i<5;i++) {
            g.fill(9-2*i,1+i,13+2*i,2+i,MINT);
            g.fill(1+2*i,6+i,3+2*i,16+i,BLUE);
            g.fill(19-2*i,6+i,21-2*i,16+i,0xff3775c8);
        }
        g.fill(5,10,7,13,WHITE);
    }

    private static String label(String key) {
        return Component.translatable("gui.pixelpc.steamine."+key).getString();
    }

    private void button(GuiGraphicsExtractor g,Box b,String text,boolean active,int mx,int my) {
        Font font=context.mc().font;
        boolean hover=b.contains(mx,my);
        g.fill(b.left,b.top,b.right,b.bottom,active?0xff234762:hover?0xff305373:PANEL);
        if (active) g.fill(b.left,b.bottom-2,b.right,b.bottom,MINT);
        String fit=font.plainSubstrByWidth(text,b.right-b.left-6);
        g.text(font,fit,(b.left+b.right-font.width(fit))/2,b.top+8,active?MINT:WHITE,false);
    }

    public void render(GuiGraphicsExtractor g,int mx,int my) {
        Font font=context.mc().font;
        g.fill(64,21,416,56,0xff112238);
        g.fill(76,34,79,44,MINT);
        g.text(font,title(),85,35,WHITE,false);
        button(g,STORE,label("store"),!library,mx,my);
        button(g,LIBRARY,label("library")+"  "+(added?1:0),library,mx,my);

        boolean empty=library && !added;
        g.fill(76,66,405,180,PANEL);
        cover(g,empty);
        g.text(font,label(empty?"collection":"genre"),217,81,BLUE,false);
        String game=empty?label("empty"):Component.translatable("gui.pixelpc.mine.title").getString();
        g.text(font,font.plainSubstrByWidth(game,173),217,101,WHITE,false);
        String detail=label(empty?"hint":library?"launch":"description");
        g.text(font,font.plainSubstrByWidth(detail,173),217,118,MUTED,false);
        if (library && added) {
            g.fill(217,141,390,166,0xff164442);
            g.text(font,label("owned"),228,149,MINT,false);
        } else button(g,ACTION,label(empty?"browse":added?"view":"add"),false,mx,my);
        g.fill(76,190,405,191,0xff294259);
        String hint=label("keys");
        int left=404-font.width(hint);
        g.text(font,label("temporary"),77,198,MUTED,false);
        g.text(font,hint,left,198,BLUE,false);
    }

    private static void cover(GuiGraphicsExtractor g,boolean empty) {
        g.fill(84,74,201,172,0xff0f1e32);
        if (empty) {
            for (int y=103;y<=143;y+=20) g.fill(111,y,174,y+3,0xff456788);
            g.fill(136,115,149,118,MINT);
            g.fill(141,110,144,123,MINT);
            return;
        }
        // Cave walls, crystal clusters and a diagonal pickaxe.
        for (int i=0;i<9;i++) {
            int w=7+(i*13)%21;
            g.fill(84,74+i*10,84+w,84+i*10,0xff233f5c);
            g.fill(201-w,82+i*10,201,92+i*10,0xff203751);
        }
        g.fill(84,157,201,172,0xff294665);
        for (int x=94;x<=178;x+=42) {
            g.fill(x,152,x+10,163,0xff239aa6);
            g.fill(x+3,146,x+8,157,MINT);
            g.fill(x+3,146,x+6,150,WHITE);
        }
        for (int i=0;i<9;i++) {
            int x=113+i*5,y=139-i*5;
            g.fill(x,y,x+9,y+9,0xff975437);
            g.fill(x,y,x+6,y+6,0xffffbf63);
        }
        g.fill(129,92,155,102,BLUE);
        g.fill(149,97,163,111,BLUE);
        g.fill(158,106,168,132,BLUE);
        g.fill(129,92,155,96,WHITE);
        g.fill(163,106,168,121,MINT);
        g.fill(112,101,121,104,MINT);
        g.fill(115,98,118,107,MINT);
    }
}
