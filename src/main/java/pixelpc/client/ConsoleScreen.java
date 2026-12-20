package pixelpc.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import pixelpc.Control;
import pixelpc.TvConsole;
import pixelpc.TvRemote;
import pixelpc.client.apps.snake.SnakeGame;

public final class ConsoleScreen extends Screen {
    private static final int PAPER=0xffeaf1ff,FAINT=0xffa4b8db,MINT=0xff60efc5,GOLD=0xffffcb67;
    private static final int[] GEMS={0,0xff64e0ff,0xffff7586,0xffffcb67,0xffaa92ff};
    private final BlockPos tv,console;
    private final int[] best=new int[2];
    private SnakeGame snake;
    private CrystalDrop drop;
    private int choice,ticks;
    private boolean playing,paused;

    private ConsoleScreen(BlockPos tv,BlockPos console) {
        super(Component.literal("Mine Arcade"));
        this.tv=tv;
        this.console=console;
    }
    public static void open(Minecraft mc,Control packet) {
        try {
            var screen=new ConsoleScreen(BlockPos.of(Long.parseLong(packet.target())),
                BlockPos.of(Long.parseLong(packet.value())));
            if (screen.valid(mc)) mc.setScreen(screen);
        } catch (NumberFormatException ignored) {}
    }
    private boolean valid(Minecraft mc) {
        return mc.level!=null && mc.player!=null && mc.player.isAlive() && !mc.player.isSpectator()
            && TvConsole.connected(mc.level,tv,console)
            && (mc.player.isWithinBlockInteractionRange(console,1.0)
                || mc.player.isWithinBlockInteractionRange(tv,1.0) || TvRemote.aimed(mc.player,tv));
    }
    private static String tr(String key) { return Component.translatable("gui.pixelpc.arcade."+key).getString(); }
    private static String name(int game) {
        return game==0?Component.translatable("gui.pixelpc.snake.title").getString():tr("crystals");
    }
    private void start() {
        playing=true;
        paused=false;
        if (choice==0) {
            snake=new SnakeGame(System.nanoTime());
            snake.start();
        } else drop=new CrystalDrop(System.nanoTime());
    }
    private int score() { return choice==0?snake.score():drop.score; }
    private boolean over() { return choice==0?snake.state()==SnakeGame.State.OVER:drop.over; }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void tick() {
        if (!valid(minecraft)) { onClose(); return; }
        ticks++;
        if (!playing || over()) return;
        if (!minecraft.isWindowActive()) paused=true;
        if (paused) return;
        if (choice==0) snake.tick(); else drop.tick();
        best[choice]=Math.max(best[choice],score());
    }
    @Override public boolean keyPressed(KeyEvent event) {
        int key=event.key();
        boolean enter=key==257 || key==335;
        if (key==256) {
            if (playing) playing=false;
            else onClose();
        } else if (!playing) {
            if (key==263 || key==65 || key==49) choice=0;
            if (key==262 || key==68 || key==50) choice=1;
            if (enter || key==32) start();
        } else if (over()) {
            if (enter) start();
        } else if (key==80 || enter) paused=!paused;
        else if (!paused) switch (key) {
            case 263,65 -> { if (choice==0) snake.turn(-1,0); else drop.move(-1); }
            case 262,68 -> { if (choice==0) snake.turn(1,0); else drop.move(1); }
            case 265,87 -> { if (choice==0) snake.turn(0,-1); else drop.rotate(); }
            case 264,83 -> { if (choice==0) snake.turn(0,1); else drop.fall(false); }
            case 32 -> { if (choice==1) drop.fall(true); }
        }
        if (playing) best[choice]=Math.max(best[choice],score());
        return true;
    }
    private float scale() { return Math.min(width/360f,height/210f); }
    private int tile(double x,double y) {
        double u=(x-width/2f)/scale()+180,v=(y-height/2f)/scale()+105;
        if (v<42 || v>=166) return -1;
        return u>=18 && u<174?0:u>=186 && u<342?1:-1;
    }
    @Override public boolean mouseClicked(MouseButtonEvent e,boolean twice) {
        if (e.button()!=0) return true;
        if (!playing) {
            int hit=tile(e.x(),e.y());
            if (hit>=0) { choice=hit; start(); }
        }
        return true;
    }
    private void line(GuiGraphicsExtractor g,String text,int x,int y,int color) {
        g.text(font,text,x-font.width(text)/2,y,color,false);
    }
    private void gem(GuiGraphicsExtractor g,int x,int y,int kind) {
        int color=GEMS[kind];
        g.fill(x+1,y+1,x+10,y+10,color);
        g.fill(x+2,y+2,x+7,y+3,0x99ffffff);
        g.fill(x+2,y+8,x+9,y+10,0x4408112b);
        // Distinct marks keep the four colors readable without relying on hue.
        int ink=0xff232344;
        if ((kind&1)!=0) g.fill(x+3,y+5,x+8,y+6,ink);
        if ((kind&2)!=0) g.fill(x+5,y+3,x+6,y+8,ink);
        if (kind==4) g.fill(x+4,y+4,x+7,y+7,ink);
    }
    private void menu(GuiGraphicsExtractor g,int hover) {
        for (int i=0;i<2;i++) {
            int x=18+168*i,c=i==0?MINT:GOLD;
            boolean selected=i==(hover<0?choice:hover);
            g.fill(x,42,x+156,166,selected?c:0xff354565);
            g.fill(x+2,44,x+154,164,i==0?0xff11333b:0xff38294b);
            if (i==0) {
                for (int n=0;n<9;n++) {
                    int u=x+30+n*10,v=78+(int)(9*Math.sin(ticks*.12+n*.74));
                    g.fill(u,v,u+9,v+9,n==8?PAPER:MINT);
                }
                gem(g,x+120,78,3);
            } else {
                for (int n=0;n<6;n++) gem(g,x+47+11*n,91-(n%3)*11,1+n%4);
                gem(g,x+58,51+ticks%26,2);
            }
            line(g,name(i),x+78,114,PAPER);
            line(g,tr("best")+"  "+best[i],x+78,139,c);
        }
        line(g,tr("pick"),180,184,FAINT);
    }
    private void game(GuiGraphicsExtractor g) {
        g.fill(12,35,221,199,0xff101c30);
        int color=choice==0?MINT:GOLD;
        if (choice==0) {
            int[] head=snake.head();
            for (int y=0;y<SnakeGame.ROWS;y++) for (int x=0;x<SnakeGame.COLS;x++) {
                int u=18+x*11,v=46+y*11;
                boolean face=x==head[0] && y==head[1];
                g.fill(u,v,u+10,v+10,face?PAPER:snake.occupied(x,y)?MINT:0xff1a2a41);
                if (face) g.fill(u+3,v+3,u+6,v+6,0xff123343);
            }
            gem(g,18+snake.foodX()*11,46+snake.foodY()*11,snake.foodKind()+1);
        } else {
            for (int y=0;y<CrystalDrop.H;y++) for (int x=0;x<CrystalDrop.W;x++) {
                int u=44+x*11,v=40+y*11,k=drop.cell(x,y);
                if (k==0) g.fill(u+1,v+1,u+10,v+10,0xff1a2a41);
                else gem(g,u,v,k);
            }
            line(g,tr("next"),176,62,FAINT);
            gem(g,165,79,drop.nextA);
            gem(g,176,79,drop.nextB);
            if (drop.chain>1) line(g,"x"+drop.chain,176,118,GOLD);
        }
        line(g,name(choice),285,43,color);
        line(g,tr("score")+"  "+score(),285,65,PAPER);
        line(g,tr("best")+"  "+best[choice],285,79,FAINT);
        int y=101;
        for (var row:font.split(Component.literal(tr(choice==0?"steer":"match")),116)) {
            g.text(font,row,228,y,FAINT,false);
            y+=11;
        }
        line(g,"P   "+tr("pause"),285,165,PAPER);
        line(g,"Esc   "+tr("menu"),285,182,PAPER);
        if (paused || over()) {
            g.fill(12,35,221,199,0xc5091123);
            line(g,tr(over()?"over":"pause"),116,100,color);
            line(g,"Enter   "+tr(over()?"again":"resume"),116,122,PAPER);
        }
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g,int mx,int my,float dt) {
        g.fill(0,0,width,height,0xff080e1c);
        float s=scale();
        g.pose().pushMatrix();
        g.pose().translate(width/2f-180*s,height/2f-105*s).scale(s,s);
        g.fill(12,12,22,22,MINT);
        g.fill(15,15,19,19,0xff080e1c);
        g.text(font,"MINE ARCADE",29,13,PAPER,false);
        g.text(font,"TV  /  AV",294,13,FAINT,false);
        if (playing) game(g); else menu(g,tile(mx,my));
        g.pose().popMatrix();
    }
}
