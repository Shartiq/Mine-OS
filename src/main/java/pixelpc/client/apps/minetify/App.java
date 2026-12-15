package pixelpc.client.apps.minetify;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import pixelpc.client.DesktopApp;

public final class App implements DesktopApp {
    public String title() { return "Minetify"; }
    public int order() { return 50; }
    public int preview() { return 6; }
    public Window window() { return Window.COMPACT; }
    public int background() { return 0xff10181c; }

    private static final int[] BARS={6,12,16,8,12};
    private final Minetify music=Minetify.INSTANCE;
    public App(Context c) { music.desktop(c.pos()); }
    public void close() { music.leave(); }
    public void dispose() { music.leave(); }
    public void open() { music.refresh(); }
    public boolean scroll(double x,double y,double delta) { return music.scroll(delta); }
    private boolean dragging;
    public void click(double x,double y) {
        dragging=music.canDrag() && y>=96 && y<137;
        music.click(x-25,y);
    }
    public void move(double x,double y) { if (dragging) music.drag(x-25,y); }
    public void release(double x,double y,int button) { dragging=false; }
    public void focus(boolean visible) { if (!visible) dragging=false; }
    public void render(GuiGraphicsExtractor g,int mx,int my) {
        g.pose().pushMatrix();
        g.pose().translate(25,0);
        music.render(g,mx-25,my);
        g.pose().popMatrix();
    }

    public void icon(GuiGraphicsExtractor g) {
        g.fill(0,0,22,21,0xff132f29);
        for(int i=0;i<5;i++) {
            int h=BARS[i];
            g.fill(2+i*4,11-h/2,4+i*4,11+h/2,0xff56ed9f);
        }
    }
}
