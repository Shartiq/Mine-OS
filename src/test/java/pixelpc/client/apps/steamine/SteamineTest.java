package pixelpc.client.apps.steamine;

import net.minecraft.client.input.KeyEvent;

public final class SteamineTest {
    private static void login(App app,boolean register,String pin) throws Exception {
        if (register) app.click(72,166);
        app.click(192,74);
        app.type("Marmello");
        app.click(192,105);
        app.type(pin);
        if (register) {
            app.click(192,140);
            app.type(pin);
        }
        app.click(222,170);
        long until=System.nanoTime()+10_000_000_000L;
        while (!app.signedIn() && System.nanoTime()<until) {
            app.tick(true);
            Thread.sleep(5);
        }
        assert app.signedIn();
    }

    // Every key the Steamine code asks for must exist in all three languages.
    private static void checkTranslations() throws Exception {
        var keys=new java.util.TreeSet<String>();
        var dir=java.nio.file.Path.of("src/main/java/pixelpc/client/apps/steamine");
        var call=java.util.regex.Pattern.compile("(?:label|note)\\(\"([A-Za-z0-9]+)\"");
        var literal=java.util.regex.Pattern.compile("\"((?:frame|bg|theme|edit|tag|feat|req|score|menu|review)[A-Z][A-Za-z]*|pointsShop|genre)\"");
        try (var files=java.nio.file.Files.list(dir)) {
            for (var file:files.toList()) {
                String code=java.nio.file.Files.readString(file);
                var m=call.matcher(code);
                while (m.find()) if (!m.group(1).isEmpty()) keys.add(m.group(1));
                m=literal.matcher(code);
                while (m.find()) keys.add(m.group(1));
            }
        }
        for (String section:new String[]{"editBasic","editAvatar","editFrame","editBackground","editTheme","editBadge","pointsShop"})
            keys.add(section+"Hint");
        for (var medal:pixelpc.client.apps.mine.MineStats.Medal.values()) keys.add(medal.key);
        keys.remove("");
        for (String lang:new String[]{"ru_ru","en_us","uk_ua"}) {
            String json=java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/assets/pixelpc/lang/"+lang+".json"));
            for (String key:keys) if (!json.contains("\"gui.pixelpc.steamine."+key+"\":"))
                throw new AssertionError("Missing "+lang+" translation: "+key);
        }
        System.out.println("Translations OK ("+keys.size()+" keys)");
    }

    public static void main(String[] args) throws Exception {
        checkTranslations();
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

    private static void checkMineID(java.nio.file.Path root,java.util.UUID device) throws Exception {
        var token=java.util.UUID.randomUUID();
        var requests=new java.util.ArrayList<String>();
        var app=new App(root,device);
        app.bindLibrary(token,requests::add);
        login(app,false,"314159");
        assert !app.inLibrary() && !app.canPlay();
        app.libraryReply("old","v1 500 1");
        assert !app.inLibrary();
        app.libraryReply(token.toString(),"v1 125 0");
        assert app.profile().wallet()==125 && !app.profile().card().owns();
        app.click(330,185);
        app.click(250,135);
        assert requests.equals(java.util.List.of("mine")) && !app.canPlay();
        app.libraryReply(token.toString(),"error");
        assert !app.canPlay();
        app.click(250,208);
        assert requests.equals(java.util.List.of("mine","sync"));
        app.libraryReply(token.toString(),"v1 125 0");
        app.click(330,185);
        app.click(250,135);
        app.libraryReply(token.toString(),"v1 125 1");
        assert app.canPlay() && app.showingLibrary() && app.profile().card().owns();
        var pc=new App(root,java.util.UUID.randomUUID());
        pc.bindLibrary(token,requests::add);
        pc.libraryReply(token.toString(),"v1 125 1");
        login(pc,false,"314159");
        assert pc.inLibrary() && !pc.canPlay();
        assert Profile.access(root,device,"Marmello","314159",false).wallet()==0;
        System.out.println("MineID session, delayed confirmation, retry and second PC passed");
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
        app.click(330,185);
        assert !app.inLibrary();
        app.click(150,135);
        assert !app.inLibrary();
        app.click(330,185);
        app.click(250,135);
        assert app.inLibrary() && app.showingLibrary() && !app.canPlay();
        app.click(150,136);
        assert app.downloading();
        app.click(150,136);
        assert !app.downloading() && !app.canPlay();
        app.click(150,136);
        for(int i=0;i<99;i++) app.tick(false);
        assert !app.canPlay();
        app.tick(false);
        assert app.canPlay();
        checkMineID(root,first);
        app.click(395,135);
        assert app.favorite();
        app.close();
        app.open();
        assert app.signedIn() && app.canPlay() && app.favorite();
        app.click(350,32);
        assert app.menuOpen();
        app.click(340,App.menuRow(4).top()+5);
        assert !app.signedIn() && !app.canPlay();
        var pc2=new App(root,second);
        login(pc2,false,"314159");
        assert pc2.inLibrary() && pc2.favorite() && !pc2.canPlay();
        pc2.click(100,30);
        pc2.click(150,136);
        for(int i=0;i<100;i++) pc2.tick(true);
        assert pc2.canPlay();
        var other=Profile.access(root,first,"Someone","123456",true);
        assert !other.owns() && !other.installed() && !other.favorite();
        login(app,false,"314159");
        assert app.canPlay();
        app.click(100,30);
        System.out.println("Account, purchase, device install, cancellation and logout OK");
        int[] launches={0}, reads={0};
        app.bindMine(()->launches[0]++,()->{ reads[0]++; return null; },()->true);
        app.click(150,136);
        assert launches[0]==1;
        app.click(240,30);
        assert app.showingStats() && reads[0]==1;
        for(int i=0;i<20;i++) app.tick(false);
        assert reads[0]==1;
        for(int i=0;i<20;i++) app.tick(true);
        assert reads[0]==2;
        app.key(new KeyEvent(257,0,0));
        assert reads[0]==3;
        app.bindMine(()->launches[0]++,()->new pixelpc.client.apps.mine.MineStats(12,30,1,0),()->false);
        app.key(new KeyEvent(257,0,0));
        var shown=app.layout(app.profile().card(),true,0);
        assert shown.stats()>0 && shown.action()==null;
        app.click(150,136);
        assert launches[0]==1 && app.showingStats();
        app.key(new KeyEvent(263,0,0));
        assert app.showingCommunity();
        app.key(new KeyEvent(263,0,0));
        assert app.showingLibrary() && app.inLibrary();
        app.key(new KeyEvent(257,0,0));
        assert launches[0]==2;
        app.close();
        app.open();
        assert app.canPlay() && !app.showingLibrary();
        assert !app.key(new KeyEvent(257,0,2));
        assert !app.key(new KeyEvent(256,0,0));
        checkProfile(root,app);
        checkStorePages(root,app);
        System.out.println("Steamine OK");
    }

    private static void checkCatalog(App app) {
        var enter=new KeyEvent(257,0,0);
        var escape=new KeyEvent(256,0,0);
        assert !app.type("unfocused");
        app.click(240,54);
        assert app.type("  ШАХТА  ") && app.matches();
        assert app.key(enter) && app.showingDetails() && !app.inLibrary();
        assert app.key(escape) && !app.showingDetails();
        app.click(290,54);
        app.click(240,54);
        app.type("Deep DIG🚀");
        assert !app.matches();
        app.key(new KeyEvent(259,0,0));
        assert app.matches();
        app.type("xyz");
        app.click(210,140);
        assert app.matches() && !app.inLibrary();
        app.click(370,54);
        assert !app.matches();
        app.click(300,100);
        assert !app.favorite() && !app.showingDetails();
        app.click(40,54);
        app.click(100,120);
        assert app.showingDetails();
        gameClick(app,50,GamePage.STAR);
        assert app.favorite();
        app.game.scroll.offset=0;
        app.click(30,53);
        assert !app.showingDetails();
        app.click(370,54);
        assert app.matches() && app.favorite();
        app.click(100,120);
        assert app.showingDetails();
        gameClick(app,50,GamePage.STAR);
        assert !app.showingDetails() && !app.matches();
        app.click(40,54);
        app.click(100,120);
        gameClick(app,150,GamePage.MEDALS);
        assert app.showingStats();
        app.click(40,30);
        assert !app.inLibrary() && !app.favorite();
        System.out.println("Search, details, favorites and empty results OK");
    }

    private static void checkProfile(java.nio.file.Path root,App app) throws Exception {
        var enter=new KeyEvent(257,0,0);
        app.click(240,30);
        assert app.showingStats();
        app.click(300,88);
        Editor editor=app.editor();
        assert editor!=null && editor.section==Editor.BASIC;
        app.click(200,120);
        app.key(new KeyEvent(259,0,0));
        assert app.type("o 🚀") && editor.nick.equals("Marmello 🚀");
        app.click(200,150);
        app.type("Копаю руду");
        app.key(enter);
        assert app.profile().card().nick().equals("Marmello 🚀") && app.profile().card().about().equals("Копаю руду");
        app.click(60,110);
        app.click(218,168);
        assert editor.face==3;
        app.click(60,122);
        app.click(340,130);
        assert editor.section==Editor.SHOP && editor.frame==0;
        int before=app.profile().points(0);
        assert before==100;
        app.click(150,120);
        assert !app.profile().owns(Looks.frame(2)) && editor.failed;
        app.profile().addPlay(1200L*60);
        assert app.profile().points(0)==400;
        app.click(150,120);
        assert app.profile().owns(Looks.frame(2)) && app.profile().points(0)==100;
        app.click(150,120);
        assert editor.section==Editor.FRAME && editor.frame==2;
        app.click(60,146);
        app.click(330,120);
        assert editor.theme==1;
        app.click(60,134);
        app.click(200,170);
        assert editor.section==Editor.SHOP && editor.bg==0;
        app.click(60,146);
        app.click(290,190);
        assert app.editor()==null;
        var card=app.profile().card();
        assert card.face()==0 && card.frame()==0 && card.theme()==0;
        app.click(300,88);
        app.click(60,110);
        app.click(218,168);
        app.click(60,122);
        app.click(340,130);
        app.click(60,146);
        app.click(330,120);
        app.click(360,190);
        card=app.profile().card();
        assert card.face()==3 && card.frame()==2 && card.theme()==1 && card.inventory().size()==3;
        try {
            app.profile().customize(new Profile.Look("x","","",0,3,0,"",0,-1));
            throw new AssertionError("Unowned frame");
        } catch (IllegalStateException expected) {}
        app.click(240,30);
        app.key(new KeyEvent(256,0,0));
        assert app.editor()==null && app.showingStats();
        var page=app.pageScroll();
        var mine=app.layout(app.profile().card(),true,app.players().size()-1);
        page.content=2000;
        page.offset=mine.comment().top()-100;
        app.click(100,mine.comment().top()+5-page.offset);
        app.type("Привет всем!");
        app.key(enter);
        assert app.comments().size()==1 && app.comments().get(0).text().equals("Привет всем!");
        page.offset=Math.max(0,app.layout(app.profile().card(),true,1).friends()-60);
        var friendRow=App.friend(app.layout(app.profile().card(),true,1),0);
        app.click(300,friendRow.top()+5-page.offset);
        assert app.viewing()!=null && app.viewing().name().equals("Someone") && page.offset==0;
        app.click(190,30);
        assert app.showingCommunity();
        app.click(300,78);
        assert app.viewing()!=null && app.viewing().name().equals("Someone");
        var theirs0=app.layout(app.viewing(),false,1);
        page.content=2000;
        page.offset=theirs0.comment().top()-100;
        app.click(100,theirs0.comment().top()+5-page.offset);
        app.type("Hello");
        app.click(220,theirs0.post().top()+5-page.offset);
        var theirs=Profile.comments(root,"Someone");
        assert theirs.size()==1 && theirs.get(0).author().equals("Marmello");
        page.offset=0;
        app.click(300,88);
        assert app.showingCommunity() && app.viewing()==null;
        assert !Profile.comment(root,"nobody","Marmello","hi");
        long played=app.playTicks();
        app.bindMine(()->{},()->null,()->true);
        for(int i=0;i<1300;i++) app.tick(false);
        assert app.playTicks()==played+1300;
        app.close();
        assert app.profile().play()==played+1300;
        var view=new Ui.Box(0,100,10,200);
        var scroll=new Ui.Scroll();
        assert !scroll.wheel(view,-1);
        scroll.content=260;
        assert scroll.wheel(view,-5) && scroll.offset==80 && scroll.page(150)==230;
        scroll.wheel(view,-50);
        assert scroll.offset==160;
        scroll.wheel(view,50);
        assert scroll.offset==0;
        System.out.println("Profile editor, points shop, comments, community, scrolling and play time OK");
    }

    // Clicks a game page box after scrolling it into view.
    private static void gameClick(App app,int x,Ui.Box box) {
        app.game.scroll.content=4000;
        app.game.scroll.offset=Math.max(0,box.top()-120);
        app.click(x,box.top()+5-app.game.scroll.offset);
    }

    private static void checkStorePages(java.nio.file.Path root,App app) throws Exception {
        assert app.profile().wallet()==0 && app.profile().lastLaunch()>0;
        assert Ui.amount(1234).equals("12,34") && Ui.amount(5).equals("0,05") && Ui.amount(-250).equals("-2,50");
        // Account menu.
        app.click(350,32);
        assert app.menuOpen();
        app.click(340,App.menuRow(0).top()+5);
        assert !app.menuOpen() && app.showingStats();
        app.click(350,32);
        app.key(new KeyEvent(256,0,0));
        assert !app.menuOpen();
        // Reviews on the game page.
        app.click(40,30);
        app.click(100,120);
        assert app.showingDetails() && app.game.canReview() && app.game.reviews.isEmpty();
        gameClick(app,350,GamePage.POST);
        assert app.game.message.equals("reviewVote");
        gameClick(app,100,GamePage.REVIEW);
        assert app.game.writing && app.type("Отличная игра");
        gameClick(app,50,GamePage.UP);
        gameClick(app,350,GamePage.POST);
        assert app.game.reviews.size()==1 && app.game.reviews.get(0).positive();
        assert app.game.summaryKey().equals("scoreVeryPositive");
        gameClick(app,100,GamePage.REVIEW);
        app.type("Передумал");
        gameClick(app,150,GamePage.DOWN);
        app.key(new KeyEvent(257,0,0));
        var reviews=Profile.reviews(root,"mine");
        assert reviews.size()==1 && !reviews.get(0).positive() && reviews.get(0).text().equals("Передумал");
        var someone=Profile.access(root,java.util.UUID.randomUUID(),"Someone","123456",false);
        assert someone!=null && !someone.review(root,"mine",true,"Нет игры");
        // Profile sub-pages: games and inventory.
        app.click(240,30);
        var card=app.profile().card();
        var layout=app.layout(card,true,app.players().size()-1);
        var page=app.pageScroll();
        page.content=2000;
        page.offset=Math.max(0,layout.games().top()-100);
        app.click(300,layout.games().top()+5-page.offset);
        assert app.sub()!=null && app.sub().page==ProfilePages.GAMES;
        app.key(new KeyEvent(256,0,0));
        assert app.sub()==null;
        page.content=2000;
        page.offset=Math.max(0,layout.thumbs()-100);
        app.click(App.thumb(layout,0).left()+5,layout.thumbs()+5-page.offset);
        assert app.sub()!=null && app.sub().page==ProfilePages.INVENTORY && app.sub().selected==0;
        var first=card.inventory().get(0);
        assert first.kind()==Looks.Kind.FRAME && card.frame()!=first.index();
        app.click(260,ProfilePages.EQUIP.top()+5);
        assert app.profile().card().frame()==first.index();
        app.click(100,ProfilePages.BACK.top()+5);
        assert app.sub()==null && app.showingStats();
        System.out.println("Wallet, account menu, reviews, games and inventory pages OK");
    }
}
