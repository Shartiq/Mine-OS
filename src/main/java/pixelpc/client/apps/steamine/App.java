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
        SEARCH=new Box(76,58,224,79), CLEAR=new Box(224,58,245,79),
        ALL=new Box(249,58,297,79), FAVORITES=new Box(301,58,405,79),
        DETAILS=new Box(84,84,201,183), STAR=new Box(365,85,399,106),
        BACK=new Box(76,58,174,79), MEDAL_LINK=new Box(277,58,405,79),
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
    private boolean searching, favoritesOnly, favorite, details;
    private String query="";

    boolean showingDetails() { return details; }
    boolean favorite() { return favorite; }
    boolean matches() {
        if (favoritesOnly && !favorite) return false;
        String q=query.strip().toLowerCase(java.util.Locale.ROOT);
        return "deep dig".contains(q) || "шахта".contains(q);
    }

    private void resetFilters() {
        query="";
        favoritesOnly=false;
        searching=false;
    }

    public boolean type(String input) {
        if (!searching) return false;
        int space=24-query.codePointCount(0,query.length());
        StringBuilder text=new StringBuilder(query);
        input.codePoints().filter(cp->!Character.isISOControl(cp)).limit(space).forEach(text::appendCodePoint);
        query=text.toString();
        return true;
    }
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
        details=false;
        resetFilters();
        library=index==1;
        stats=index==2;
        if (stats) focus(true);
    }

    public void focus(boolean visible) {
        if (!visible) searching=false;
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
        favorite=false;
    }

    public void click(double x,double y) {
        searching=false;
        if (STORE.contains(x,y)) page(0);
        else if (LIBRARY.contains(x,y)) page(1);
        else if (STATS.contains(x,y)) page(2);
        else if (stats) {
            if (SUMMARY.contains(x,y)) activate();
        } else if (details && BACK.contains(x,y)) details=false;
        else if (details && MEDAL_LINK.contains(x,y)) page(2);
        else if (!details && SEARCH.contains(x,y)) searching=true;
        else if (!details && CLEAR.contains(x,y)) query="";
        else if (!details && ALL.contains(x,y)) favoritesOnly=false;
        else if (!details && FAVORITES.contains(x,y)) favoritesOnly=true;
        else if (ACTION.contains(x,y)) activate();
        else if (matches() && (!library || added)) {
            if (STAR.contains(x,y)) {
                favorite=!favorite;
                if (!favorite && favoritesOnly) details=false;
            } else if (!details && DETAILS.contains(x,y)) details=true;
        }
    }

    private void activate() {
        if (stats) {
            if (snapshot!=null) summary=!summary;
            else focus(true);
            return;
        }
        if (!matches()) {
            resetFilters();
            return;
        }
        if (library) {
            if (!added) page(0);
            else if (launch!=null) launch.run();
        } else if (added) page(1);
        else added=true;
    }

    public boolean key(KeyEvent event) {
        if ((event.modifiers() & (CTRL | ALT | SUPER))!=0) return false;
        if (searching) {
            switch (event.key()) {
                case 259 -> {
                    if (!query.isEmpty()) query=query.substring(0,query.offsetByCodePoints(query.length(),-1));
                }
                case 256 -> { searching=false; query=""; }
                case ENTER, KP_ENTER -> {
                    searching=false;
                    details=matches() && (!library || added);
                }
                default -> { return false; }
            }
            return true;
        }
        if (details && event.key()==256) { details=false; return true; }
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
        g.text(font,fit,(b.left+b.right-font.width(fit))/2,b.top+(b.bottom-b.top-8)/2,active?MINT:WHITE,false);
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
        if (details) {
            button(g,BACK,"<  "+label("back"),false,mx,my);
            button(g,MEDAL_LINK,label("medals")+"  >",false,mx,my);
            g.text(font,label("shafts"),185,64,BLUE,false);
        } else {
            g.fill(76,58,245,79,PANEL);
            if (searching) g.fill(76,77,245,79,MINT);
            String input=query;
            while (font.width(input)>130) input=input.substring(input.offsetByCodePoints(0,1));
            String field=searching?input+"|":input.isEmpty()?label("search"):input;
            g.text(font,font.plainSubstrByWidth(field,138),82,64,searching?WHITE:MUTED,false);
            if (!query.isEmpty()) g.text(font,"x",231,64,CLEAR.contains(mx,my)?MINT:WHITE,false);
            button(g,ALL,label("all"),!favoritesOnly,mx,my);
            button(g,FAVORITES,label("favorites"),favoritesOnly,mx,my);
        }
        boolean missing=!matches();
        boolean empty=missing || (library && !added);
        g.fill(76,82,405,186,PANEL);
        if (details) g.text(font,label("offlineHint"),217,172,MUTED,false);
        g.pose().pushMatrix();
        g.pose().translate(0,10);
        cover(g,empty);
        g.pose().popMatrix();
        if (!empty) {
            if (!details) {
                g.fill(84,165,201,182,DETAILS.contains(mx,my)?0xff256254:INK);
                String more=label("details")+"  >";
                g.text(font,more,142-font.width(more)/2,169,MINT,false);
            }
            int gold=favorite?0xffffcf61:STAR.contains(mx,my)?WHITE:MUTED;
            g.fill(379,87,382,101,gold);
            g.fill(374,91,387,94,gold);
            g.fill(376,94,385,98,gold);
            g.fill(375,98,379,101,gold);
            g.fill(382,98,386,101,gold);
        }
        String game=empty?label(missing?"noResults":"empty"):Component.translatable("gui.pixelpc.mine.title").getString();
        g.text(font,font.plainSubstrByWidth(game,145),217,90,WHITE,false);
        String line=empty?label(missing?"tryAgain":"hint"):label(details?"rules":library?"owned":"description");
        g.text(font,font.plainSubstrByWidth(line,179),217,108,MUTED,false);
        if (!empty) g.text(font,label(details?"bonus":"genre"),217,123,BLUE,false);
        if (missing) button(g,ACTION,label("reset"),false,mx,my);
        else if (library && added) {
            if (launch==null) g.text(font,label("launch"),220,149,MUTED,false);
            else {
                g.fill(217,141,390,166,ACTION.contains(mx,my)?0xff88ffda:MINT);
                String play=label("play");
                g.text(font,play,303-font.width(play)/2,149,INK,false);
            }
        } else button(g,ACTION,label(empty?"browse":added?"view":"add"),false,mx,my);
        g.fill(76,190,405,191,0xff294259);
        String hint=details?"Esc  /  Enter":label("keys");
        if (!empty && STAR.contains(mx,my)) {
            g.text(font,label(favorite?"unstar":"star"),77,198,MINT,false);
            return;
        }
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
