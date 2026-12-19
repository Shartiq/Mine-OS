package pixelpc.client.apps.steamine;

import pixelpc.steamine.Items;
import pixelpc.steamine.Profile;
import pixelpc.steamine.Wire;

import net.minecraft.client.input.KeyEvent;

public final class SteamineTest {
    private static void login(App app,boolean register,String pin) throws Exception { login(app,"Marmello",register,pin); }

    private static void login(App app,String name,boolean register,String pin) throws Exception {
        if (register) app.click(72,166);
        app.click(192,74);
        app.type(name);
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
            checkBank();
        } finally {
            try(var files=java.nio.file.Files.list(root)) {
                for(var file:files.toList()) java.nio.file.Files.delete(file);
            }
            java.nio.file.Files.delete(root);
        }
    }

    // With MineBank attached, Steamine shows and spends the MineID wallet instead of its own.
    private static void checkBank() throws Exception {
        var root=java.nio.file.Files.createTempDirectory("steamine-bank");
        try {
            App a=new App(root,java.util.UUID.randomUUID());
            var service=Hub.LOCAL.get(root.toAbsolutePath());
            var account=java.util.UUID.randomUUID();
            var balances=new java.util.HashMap<java.util.UUID,Long>(java.util.Map.of(account,0L));
            var deferred=new java.util.concurrent.CompletableFuture<Long>();
            var buyer=java.util.UUID.randomUUID();
            int[] charges={0};
            service.bank(new pixelpc.steamine.Service.Wallet() {
                long mainFunds=1000, revision, coinRevision;
                public java.util.concurrent.CompletableFuture<pixelpc.Bimine.Funding> coinFund(
                        java.util.UUID id,int coin,long amount,long rev,long key) {
                    assert id.equals(account);
                    if (amount!=0) {
                        assert coin==1 && rev==coinRevision && key==179000 && amount==125;
                        coinRevision++;
                        balances.merge(id,amount,Long::sum);
                    }
                    return java.util.concurrent.CompletableFuture.completedFuture(new pixelpc.Bimine.Funding(
                        amount==0?"sync":"ok",coinRevision,balances.get(id),
                        new long[]{10000,179000,350000,1800000,50000000},new long[]{0,1000,0,0,0}));
                }
                public java.util.UUID account(java.util.UUID player) { return account; }
                public java.util.concurrent.CompletableFuture<pixelpc.steamine.Service.Funding> fund(java.util.UUID id,long amount,long rev) {
                    if (amount>0) {
                        assert rev==revision && mainFunds>=amount;
                        revision++;
                        mainFunds-=amount;
                        balances.merge(id,amount,Long::sum);
                    }
                    return java.util.concurrent.CompletableFuture.completedFuture(
                        new pixelpc.steamine.Service.Funding(mainFunds,balances.get(id),revision,amount==0?"":"funded"));
                }
                public java.util.concurrent.CompletableFuture<Long> pay(java.util.UUID id,long delta) {
                    long next=balances.getOrDefault(id,0L)+delta;
                    if (next<0) return java.util.concurrent.CompletableFuture.completedFuture(-1L);
                    balances.put(id,next);
                    if (delta==-1000) { charges[0]++; return deferred; }
                    return java.util.concurrent.CompletableFuture.completedFuture(next);
                }
            });
            login(a,"Banker",true,"123456");
            assert a.profile().wallet()==0;
            assert FundingDialog.parse("2,35")==235 && FundingDialog.parse("2.354")==0;
            a.click(340,30);
            a.click(300,App.menuRow(2).top()+4);
            assert a.funding!=null;
            a.type("7,00");
            a.click(240,165);
            assert balances.get(account)==0;
            a.click(240,165);
            assert a.profile().wallet()==700;
            a.click(120,165);
            assert a.funding==null;
            a.send("purchase",Wire.msg().put("game","snake"));
            assert a.profile().owns("snake") && a.profile().wallet()==200 && balances.get(account)==200;
            a.send("purchase",Wire.msg().put("game","blaster"));
            assert !a.profile().owns("blaster") && a.profile().wallet()==200;
            a.click(340,30);
            a.click(300,App.menuRow(2).top()+4);
            a.click(250,55);
            a.click(151,70);
            a.type("1,25");
            a.click(240,165);
            assert a.profile().wallet()==200;
            a.click(240,165);
            assert a.profile().wallet()==325;
            a.click(240,165);
            assert balances.get(account)==325;
            a.click(120,165);
            // A credit to the Steamine wallet is visible on refresh.
            balances.put(account,5000L);
            a.send("me",Wire.msg());
            assert a.profile().wallet()==5000;
            a.click(40,30);
            a.click(119,53);
            assert a.filtered().size()==1 && a.featuredEntry()==Catalog.STUDIO;
            a.send("purchase",Wire.msg().put("game","minestudio"));
            assert !a.profile().owns("minestudio") && balances.get(account)==5000;
            balances.put(account,155000L);
            a.send("me",Wire.msg());
            a.click(330,185);
            a.click(250,135);
            assert a.owns(Catalog.STUDIO) && !a.canPlay("minestudio") && balances.get(account)==5000;
            int[] started={0};
            a.bindGame("minestudio",()->started[0]++,()->"");
            a.click(150,136);
            for (int i=0;i<200;i++) a.tick(true);
            assert a.canPlay("minestudio");
            a.click(150,136);
            assert started[0]==1;
            System.out.println("Steamine MineStudio store, purchase, install and launch OK");
            var remote=new pixelpc.steamine.Service.Client() {
                public java.util.UUID player() { return buyer; }
                public java.util.UUID device() { return buyer; }
                public void send(String op,Wire.Msg msg) {}
            };
            service.handle(remote,"login",Wire.msg().put("name","Banker").put("pin","123456"));
            service.handle(remote,"purchase",Wire.msg().put("game","blaster"));
            service.leave(buyer);
            a.send("purchase",Wire.msg().put("game","blaster"));
            assert charges[0]==1 && balances.get(account)==4000 && !a.profile().owns("blaster");
            deferred.complete(4000L);
            a.send("purchase",Wire.msg().put("game","blaster"));
            assert charges[0]==1 && a.profile().wallet()==4000;
            assert Profile.access(root,"Banker","123456",false).owns("blaster");
            // The Steamine account's own wallet is untouched.
            assert pixelpc.steamine.Profile.access(root,"Banker","123456",false).wallet()==Profile.START_WALLET;
            System.out.println("Separate Steamine wallet, top-up confirmation and purchases OK");
        } finally {
            try (var files=java.nio.file.Files.walk(root)) {
                for (var f:files.sorted(java.util.Comparator.reverseOrder()).toList()) java.nio.file.Files.delete(f);
            }
        }
    }

    private static void checkAccounts(java.nio.file.Path root) throws Exception {
        var first=java.util.UUID.randomUUID();
        var second=java.util.UUID.randomUUID();
        App app=new App(root,first);
        assert !app.signedIn() && !app.canPlay();
        login(app,true,"314159");
        assert !app.inLibrary() && !app.canPlay();
        assert Profile.access(root,"marmello","111111",false)==null;
        assert Profile.access(root,"../escape","314159",true)==null;
        try {
            Profile.access(root,"MARMELLO","123456",true);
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
        var fastInstall=new pixelpc.PcSpecs(3,64,16,pixelpc.Medium.ssd_1024);
        app.hardware(pixelpc.PcSpecs.retro(null));
        app.click(150,136);
        assert !app.downloading() && app.error.equals("incompatible");
        assert !app.missing(Catalog.MINE).isEmpty() && app.missing(Catalog.SNAKE).isEmpty();
        app.hardware(fastInstall);
        assert app.missing(Catalog.BLASTER).isEmpty();
        app.click(150,136);
        for(int i=1;i<fastInstall.installTicks();i++) app.tick(false);
        assert !app.canPlay();
        app.tick(false);
        assert app.canPlay();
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
        var other=Profile.access(root,"Someone","123456",true);
        assert !other.owns() && !other.installed(first) && !other.favorite();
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
        checkSocial(root,app);
        checkGames(app);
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
        assert !app.profile().owns(Items.frame(2)) && editor.failed;
        app.send("play",Wire.msg().put("ticks",1200L*60));
        assert app.profile().points(0)==400;
        app.click(150,120);
        assert app.profile().owns(Items.frame(2)) && app.profile().points(0)==100;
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
        app.send("customize",Editor.look("x","","",0,3,0,"",0,-1));
        assert app.profile().card().frame()==2 && app.editor().failed && app.editor().message.equals("denied");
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
        // Find the other player in the community and open the profile.
        app.click(170,30);
        assert app.showingCommunity();
        tabClick(app,CommunityPage.FIND);
        assert app.community.view==CommunityPage.FIND && app.players().size()==2;
        var someoneRow=CommunityPage.playerRow(app.community.found().indexOf(app.players().stream().filter(c->c.name().equals("Someone")).findFirst().orElseThrow()),null,"");
        app.community.scroll.content=1000;
        app.community.scroll.offset=Math.max(0,someoneRow.box().top()-120);
        app.click(150,someoneRow.box().top()+5-app.community.scroll.offset);
        assert app.viewing()!=null && app.viewing().name().equals("Someone") && page.offset==0;
        var theirs0=app.layout(app.viewing(),false,1);
        page.content=2000;
        page.offset=theirs0.comment().top()-100;
        app.click(100,theirs0.comment().top()+5-page.offset);
        app.type("Hello");
        app.click(220,theirs0.post().top()+5-page.offset);
        var theirs=Profile.comments(root,"Someone");
        assert theirs.size()==1 && theirs.get(0).author().equals("Marmello");
        page.offset=0;
        // The header button on another profile sends a friend request.
        app.click(300,88);
        assert app.friendState("Someone").equals("sent");
        app.key(new KeyEvent(256,0,0));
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
        assert app.profile().wallet()==Profile.START_WALLET && app.profile().lastLaunch()>0;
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
        var someone=Profile.access(root,"Someone","123456",false);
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
        assert first.kind()==Items.Kind.FRAME && card.frame()!=first.index();
        app.click(260,ProfilePages.EQUIP.top()+5);
        assert app.profile().card().frame()==first.index();
        app.click(100,ProfilePages.BACK.top()+5);
        assert app.sub()==null && app.showingStats();
        System.out.println("Wallet, account menu, reviews, games and inventory pages OK");
    }

    // Two players on one server: friends, chat, shared comments and reviews, the market.
    private static void checkSocial(java.nio.file.Path root,App a) throws Exception {
        var enter=new KeyEvent(257,0,0);
        App b=new App(root,java.util.UUID.randomUUID());
        login(b,"Someone",false,"123456");
        // Marmello's comment on Someone's profile is visible to Someone.
        b.click(240,30);
        assert b.comments().stream().anyMatch(c->c.author().equals("Marmello") && c.text().equals("Hello"));
        // The friend request sent earlier arrives; Someone accepts it.
        b.click(170,30);
        assert b.showingCommunity() && b.community.view==CommunityPage.FRIENDS;
        assert b.friendState("Marmello").equals("received");
        tabClick(b,CommunityPage.INVITES);
        var request=b.community.friendRows().stream().filter(r->r.card()!=null).findFirst().orElseThrow();
        b.click(request.first().left()+5,request.first().top()+5);
        assert b.friendState("Marmello").equals("friend") && a.friendState("Someone").equals("friend");
        assert a.online("Someone") && b.online("Marmello");
        // Achievements of Marmello's local Deep Dig save are visible on the profile for Someone.
        var marmello=b.players().stream().filter(c->c.name().equals("Marmello")).findFirst().orElseThrow();
        b.openProfile(marmello);
        assert b.viewing()!=null && b.viewing().earned(0) && b.viewing().level()==1;
        b.click(170,30);
        // Chat: Marmello writes, Someone sees an unread message, then reads it.
        a.click(170,30);
        tabClick(a,CommunityPage.CHAT);
        assert a.showingChat() && a.community.chatFriends().size()==1;
        a.click(CommunityPage.chatFriend(0).left()+5,CommunityPage.chatFriend(0).top()+5);
        assert a.chat.with.equals("Someone");
        assert a.type("Привет!");
        a.key(enter);
        assert a.chat.lines.size()==1 && b.chat.unreadTotal()==1;
        b.click(170,30);
        tabClick(b,CommunityPage.CHAT);
        assert b.chat.with.isEmpty() || b.chat.with.equals("Marmello");
        if (b.chat.with.isEmpty()) b.click(CommunityPage.chatFriend(0).left()+5,CommunityPage.chatFriend(0).top()+5);
        assert b.chat.lines.size()==1 && b.chat.lines.get(0).author().equals("Marmello") && b.chat.unreadTotal()==0;
        b.type("И тебе");
        b.click(CommunityPage.CHAT_SEND.left()+5,CommunityPage.CHAT_SEND.top()+5);
        assert a.chat.lines.size()==2;
        // Someone sees Marmello's review of Deep Dig.
        b.click(40,30);
        b.click(100,120);
        assert b.game.reviews.size()==1 && b.game.reviews.get(0).author().equals("Marmello") && !b.game.canReview();
        // Market: Marmello sells the Fire frame for 10 Ɛ, Someone buys it.
        a.click(170,30);
        tabClick(a,CommunityPage.MARKET);
        assert a.showingMarket() && a.market.listings.isEmpty();
        var sellable=a.market.sellable();
        int fire=sellable.indexOf(Items.frame(2));
        assert fire>=0;
        a.click(CommunityPage.sellChip(fire).left()+5,CommunityPage.sellChip(fire).top()+5);
        assert a.type("10");
        a.key(enter);
        assert a.market.listings.size()==1 && !a.profile().owns(Items.frame(2)) && a.market.message.equals("listed");
        long walletA=a.profile().wallet(), walletB=b.profile().wallet();
        b.click(170,30);
        tabClick(b,CommunityPage.MARKET);
        assert b.market.listings.size()==1;
        b.click(CommunityPage.listingButton(0).left()+5,CommunityPage.listingButton(0).top()+5);
        assert b.profile().owns(Items.frame(2)) && b.profile().wallet()==walletB-1000;
        assert a.profile().wallet()==walletA+1000 && b.market.listings.isEmpty();
        // Listing and taking back an item; a price above the balance is refused.
        a.send("buy",Wire.msg().put("item","frame3").put("medals",6));
        assert a.profile().owns(Items.frame(3));
        tabClick(a,CommunityPage.MARKET);
        int emerald=a.market.sellable().indexOf(Items.frame(3));
        assert emerald>=0;
        a.click(CommunityPage.sellChip(emerald).left()+5,CommunityPage.sellChip(emerald).top()+5);
        a.type("999999");
        a.click(CommunityPage.LIST.left()+5,CommunityPage.LIST.top()+5);
        assert !a.profile().owns(Items.frame(3)) && a.market.listings.size()==1;
        tabClick(b,CommunityPage.MARKET);
        b.click(CommunityPage.listingButton(0).left()+5,CommunityPage.listingButton(0).top()+5);
        assert b.market.message.equals("noMoney") && !b.profile().owns(Items.frame(3));
        tabClick(a,CommunityPage.MARKET);
        a.click(CommunityPage.listingButton(0).left()+5,CommunityPage.listingButton(0).top()+5);
        assert a.profile().owns(Items.frame(3)) && a.market.listings.isEmpty();
        // Free starter items cannot be sold.
        a.send("sell",Wire.msg().put("item","frame1").put("price",100));
        assert a.market.listings.isEmpty();
        checkFriendsPanel(root,a,b);
        System.out.println("Friends, chat, shared comments and reviews, market OK");
    }

    private static void tabClick(App app,int view) {
        app.click(CommunityPage.tab(view).left()+5,CommunityPage.tab(view).top()+5);
    }

    private static void at(App app,Ui.Box box) { app.click(box.left()+2,box.top()+2); }

    // The "Friends & chat" window, its context menu, friend codes, favorites, blocking,
    // last-seen times and the header dropdowns.
    private static void checkFriendsPanel(java.nio.file.Path root,App a,App b) throws Exception {
        a.click(40,30);
        a.click(380,205);
        assert a.panel.open;
        var rows=a.panel.rows();
        var someone=rows.stream().filter(r->r.friend()!=null).findFirst().orElseThrow();
        assert someone.friend().card().name().equals("Someone") && someone.friend().online();
        // Context menu: send a message opens the chat window with a tab.
        a.click(300,someone.box().top()+5);
        assert a.panel.menu!=null;
        at(a,a.panel.menu.row(FriendsPanel.MESSAGE));
        assert !a.panel.open && a.showingChat() && a.chat.with.equals("Someone") && a.chat.tabs.size()==1;
        // Favorites through the Manage submenu.
        a.click(380,205);
        a.click(300,a.panel.rows().stream().filter(r->r.friend()!=null).findFirst().orElseThrow().box().top()+5);
        at(a,a.panel.menu.row(FriendsPanel.MANAGE));
        assert a.panel.sub==FriendsPanel.MANAGE;
        at(a,a.panel.menu.subRow(FriendsPanel.MANAGE,0));
        assert a.friendList.get(0).fav() && a.panel.rows().get(0).header().startsWith("favoritesGroup");
        // Common games opens the friend's games page.
        a.click(300,a.panel.rows().stream().filter(r->r.friend()!=null).findFirst().orElseThrow().box().top()+5);
        at(a,a.panel.menu.row(FriendsPanel.COMMON));
        assert a.viewing()!=null && a.viewing().name().equals("Someone") && a.sub()!=null && a.sub().page==ProfilePages.GAMES;
        // Search in the panel.
        a.click(380,205);
        at(a,FriendsPanel.SEARCH_BTN);
        assert a.panel.searching && a.type("zzz");
        assert a.panel.rows().stream().noneMatch(r->r.friend()!=null);
        a.key(new KeyEvent(256,0,0));
        assert a.panel.query.isEmpty() && a.panel.open;
        a.key(new KeyEvent(256,0,0));
        assert !a.panel.open;
        // Last seen: Someone signs off, Marmello sees the time.
        b.click(350,32);
        b.click(340,App.menuRow(4).top()+5);
        assert !b.signedIn();
        var off=a.friendList.stream().filter(f->f.card().name().equals("Someone")).findFirst().orElseThrow();
        assert !off.online() && off.seen()>0;
        login(b,"Someone",false,"123456");
        assert a.online("Someone");
        // Friend codes: Marmello removes Someone, then adds him back by code.
        a.send("friend",Wire.msg().put("name","Someone").put("action","remove"));
        assert a.friendState("Someone").isEmpty();
        a.click(170,30);
        tabClick(a,CommunityPage.FIND);
        at(a,CommunityPage.CODE);
        a.type("1");
        a.key(new KeyEvent(257,0,0));
        assert a.community.codeMessage.equals("noCode");
        at(a,CommunityPage.CODE);
        a.key(new KeyEvent(259,0,0));
        a.type(String.valueOf(Profile.friendCode("Someone")));
        at(a,CommunityPage.SEND_CODE);
        assert a.community.codeMessage.equals("codeSent") && a.friendState("Someone").equals("sent");
        assert b.friendState("Marmello").equals("received");
        // Invites in the panel: Someone declines all.
        b.click(380,205);
        at(b,FriendsPanel.INVITES_BTN);
        assert b.panel.invites && b.panel.received().size()==1;
        b.click(300,b.panel.declineAll().top()+5);
        assert b.friendState("Marmello").isEmpty() && a.friendState("Someone").isEmpty();
        // Blocking: Someone blocks Marmello, Marmello cannot send a request.
        b.send("friend",Wire.msg().put("name","Marmello").put("action","block"));
        assert b.friendState("Marmello").equals("blocked");
        a.click(170,30);
        tabClick(a,CommunityPage.FIND);
        a.community.code=String.valueOf(Profile.friendCode("Someone"));
        a.community.sendCode();
        assert a.community.codeMessage.equals("blockedBy") && a.friendState("Someone").isEmpty();
        b.click(170,30);
        tabClick(b,CommunityPage.BLOCKED);
        var blocked=b.community.friendRows().stream().filter(r->r.card()!=null).findFirst().orElseThrow();
        at(b,blocked.second());
        assert b.friendState("Marmello").isEmpty();
        // Restore the friendship for later checks.
        a.send("friend",Wire.msg().put("name","Someone").put("action","add"));
        b.send("friend",Wire.msg().put("name","Marmello").put("action","accept"));
        assert a.friendState("Someone").equals("friend");
        // Header dropdowns.
        a.hover(80,30);
        assert a.hoverTab==App.LIBRARY_TAB;
        a.hover(80,45);
        assert a.hoverTab==App.LIBRARY_TAB;
        a.hover(150,30);
        at(a,App.dropRow(App.COMMUNITY_TAB,3));
        assert a.showingCommunity() && a.community.view==CommunityPage.MARKET;
        a.hover(150,30);
        at(a,App.dropRow(App.COMMUNITY_TAB,1));
        assert a.showingCommunity() && "dropDiscussions".equals(a.soon);
        a.key(new KeyEvent(256,0,0));
        assert a.soon==null;
        a.hover(220,30);
        at(a,App.dropRow(App.PROFILE_TAB,6));
        assert a.sub()!=null && a.sub().page==ProfilePages.INVENTORY && a.viewing()==null;
        a.hover(80,30);
        at(a,App.dropRow(App.LIBRARY_TAB,2));
        assert a.downloads && a.showingLibrary();
        a.hover(20,30);
        at(a,App.dropRow(App.STORE_TAB,2));
        assert !a.downloads;
        // Notifications: an accepted invite and a pending one, the bell dropdown and the full page.
        a.send("friend",Wire.msg().put("name","Someone").put("action","remove"));
        a.send("friend",Wire.msg().put("name","Someone").put("action","add"));
        b.send("friend",Wire.msg().put("name","Marmello").put("action","accept"));
        assert a.notes.history.get(0).key().equals("noteAccepted") && a.notes.badge()>=1;
        at(a,Notifications.BELL);
        assert a.notes.open && a.notes.badge()==0;
        at(a,Notifications.SHOW_ALL);
        assert a.notes.page && !a.notes.open;
        at(a,Notifications.pageRow(0));
        assert a.showingCommunity() && a.community.view==CommunityPage.FRIENDS;
        // Friends page tiles open profiles.
        var tile=a.community.friendTiles().stream().filter(t->t.friend()!=null).findFirst().orElseThrow();
        at(a,tile.box());
        assert a.viewing()!=null && a.viewing().name().equals("Someone");
        a.hover(300,150);
        assert a.hoverTab<0;
        a.click(40,30);
        System.out.println("Friends window, menu, codes, favorites, blocking, last seen and dropdowns OK");
    }

    // Buying a paid game from the store capsule, installing and launching it.
    private static void checkGames(App a) throws Exception {
        a.click(40,30);
        assert a.filtered().size()==3 && a.featuredEntry()==Catalog.MINE;
        a.click(244,135);
        assert a.featuredEntry()==Catalog.SNAKE;
        long wallet=a.profile().wallet();
        a.click(330,185);
        a.click(150,135);
        assert !a.owns(Catalog.SNAKE) && a.profile().wallet()==wallet;
        a.click(330,185);
        a.click(250,135);
        assert a.owns(Catalog.SNAKE) && a.profile().wallet()==wallet-Catalog.SNAKE.price();
        assert a.showingLibrary() && a.libraryEntry()==Catalog.SNAKE && !a.canPlay("snake");
        int[] opened={0};
        a.bindGame("snake",()->opened[0]++,()->"42");
        a.click(150,136);
        for (int i=0;i<100;i++) a.tick(true);
        assert a.canPlay("snake") && a.canPlay();
        a.click(150,136);
        assert opened[0]==1;
        // Picking Deep Dig in the library sidebar switches the selected game.
        var rows=a.libraryRows().stream().filter(r->r.entry()==Catalog.MINE).findFirst().orElseThrow();
        a.click(50,rows.y()+5);
        assert a.libraryEntry()==Catalog.MINE;
        // Search finds the new games in every language; the list opens their store pages.
        a.click(40,30);
        a.click(240,54);
        a.type("подрыв");
        assert a.filtered().size()==1 && a.featuredEntry()==Catalog.BLASTER;
        a.key(new KeyEvent(257,0,0));
        assert a.showingDetails() && a.game.game==Catalog.BLASTER && !a.game.canReview();
        a.key(new KeyEvent(256,0,0));
        a.click(290,54);
        assert a.filtered().size()==3;
        a.storeScroll.content=1000;
        a.storeScroll.offset=App.storeRow(1).top()-100;
        a.click(100,105);
        assert a.showingDetails() && a.game.game==Catalog.SNAKE && a.game.canReview();
        System.out.println("Paid games: purchase, install, launch, library and search OK");
    }
}
