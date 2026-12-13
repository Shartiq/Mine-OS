package pixelpc.client.apps.steamine;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.client.input.KeyEvent;

import java.util.function.Supplier;
import java.util.function.BooleanSupplier;
import pixelpc.client.DesktopApp;
import pixelpc.client.apps.mine.MineStats;
import pixelpc.client.apps.mine.MineStats.Medal;

public final class App implements DesktopApp {
    private static final int INK=0xff0c1525, PANEL=0xff192e46, WHITE=0xfff0f7ff,
        MUTED=0xffb3c9df, MINT=0xff63ebc6, BLUE=0xff68c9ff;
    private static final Box STORE=new Box(145,27,218,51), LIBRARY=new Box(222,27,315,51),
        STATS=new Box(319,27,409,51), SUMMARY=new Box(286,58,405,77),
        ACTION=new Box(217,141,390,166);

    private record Box(int left,int top,int right,int bottom) {
        boolean contains(double x,double y) {
            return x>=left && x<right && y>=top && y<bottom;
        }
    }

    private static final int LEFT=263, RIGHT=262, ENTER=257, KP_ENTER=335;
    private static final int CTRL=2, ALT=4, SUPER=8;
    private final Context context;
    private boolean library, added, stats, summary;
    private static final Medal[] MEDALS=Medal.values();
    private Runnable launch;
    private Supplier<MineStats> readStats;
    private MineStats snapshot;
    private BooleanSupplier mineOpen;
    private int refreshTicks;

    public void bindMine(Runnable launch,Supplier<MineStats> readStats,BooleanSupplier mineOpen) {
        this.mineOpen=mineOpen;
        this.launch=launch;
        this.readStats=readStats;
    }

    private void page(int index) {
        library=index==1;
        stats=index==2;
        if (stats) focus(true);
    }

    public void focus(boolean visible) {
        if (visible && stats && readStats!=null) snapshot=readStats.get();
    }

    public void tick(boolean visible) {
        // Only poll the open game. A closed game's save is read once on focus.
        if (visible && stats && mineOpen!=null && mineOpen.getAsBoolean() && ++refreshTicks>=20) {
            refreshTicks=0;
            snapshot=readStats.get();
        }
    }

    boolean showingSummary() { return stats && summary; }
    boolean showingStats() { return stats; }

    public App(Context context) { this.context=context; }
    public String title() { return "Steamine"; }
    public int background() { return INK; }
    boolean inLibrary() { return added; }
    boolean showingLibrary() { return library; }

    public void close() {
        page(0);
        summary=false;
        snapshot=null;
        added=false;
    }

    public void click(double x,double y) {
        if (STORE.contains(x,y)) page(0);
        else if (LIBRARY.contains(x,y)) page(1);
        else if (STATS.contains(x,y)) page(2);
        else if (stats) {
            if (SUMMARY.contains(x,y)) activate();
        } else if (ACTION.contains(x,y)) activate();
    }

    private void activate() {
        if (stats) {
            if (snapshot!=null) summary=!summary;
            else focus(true);
            return;
        }
        if (library) {
            if (!added) library=false;
            else if (launch!=null) launch.run();
        } else if (added) library=true;
        else added=true;
    }

    public boolean key(KeyEvent event) {
        if ((event.modifiers() & (CTRL | ALT | SUPER))!=0) return false;
        switch (event.key()) {
            case LEFT -> page(stats?1:0);
            case RIGHT -> page(library || stats?2:1);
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
        button(g,STORE,label("store"),!library && !stats,mx,my);
        button(g,LIBRARY,label("library")+"  "+(added?1:0),library,mx,my);

        button(g,STATS,label("stats"),stats,mx,my);
        if (stats) {
            drawStats(g,font,mx,my);
            return;
        }
        boolean empty=library && !added;
        g.fill(76,66,405,180,PANEL);
        cover(g,empty);
        g.text(font,label(empty?"collection":"genre"),217,81,BLUE,false);
        String game=empty?label("empty"):Component.translatable("gui.pixelpc.mine.title").getString();
        g.text(font,font.plainSubstrByWidth(game,173),217,101,WHITE,false);
        String detail=label(empty?"hint":library?"owned":"description");
        g.text(font,font.plainSubstrByWidth(detail,173),217,118,MUTED,false);
        if (library && added) {
            if (launch==null) g.text(font,label("launch"),220,149,MUTED,false);
            else {
                g.fill(217,141,390,166,ACTION.contains(mx,my)?0xff88ffda:MINT);
                String play=label("play");
                g.text(font,play,303-font.width(play)/2,149,INK,false);
            }
        } else button(g,ACTION,label(empty?"browse":added?"view":"add"),false,mx,my);
        g.fill(76,190,405,191,0xff294259);
        String hint=label("keys");
        int left=404-font.width(hint);
        g.text(font,label("temporary"),77,198,MUTED,false);
        g.text(font,hint,left,198,BLUE,false);
    }

    private void metric(GuiGraphicsExtractor g,Font font,int x,int y,String key,long value) {
        g.fill(x,y,x+161,y+46,PANEL);
        g.fill(x,y,x+3,y+46,BLUE);
        g.text(font,label(key),x+10,y+9,MUTED,false);
        String digits=Long.toString(value);
        StringBuilder grouped=new StringBuilder();
        for (int i=0;i<digits.length();i++) {
            if (i>0 && (digits.length()-i)%3==0) grouped.append(' ');
            grouped.append(digits.charAt(i));
        }
        g.text(font,grouped.toString(),x+10,y+26,WHITE,false);
    }

    private void drawStats(GuiGraphicsExtractor g,Font font,int mx,int my) {
        String toggle=label(snapshot==null?"retry":summary?"medals":"summary");
        g.fill(286,58,405,77,SUMMARY.contains(mx,my)?0xff305373:PANEL);
        g.text(font,toggle,345-font.width(toggle)/2,63,BLUE,false);
        if (snapshot==null) {
            g.text(font,label("unavailable"),78,85,MUTED,false);
            return;
        }
        g.text(font,Component.translatable("gui.pixelpc.mine.title").getString(),76,64,WHITE,false);
        g.text(font,label("local"),76,197,MUTED,false);
        if (summary) {
            metric(g,font,76,83,"strikes",snapshot.strikes());
            metric(g,font,244,83,"mined",snapshot.mined());
            metric(g,font,76,136,"upgrades",snapshot.upgrades());
            metric(g,font,244,136,"descents",snapshot.descents());
            return;
        }
        int count=0;
        Medal[] medals=MEDALS;
        for (int i=0;i<medals.length;i++) {
            Medal medal=medals[i];
            boolean earned=snapshot.earned(medal);
            if (earned) count++;
            int x=76+i%2*168,y=80+i/2*36;
            int color=earned?MINT:BLUE;
            g.fill(x,y,x+161,y+32,earned?0xff143c40:PANEL);
            g.fill(x,y,x+2,y+32,color);
            String name=label(medal.key);
            g.text(font,font.plainSubstrByWidth(name,148),x+7,y+4,WHITE,false);
            long value=snapshot.progress(medal);
            String score=earned?label("earned"):value+" / "+medal.target;
            g.text(font,score,x+7,y+15,color,false);
            int pixels=(int)(147*Math.min(value,medal.target)/medal.target);
            g.fill(x+7,y+26,x+154,y+28,INK);
            if (pixels>0) g.fill(x+7,y+26,x+7+pixels,y+28,color);
        }
        String score=label("medals")+"   "+count+" / "+medals.length;
        g.text(font,score,275-font.width(score),64,MINT,false);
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
