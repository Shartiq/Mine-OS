package pixelpc.client.apps.snake;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import pixelpc.client.DesktopApp;
import pixelpc.client.apps.steamine.SteamineGame;

// Ore Snake, sold in Steamine. Arrow keys or WASD steer, Enter or a click starts again.
public final class App implements DesktopApp,SteamineGame {
    private static final int CELL=12, X0=89+(247-SnakeGame.COLS*CELL)/2, Y0=45;
    private static final int[] ORE={0xff2b2b2b,0xffd8a07a,0xffffcf55,0xff5ae0ff};
    private final Context context;
    private final SnakeGame game=new SnakeGame(System.nanoTime());
    private int best;
    private boolean paused;
    private int frames=1;
    private int[] previousTail;
    private long moved;
    public void graphics(int gpu) {
        frames=switch(gpu) { case 16 -> 12; case 8 -> 6; case 4 -> 3; default -> 1; };
    }

    public App(Context context) {
        this.context=context;
        best=load();
    }

    public String title() { return Component.translatable("gui.pixelpc.snake.title").getString(); }
    public int order() { return 41; }
    public Window window() { return Window.COMPACT; }
    public int background() { return 0xff10161c; }
    public String steamineId() { return "snake"; }
    public String record() { return best>0?Component.translatable("gui.pixelpc.snake.points",best).getString():""; }

    private static Path file() {
        return net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("mine-os-snake.properties");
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
            try (var out=Files.newOutputStream(file())) { p.store(out,"Ore Snake"); }
        } catch (Exception ignored) {}
    }

    public void tick(boolean visible) {
        if (!visible || paused) return;
        int[] tail=game.body.peekFirst();
        if (!game.tick()) return;
        previousTail=tail;
        moved=System.nanoTime();
        if (game.state()==SnakeGame.State.OVER && game.score()>best) { best=game.score(); save(); }
    }

    public void focus(boolean visible) { if (!visible) paused=game.state()==SnakeGame.State.RUNNING; }

    public void close() { previousTail=null; if (game.state()==SnakeGame.State.RUNNING) game.reset(); paused=false; }

    public void click(double x,double y) {
        paused=false;
        if (game.state()!=SnakeGame.State.RUNNING) game.start();
    }

    public boolean key(KeyEvent e) {
        switch (e.key()) {
            case 265, 87 -> game.turn(0,-1);
            case 264, 83 -> game.turn(0,1);
            case 263, 65 -> game.turn(-1,0);
            case 262, 68 -> game.turn(1,0);
            case 257, 335, 32 -> { paused=false; if (game.state()!=SnakeGame.State.RUNNING) game.start(); }
            case 80 -> { if (game.state()==SnakeGame.State.RUNNING) paused=!paused; }
            default -> { return false; }
        }
        if (paused && game.state()==SnakeGame.State.RUNNING && e.key()!=80) paused=false;
        return true;
    }

    public void icon(GuiGraphicsExtractor g) {
        g.fill(0,0,22,21,0xff10161c);
        g.fill(2,14,14,18,0xff4caf3a);
        g.fill(10,6,14,18,0xff4caf3a);
        g.fill(10,6,18,10,0xff6fd35a);
        g.fill(15,7,17,9,0xff10161c);
        g.fill(4,4,8,8,0xff5ae0ff);
    }

    private static String tr(String key,Object... args) {
        return Component.translatable("gui.pixelpc.snake."+key,args).getString();
    }

    public void render(GuiGraphicsExtractor g,int mx,int my) {
        Font font=context.mc().font;
        g.fill(89,21,336,43,0xff182028);
        g.text(font,tr("score",game.score()),95,28,0xffffffff,false);
        String record=tr("best",Math.max(best,game.score()));
        g.text(font,record,330-font.width(record),28,0xffffcf55,false);
        int w=SnakeGame.COLS*CELL, h=SnakeGame.ROWS*CELL;
        g.fill(X0-2,Y0-2,X0+w+2,Y0+h+2,0xff3a4048);
        for (int y=0;y<SnakeGame.ROWS;y++) for (int x=0;x<SnakeGame.COLS;x++)
            g.fill(X0+x*CELL,Y0+y*CELL,X0+x*CELL+CELL,Y0+y*CELL+CELL,(x+y)%2==0?0xff141b22:0xff17202a);
        // Ore.
        int fx=X0+game.foodX*CELL, fy=Y0+game.foodY*CELL;
        g.fill(fx+1,fy+1,fx+CELL-1,fy+CELL-1,0xff5a606b);
        g.fill(fx+3,fy+3,fx+6,fy+6,ORE[game.foodKind]);
        g.fill(fx+6,fy+6,fx+9,fy+9,ORE[game.foodKind]);
        // Interpolate the last move only. Input, collisions and scores use the same ticks on every PC.
        int i=0;
        int[] previous=previousTail;
        float mix=1;
        if (frames>1 && previous!=null && !paused && game.state()==SnakeGame.State.RUNNING)
            mix=Math.min(1,(1+(int)((System.nanoTime()-moved)*frames/90000000L))/(float)frames);
        for (int[] c:game.body) {
            int x=X0+c[0]*CELL, y=Y0+c[1]*CELL;
            if (mix<1) {
                x+=Math.round((previous[0]-c[0])*CELL*(1-mix));
                y+=Math.round((previous[1]-c[1])*CELL*(1-mix));
            }
            previous=c;
            boolean head=i==game.body.size()-1;
            g.fill(x+1,y+1,x+CELL-1,y+CELL-1,head?0xff6fd35a:i%2==0?0xff4caf3a:0xff3f9a30);
            if (head) {
                int ex=x+CELL/2+game.dx*2-1, ey=y+CELL/2+game.dy*2-1;
                g.fill(ex,ey,ex+2,ey+2,0xff10161c);
            }
            i++;
        }
        String line=switch (game.state()) {
            case READY -> tr("start");
            case OVER -> tr("over",game.score());
            default -> paused?tr("paused"):"";
        };
        if (!line.isEmpty()) {
            int tw=font.width(line);
            g.fill(212-tw/2-6,Y0+h/2-8,212+tw/2+6,Y0+h/2+8,0xd0000000);
            g.text(font,line,212-tw/2,Y0+h/2-4,0xffffffff,false);
        }
        g.text(font,tr("keys"),95,Y0+h+4,0xff8f98a0,false);
    }
}
