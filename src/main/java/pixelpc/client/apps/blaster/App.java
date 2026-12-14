package pixelpc.client.apps.blaster;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import pixelpc.client.DesktopApp;
import pixelpc.client.apps.steamine.SteamineGame;

// Blaster, sold in Steamine. Left click opens a cell, right click marks TNT with a flag.
public final class App implements DesktopApp,SteamineGame {
    private static final int CELL=17, X0=89+(247-BlasterGame.SIZE*CELL)/2, Y0=48;
    private static final int[] NUMBER={0,0xff3a7bff,0xff3aa84c,0xffff5a5a,0xff7a4aff,0xffb0302a,0xff2aa0a0,0xff222222,0xff777777};
    private static final int RESTART_L=196, RESTART_R=228, RESTART_T=24, RESTART_B=44;
    private final Context context;
    private final BlasterGame game=new BlasterGame(System.nanoTime());
    private int best;

    public App(Context context) {
        this.context=context;
        best=load();
    }

    public String title() { return Component.translatable("gui.pixelpc.blaster.title").getString(); }
    public int order() { return 42; }
    public Window window() { return Window.COMPACT; }
    public int background() { return 0xff2b2f36; }
    public String steamineId() { return "blaster"; }
    public String record() { return best>0?Component.translatable("gui.pixelpc.blaster.seconds",best).getString():""; }

    private static Path file() {
        return net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("mine-os-blaster.properties");
    }

    private static int load() {
        try {
            var p=new Properties();
            if (Files.isRegularFile(file())) try (var in=Files.newInputStream(file())) { p.load(in); }
            return Math.max(0,Integer.parseInt(p.getProperty("best","0")));
        } catch (Exception e) { return 0; }
    }

    private void save() {
        try {
            var p=new Properties();
            p.setProperty("best",Integer.toString(best));
            try (var out=Files.newOutputStream(file())) { p.store(out,"Blaster"); }
        } catch (Exception ignored) {}
    }

    public void tick(boolean visible) { if (visible) game.tick(); }

    public void close() { game.reset(); }

    private int cellX(double x) { return (int)Math.floor((x-X0)/CELL); }
    private int cellY(double y) { return (int)Math.floor((y-Y0)/CELL); }

    public void click(double x,double y) {
        if (x>=RESTART_L && x<RESTART_R && y>=RESTART_T && y<RESTART_B) { game.reset(); return; }
        if (x<X0 || y<Y0) return;
        var before=game.state();
        game.reveal(cellX(x),cellY(y));
        if (before!=BlasterGame.State.WON && game.state()==BlasterGame.State.WON) {
            int time=Math.max(1,game.seconds());
            if (best==0 || time<best) { best=time; save(); }
        }
    }

    public boolean press(double x,double y,int button) {
        if (button!=1 || x<X0 || y<Y0) return false;
        game.toggleFlag(cellX(x),cellY(y));
        return true;
    }

    public boolean key(KeyEvent e) {
        if (e.key()==257 || e.key()==335 || e.key()==82) { game.reset(); return true; }
        return false;
    }

    public void icon(GuiGraphicsExtractor g) {
        g.fill(0,0,22,21,0xff2b2f36);
        g.fill(4,6,18,18,0xffd63b2f);
        g.fill(4,10,18,14,0xffeeeeee);
        g.fill(10,2,12,6,0xff3a3a3a);
        g.fill(12,1,14,3,0xffffcf55);
    }

    private static String tr(String key,Object... args) {
        return Component.translatable("gui.pixelpc.blaster."+key,args).getString();
    }

    public void render(GuiGraphicsExtractor g,int mx,int my) {
        Font font=context.mc().font;
        g.fill(89,21,336,46,0xff1f2329);
        // Counters and the restart face.
        g.fill(96,26,140,42,0xff000000);
        g.text(font,String.format("%03d",Math.max(0,game.flagsLeft())),104,30,0xffff5a5a,false);
        g.fill(286,26,330,42,0xff000000);
        g.text(font,String.format("%03d",Math.min(999,game.seconds())),294,30,0xffff5a5a,false);
        boolean hover=mx>=RESTART_L && mx<RESTART_R && my>=RESTART_T && my<RESTART_B;
        g.fill(RESTART_L,RESTART_T,RESTART_R,RESTART_B,hover?0xff8a8f99:0xff6a707b);
        String face=switch (game.state()) { case WON -> "B)"; case LOST -> "X("; default -> ":)"; };
        g.text(font,face,212-font.width(face)/2,30,0xffffcf55,false);
        int size=BlasterGame.SIZE*CELL;
        g.fill(X0-2,Y0-2,X0+size+2,Y0+size+2,0xff15181d);
        for (int y=0;y<BlasterGame.SIZE;y++) for (int x=0;x<BlasterGame.SIZE;x++) {
            int px=X0+x*CELL, py=Y0+y*CELL;
            boolean lost=game.state()==BlasterGame.State.LOST;
            if (game.isOpen(x,y) || (lost && game.isTnt(x,y))) {
                g.fill(px,py,px+CELL-1,py+CELL-1,x==game.hitX && y==game.hitY?0xffb0302a:0xff8a8f99);
                if (game.isTnt(x,y)) {
                    g.fill(px+3,py+4,px+CELL-4,py+CELL-4,0xffd63b2f);
                    g.fill(px+3,py+7,px+CELL-4,py+9,0xffeeeeee);
                } else {
                    int n=game.around(x,y);
                    if (n>0) g.text(font,Integer.toString(n),px+6,py+4,NUMBER[n],false);
                }
            } else {
                boolean over=mx>=px && mx<px+CELL-1 && my>=py && my<py+CELL-1;
                g.fill(px,py,px+CELL-1,py+CELL-1,over?0xff6a707b:0xff5a606b);
                g.fill(px,py,px+CELL-1,py+1,0xff7a808b);
                g.fill(px,py,px+1,py+CELL-1,0xff7a808b);
                if (game.isFlag(x,y)) {
                    g.fill(px+7,py+3,px+8,py+13,0xff222222);
                    g.fill(px+8,py+3,px+12,py+7,0xffff5a5a);
                }
            }
        }
        String line=switch (game.state()) {
            case WON -> tr("won",game.seconds());
            case LOST -> tr("lost");
            case READY -> tr("start");
            default -> tr("best",best==0?"—":best+"");
        };
        g.text(font,line,212-font.width(line)/2,Y0+size+5,0xffdcdedf,false);
    }
}
