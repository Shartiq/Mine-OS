package pixelpc.client.apps.steamine;

import net.minecraft.client.input.KeyEvent;

public final class SteamineTest {
    public static void main(String[] args) {
        App app=new App(null);
        app.open();
        assert !app.inLibrary() && !app.showingLibrary();
        app.click(300,38);
        assert app.showingLibrary() && !app.inLibrary();
        app.click(270,150);
        assert !app.showingLibrary() && !app.inLibrary();
        app.click(390,150);
        app.click(300,166);
        assert !app.inLibrary();
        app.click(270,150);
        assert app.inLibrary() && !app.showingLibrary();
        app.click(270,150);
        assert app.inLibrary() && app.showingLibrary();
        app.click(300,38);
        app.focus(false);
        app.focus(true);
        assert app.showingLibrary() && app.inLibrary();
        app.click(180,38);
        assert !app.showingLibrary() && app.inLibrary();
        assert !new App(null).inLibrary();
        app.click(300,38);
        app.close();
        app.open();
        assert !app.showingLibrary() && !app.inLibrary();
        assert !app.key(new KeyEvent(257,0,2)); // Ctrl+Enter
        assert !app.key(new KeyEvent(256,0,0)); // Esc belongs to the shell
        assert !app.inLibrary();
        assert app.key(new KeyEvent(262,0,0)) && app.showingLibrary();
        assert app.key(new KeyEvent(263,0,0)) && !app.showingLibrary();
        assert app.key(new KeyEvent(257,0,0)) && app.inLibrary();
        assert app.key(new KeyEvent(335,0,0)) && app.showingLibrary();
        assert app.key(new KeyEvent(257,0,0)) && app.inLibrary();
        System.out.println("Steamine OK");
    }
}
