package pixelpc.client.apps.steamine;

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
        app.click(270,150);
        assert app.inLibrary();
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
        System.out.println("Steamine OK");
    }
}
