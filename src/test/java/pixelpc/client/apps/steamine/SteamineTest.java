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
        int[] launches={0}, reads={0};
        app.bindMine(()->launches[0]++,()->{ reads[0]++; return null; },()->true);
        app.click(280,150);
        assert launches[0]==1;
        app.click(365,38);
        assert app.showingStats() && reads[0]==1;
        for(int i=0;i<20;i++) app.tick(false);
        assert reads[0]==1;
        for(int i=0;i<20;i++) app.tick(true);
        assert reads[0]==2;
        app.click(300,65);
        assert reads[0]==3 && !app.showingSummary();
        app.bindMine(()->launches[0]++,()->new pixelpc.client.apps.mine.MineStats(12,30,1,0),()->false);
        app.click(300,65);
        app.click(300,65);
        assert app.showingSummary();
        app.click(280,150);
        assert app.showingSummary();
        app.key(new KeyEvent(257,0,0));
        assert !app.showingSummary();
        app.click(280,150);
        assert launches[0]==1;
        app.key(new KeyEvent(263,0,0));
        assert app.showingLibrary() && app.inLibrary();
        app.key(new KeyEvent(257,0,0));
        assert launches[0]==2;
        app.close();
        app.open();
        app.click(280,38);
        app.click(280,150);
        assert launches[0]==2 && !app.inLibrary();
        System.out.println("Steamine OK");
    }
}
