package pixelpc.client.apps.steamine;

import net.minecraft.client.input.KeyEvent;

public final class SteamineTest {
    private static void login(App app,boolean register,String pin) throws Exception {
        if (register) app.click(100,166);
        app.click(220,74);
        app.type("Marmello");
        app.click(220,105);
        app.type(pin);
        if (register) {
            app.click(220,140);
            app.type(pin);
        }
        app.click(250,170);
        long until=System.nanoTime()+10_000_000_000L;
        while (!app.signedIn() && System.nanoTime()<until) {
            app.tick(true);
            Thread.sleep(5);
        }
        assert app.signedIn();
    }

    public static void main(String[] args) throws Exception {
        var root=java.nio.file.Files.createTempDirectory("steamine");
        try {
            checkAccounts(root);
        } finally {
            try(var files=java.nio.file.Files.list(root)) {
                for(var file:files.toList()) java.nio.file.Files.delete(file);
            }
            java.nio.file.Files.delete(root);
        }
    }

    private static void checkAccounts(java.nio.file.Path root) throws Exception {
        var first=java.util.UUID.randomUUID();
        var second=java.util.UUID.randomUUID();
        App app=new App(root,first);
        assert !app.signedIn() && !app.canPlay();
        login(app,true,"314159");
        assert !app.inLibrary() && !app.canPlay();
        assert Profile.access(root,first,"marmello","111111",false)==null;
        assert Profile.access(root,first,"../escape","314159",true)==null;
        try {
            Profile.access(root,first,"MARMELLO","123456",true);
            throw new AssertionError("Duplicate account");
        } catch (java.nio.file.FileAlreadyExistsException expected) {}
        assert !java.nio.file.Files.readString(root.resolve("user-marmello.properties")).contains("314159");
        checkCatalog(app);
        app.click(270,150);
        assert !app.inLibrary();
        app.click(120,142);
        assert !app.inLibrary();
        app.click(270,150);
        app.click(280,142);
        assert app.inLibrary() && app.showingLibrary() && !app.canPlay();
        app.click(270,150);
        assert app.downloading();
        app.click(270,150);
        assert !app.downloading() && !app.canPlay();
        app.click(270,150);
        for(int i=0;i<99;i++) app.tick(false);
        assert !app.canPlay();
        app.tick(false);
        assert app.canPlay();
        app.click(380,92);
        assert app.favorite();
        app.close();
        app.open();
        assert app.signedIn() && app.canPlay() && app.favorite();
        app.click(366,198);
        assert !app.signedIn() && !app.canPlay();
        var pc2=new App(root,second);
        login(pc2,false,"314159");
        assert pc2.inLibrary() && pc2.favorite() && !pc2.canPlay();
        pc2.click(280,38);
        pc2.click(270,150);
        for(int i=0;i<100;i++) pc2.tick(true);
        assert pc2.canPlay();
        var other=Profile.access(root,first,"Someone","123456",true);
        assert !other.owns() && !other.installed() && !other.favorite();
        login(app,false,"314159");
        assert app.canPlay();
        app.click(280,38);
        System.out.println("Account, purchase, device install, cancellation and logout OK");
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
        assert app.canPlay() && !app.showingLibrary();
        assert !app.key(new KeyEvent(257,0,2));
        assert !app.key(new KeyEvent(256,0,0));
        System.out.println("Steamine OK");
    }

    private static void checkCatalog(App app) {
        var enter=new KeyEvent(257,0,0);
        var escape=new KeyEvent(256,0,0);
        assert !app.type("unfocused");
        app.click(90,65);
        assert app.type("  ШАХТА  ") && app.matches();
        assert app.key(enter) && app.showingDetails() && !app.inLibrary();
        assert app.key(escape) && !app.showingDetails();
        app.click(233,66);
        app.click(90,65);
        app.type("Deep DIG🚀");
        assert !app.matches();
        app.key(new KeyEvent(259,0,0));
        assert app.matches();
        app.type("xyz");
        app.click(250,150);
        assert app.matches() && !app.inLibrary();
        app.click(320,69);
        assert !app.matches();
        app.click(380,92);
        assert !app.favorite();
        app.click(265,65);
        app.click(380,92);
        app.click(320,69);
        assert app.matches() && app.favorite();
        app.click(120,116);
        assert app.showingDetails();
        app.click(380,92);
        assert !app.showingDetails() && !app.matches();
        app.click(265,65);
        app.click(120,116);
        app.click(310,69);
        assert app.showingStats();
        app.click(180,36);
        assert !app.inLibrary() && !app.favorite();
        System.out.println("Search, details, favorites and empty results OK");
    }
}
