package pixelpc.client.apps.mineium;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import pixelpc.client.DesktopApp;

public final class App implements DesktopApp {
    public String title() { return "Mineium"; }
    public int order() { return 60; }
    public int preview() { return 7; }

    private final Mineium web;
    public App(Context c) { web=new Mineium(c); }
    public void onNotice(java.util.function.Consumer<String> send) { web.notices(send); }
    public void services(java.util.function.Consumer<String> launch) { web.launch=launch; }
    public void bind(java.util.UUID token,java.util.function.Consumer<String> send) {
        web.exchange.bind(token,send);
    }
    public void receive(net.minecraft.network.protocol.common.custom.CustomPacketPayload packet) {
        if (packet instanceof pixelpc.Control cmd) {
            if (cmd.action().equals("mailNews")) web.news.receive(cmd);
            else if (cmd.action().equals("mailProfile")) web.profile.receive(cmd);
            else if (cmd.action().equals("mail") || cmd.action().equals("dime")) web.receive(cmd);
            else web.exchange.receive(cmd);
        }
    }
    public void tick(boolean visible) { web.tick(visible); }
    public void focus(boolean visible) { web.focus(visible); }
    public void close() { web.close(); }
    public void dispose() { web.profile.dispose(); }
    public void click(double x,double y) { web.click(x,y); }
    public void move(double x,double y) { web.move(x,y); }
    public boolean press(double x,double y,int button) { return web.press(x,y,button); }
    public void release(double x,double y,int button) { web.release(x,y,button); }
    public boolean scroll(double x,double y,double delta) { return web.scroll(x,y,delta); }
    public boolean key(KeyEvent e) { return web.key(e); }
    public boolean keyUp(KeyEvent e) { return web.keyUp(e); }
    public boolean type(String text) { return web.type(text); }
    public void render(GuiGraphicsExtractor g,int mx,int my) { web.render(g,mx,my); }

    public boolean mobile(pixelpc.client.MobileUI ui) { return web.mobile(ui); }
    public boolean mobileBack() { return web.mobileBack(); }

    public void icon(GuiGraphicsExtractor g) {
        g.fill(1,2,21,19,0xff4369de);
        g.fill(4,0,18,21,0xff4369de);
        g.fill(5,4,17,16,0xff77dbff);
        g.fill(2,9,20,11,0xffffffff);
        g.fill(10,2,12,19,0xffffffff);
        g.fill(14,13,20,19,0xfffcd762);
    }
}
