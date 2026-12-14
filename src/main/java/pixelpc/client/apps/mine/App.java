package pixelpc.client.apps.mine;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import pixelpc.client.DesktopApp;

public final class App implements DesktopApp {
    public String title() { return Component.translatable("gui.pixelpc.mine.title").getString(); }
    public int order() { return 40; }
    public int preview() { return 5; }
    public Window window() { return Window.COMPACT; }
    public int background() { return 0xff101829; }

    private final MinePanel mine;
    public App(Context c) { mine=new MinePanel(c.mc()); }
    public String exportSave() throws java.io.IOException { return mine.exportSave(); }
    public void importSave(String text) throws java.io.IOException { mine.importSave(text); }
    public MineStats stats() { return mine.stats(); }
    public void tick(boolean visible) { mine.tick(visible); }
    public void open() { mine.open(); }
    public void close() { mine.save(); }
    public void click(double x,double y) { mine.click(x-25,y); }
    public void render(GuiGraphicsExtractor g,int mx,int my) {
        g.pose().pushMatrix();
        g.pose().translate(25,0);
        mine.render(g,mx-25,my);
        g.pose().popMatrix();
    }

    public void icon(GuiGraphicsExtractor g) {
        MinePanel.icon(g,0,0);
    }
}
