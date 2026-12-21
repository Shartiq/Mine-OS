package pixelpc.client.apps.minecord;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import pixelpc.*;
import pixelpc.client.TextApp;

public final class App extends TextApp {
    public String title() { return "Minecord"; }
    public int order() { return 10; }
    public int preview() { return 1; }
    public Window window() { return Window.FULL; }

    private final MinecordPanel panel;

    public App(Context c) {
        super(c);
        panel=new MinecordPanel(mc,c.pos(),c.account(),c.phone());
    }

    public void onMessage(Runnable callback) { panel.notifyMessage=callback; }
    public boolean mobileChat(pixelpc.client.MobileUI ui) { return panel.mobileChat(ui); }
    public void dismissDialog() { panel.cancel(); }
    public boolean enterChat() { return panel.enterChat(); }
    public boolean mobile(pixelpc.client.MobileUI ui) { return panel.mobile(ui); }
    public boolean profileOpen() { return panel.profileOpen(); }
    public boolean chatRequested() { return panel.chatRequested(); }
    public String captureStatus() { return panel.captureStatus(); }
    public boolean backgroundVideo() { return panel.pip(); }
    public void drawPreview(GuiGraphicsExtractor g,int x,int y) { panel.drawPreview(g,x,y); }
    public boolean previewHit(double x,double y) {
        var box=panel.preview();
        return box!=null && box.hit(x,y);
    }
    public void restoreVideo() { panel.restoreVideo(); }
    public void open() { panel.open(true); }
    public void focus(boolean visible) { panel.focus(visible); }
    public void close() { panel.open(false); }
    public void dispose() { panel.dispose(); }
    public void tick(boolean visible) { panel.tick(); }
    public void render(GuiGraphicsExtractor g,int mx,int my) { panel.render(g,mx,my); }
    public void click(double x,double y) { panel.click(x,y); }
    public void move(double x,double y) { panel.move(x); }
    public void release(double x,double y,int button) { panel.release(); }
    public boolean scroll(double x,double y,double delta) {
        panel.scroll(x,y,(int)Math.signum(delta));
        return true;
    }

    protected String text() { return panel.text(); }
    protected int limit() { return panel.limit(); }
    protected void update(String value) { panel.text(value); }
    protected void enter() { panel.send(); }
    public boolean key(KeyEvent e) {
        if (e.key()==258 && panel.nextField()) return true;
        if (e.key()==256) return panel.cancel();
        return super.key(e);
    }

    public void receive(CustomPacketPayload packet) {
        switch (packet) {
            case Minecord.Message msg -> panel.receive(msg);
            case Control cmd -> panel.receive(cmd);
            case VideoFrame video -> panel.receive(video);
            case Voice voice -> panel.receive(voice);
            default -> {}
        }
    }

    public void icon(GuiGraphicsExtractor g) {
        g.fill(0,0,22,20,0xff5865ed);
        g.fill(3,5,19,14,0xffffffff);
        g.fill(6,14,10,17,0xffffffff);
        for (int x=6;x<=14;x+=4) g.fill(x,9,x+2,11,0xff5865ed);
        if (panel.unread()) g.fill(17,0,23,6,0xffff4433);
    }
}
