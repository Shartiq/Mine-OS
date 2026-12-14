package pixelpc.client.apps.steamine;

import static pixelpc.client.apps.steamine.Ui.*;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;

import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;
import java.util.function.BooleanSupplier;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.loader.api.FabricLoader;
import pixelpc.GameLibrary;
import static pixelpc.BankRules.Product.gold;
import pixelpc.Control;
import pixelpc.client.DesktopApp;
import pixelpc.client.apps.mine.MineStats;
import pixelpc.client.apps.mine.MineStats.Medal;
import pixelpc.client.apps.minecord.ProfileTextures;

// Full-window client laid out like a desktop game store: store, library, community and profile.
public final class App implements DesktopApp {
    // Kept for the icon and cover art.
    private static final int INK=0xff1b2838, MINT=0xff66c0f4, BLUE=0xff68c9ff;
    static final int STORE_TAB=0, LIBRARY_TAB=1, COMMUNITY_TAB=2, PROFILE_TAB=3;

    // Header.
    private static final Box STORE=new Box(10,23,60,42), LIBRARY=new Box(62,23,132,42),
        COMMUNITY=new Box(134,23,206,42), STATS=new Box(208,23,270,42), ACCOUNT=new Box(274,24,414,41);
    // Account menu rows under the account button.
    static Box menuRow(int i) { return new Box(276,44+i*15+(i>=3?5:0),414,59+i*15+(i>=3?5:0)); }
    private static final int MENU_ROWS=5;
    // Store navigation and the featured capsule.
    private static final Box ALL=new Box(12,46,84,62), SEARCH=new Box(186,48,296,61),
        CLEAR=new Box(284,48,296,61), FIND=new Box(296,48,312,61), FAVORITES=new Box(318,46,414,62),
        CAPSULE=new Box(12,78,410,196), PRICE=new Box(326,177,406,193), RESET=new Box(150,132,270,150);
    // Library.
    private static final Box PLAY=new Box(126,128,216,145), LIB_STAR=new Box(388,129,407,145),
        LIB_MEDALS=new Box(318,157,407,169), SHOP=new Box(208,132,328,150);
    // Profile.
    private static final Box EDIT=new Box(254,80,390,96), PAGE=new Box(6,44,418,200);
    // Status bar: friends and chat opens the community page.
    private static final Box SYNC=new Box(198,201,322,214);
    private static final Box FRIENDS=new Box(330,201,414,214);
    // Purchase dialog.
    private static final Box CANCEL=new Box(120,128,206,146), CONFIRM=new Box(218,128,304,146);

    static Box playerRow(int i) { return new Box(30+i%2*184,66+i/2*30,210+i%2*184,92+i/2*30); }

    private static final int LEFT=263, RIGHT=262, ENTER=257, KP_ENTER=335;
    private static final int CTRL=2, ALT=4, SUPER=8;
    private final Context context;
    private int tab;
    boolean added, favorite;
    private boolean searching, favoritesOnly, menu;
    GamePage game;
    ProfilePages sub;
    private String query="";

    Profile profile;
    private Runnable refresh=()->{};
    private boolean register, confirming;
    boolean installed;
    private int field, download, cooldown, failures;
    private String name="", pin="", repeat="";
    String error="";
    private CompletableFuture<Profile> pending;
    Path root;
    private UUID device;
    // Sign-in form, centred in the full window.
    private static final Box USER=new Box(176,66,368,86), PIN=new Box(176,99,368,119),
        REPEAT=new Box(176,132,368,152), SUBMIT=new Box(176,159,368,181),
        SWITCH=new Box(50,156,162,181);

    // Profile customisation, community and comments.
    private Editor editor;
    private Profile.Card viewing;
    private List<Profile.Card> players=List.of();
    private List<Profile.Comment> comments=List.of();
    private String draft="";
    private boolean commenting;
    private long unsavedPlay;
    private final Scroll scroll=new Scroll();
    private int mainEnd=200;
    final ProfileTextures textures;

    private pixelpc.client.apps.minebank.App bank;
    private boolean classic;
    private boolean goldTheme() { return bank!=null && bank.owns(gold) && !classic; }
    public void bindBank(pixelpc.client.apps.minebank.App bank) { this.bank=bank; }
    private UUID libraryToken;
    private java.util.function.Consumer<String> requestLibrary;
    private GameLibrary library;
    private boolean claiming;
    private int waiting;

    public void bindLibrary(UUID token,java.util.function.Consumer<String> request) {
        libraryToken=token;
        requestLibrary=request;
        library=GameLibrary.EMPTY;
        waiting=200; // The server pushes a snapshot immediately after MineID login.
    }

    @Override public void receive(net.minecraft.network.protocol.common.custom.CustomPacketPayload packet) {
        if (!(packet instanceof Control cmd)) return;
        if (cmd.action().equals("library")) libraryReply(cmd.target(),cmd.value());
        if (cmd.action().equals("bankBalance") && libraryToken!=null && libraryToken.toString().equals(cmd.target())) {
            try { library=GameLibrary.decode(cmd.value()); }
            catch (IllegalArgumentException invalid) { return; }
            if (profile!=null) { applyLibrary(); refresh.run(); }
        }
    }

    void libraryReply(String token,String value) {
        if (libraryToken==null || !libraryToken.toString().equals(token)) return;
        waiting=0;
        boolean bought=claiming;
        claiming=false;
        try { library=GameLibrary.decode(value); }
        catch (IllegalArgumentException invalid) {
            error="libraryError";
            return;
        }
        if (profile==null) return;
        error=bought && !library.mine()?"funds":"";
        applyLibrary();
        if (bought && added) page(LIBRARY_TAB);
        refresh.run();
    }

    private void applyLibrary() {
        profile.bindLibrary(library);
        added=profile.owns();
        installed=profile.installed();
        if (!added) download=0;
    }

    public Window window() { return Window.FULL; }
    public void onAccessChanged(Runnable callback) { refresh=callback; }
    public boolean canPlay() { return profile!=null && added && installed; }
    boolean downloading() { return download>0; }
    public boolean signedIn() { return profile!=null; }

    private void resetForm() {
        field=0;
        pin=repeat=error="";
    }

    private void logout() {
        close();
        profile=null;
        added=installed=favorite=false;
        name="";
        register=false;
        refresh.run();
    }

    private void submit() {
        if (pending!=null || cooldown>0) return;
        if (!name.matches("[A-Za-z0-9_]{3,16}")) { error="badName"; return; }
        if (!pin.matches("[0-9]{6,8}")) { error="badPin"; return; }
        if (register && !pin.equals(repeat)) { error="mismatch"; return; }
        String user=name, secret=pin;
        boolean create=register;
        resetForm();
        pending=CompletableFuture.supplyAsync(()->{
            try { return Profile.access(root,device,user,secret,create); }
            catch (Exception e) { throw new java.util.concurrent.CompletionException(e); }
        });
    }

    private void finishLogin() {
        try {
            profile=pending.join();
            if (profile==null) {
                error="invalid";
                if (++failures>=5) { failures=0; cooldown=600; }
                return;
            }
            applyLibrary();
            favorite=profile.favorite();
            register=false;
            failures=0;
            refresh.run();
        } catch (java.util.concurrent.CompletionException e) {
            error=e.getCause() instanceof java.nio.file.FileAlreadyExistsException?"taken":"io";
        } finally { pending=null; }
    }

    private boolean authKey(int key) {
        if (pending!=null) return true;
        int last=register?2:1;
        switch(key) {
            case 258 -> field=(field+1)%(last+1);
            case ENTER, KP_ENTER -> { if (field==last) submit(); else field++; }
            case 259 -> {
                if (field==0 && !name.isEmpty()) name=name.substring(0,name.length()-1);
                if (field==1 && !pin.isEmpty()) pin=pin.substring(0,pin.length()-1);
                if (field==2 && !repeat.isEmpty()) repeat=repeat.substring(0,repeat.length()-1);
            }
            default -> { return false; }
        }
        return true;
    }

    boolean showingDetails() { return game!=null; }

    void openGame() {
        game=new GamePage(this,Catalog.MINE);
        if (players.isEmpty()) players=Profile.cards(root);
    }
    boolean favorite() { return favorite; }
    boolean matches() {
        if (favoritesOnly && !favorite) return false;
        String q=query.strip().toLowerCase(Locale.ROOT);
        return "deep dig".contains(q) || "шахта".contains(q);
    }

    private void resetFilters() {
        query="";
        favoritesOnly=false;
        searching=false;
    }

    public boolean type(String input) {
        if (profile==null) {
            if (pending!=null) return true;
            if (field==0 && input.matches("[A-Za-z0-9_]+") && name.length()+input.length()<=16) name+=input;
            if (input.matches("[0-9]+")) {
                if (field==1 && pin.length()+input.length()<=8) pin+=input;
                if (field==2 && repeat.length()+input.length()<=8) repeat+=input;
            }
            return true;
        }
        if (editor!=null) return editor.type(input);
        if (game!=null && game.type(input)) return true;
        if (commenting) {
            int space=Profile.COMMENT-draft.codePointCount(0,draft.length());
            StringBuilder text=new StringBuilder(draft);
            input.codePoints().filter(cp->!Character.isISOControl(cp) && cp!='§').limit(Math.max(0,space)).forEach(text::appendCodePoint);
            draft=text.toString();
            return true;
        }
        if (!searching) return false;
        int space=24-query.codePointCount(0,query.length());
        StringBuilder text=new StringBuilder(query);
        input.codePoints().filter(cp->!Character.isISOControl(cp)).limit(space).forEach(text::appendCodePoint);
        query=text.toString();
        return true;
    }
    private static final Medal[] MEDALS=Medal.values();
    private Runnable launch;
    private Supplier<MineStats> readStats;
    MineStats snapshot;
    private BooleanSupplier mineOpen;
    private int refreshTicks;

    public void bindMine(Runnable launch,Supplier<MineStats> readStats,BooleanSupplier mineOpen) {
        this.mineOpen=mineOpen;
        this.launch=launch;
        this.readStats=readStats;
    }

    void page(int index) {
        game=null;
        sub=null;
        menu=false;
        resetFilters();
        editor=null;
        viewing=null;
        commenting=false;
        scroll.reset();
        tab=Math.max(STORE_TAB,Math.min(PROFILE_TAB,index));
        if (tab==COMMUNITY_TAB) players=Profile.cards(root);
        if (tab==PROFILE_TAB) loadComments();
        if (tab==LIBRARY_TAB || tab==PROFILE_TAB) focus(true);
    }

    private String owner() { return viewing!=null?viewing.name():profile.name(); }

    private void loadComments() {
        comments=profile==null?List.of():Profile.comments(root,owner());
        if (players.isEmpty()) players=Profile.cards(root);
    }

    private void openProfile(Profile.Card card) {
        page(PROFILE_TAB);
        if (!card.name().equalsIgnoreCase(profile.name())) viewing=card;
        loadComments();
    }

    private void post() {
        try {
            if (Profile.comment(root,owner(),profile.name(),draft)) {
                draft="";
                commenting=false;
                loadComments();
            }
        } catch (java.io.IOException e) { error="io"; }
    }

    public void focus(boolean visible) {
        if (!visible) searching=false;
        if (visible && (tab==LIBRARY_TAB || tab==PROFILE_TAB) && canPlay() && readStats!=null) snapshot=readStats.get();
    }

    private void flushPlay() {
        if (profile==null || unsavedPlay==0) return;
        try { profile.addPlay(unsavedPlay); unsavedPlay=0; }
        catch (java.io.IOException e) { error="io"; }
    }

    public void tick(boolean visible) {
        if (waiting>0 && --waiting==0) {
            claiming=false;
            error="libraryError";
        }
        if (cooldown>0) cooldown--;
        if (pending!=null && pending.isDone()) finishLogin();
        if (editor!=null) editor.tick();
        if (download>0 && --download==0) {
            try { profile.install(); installed=true; refresh.run(); }
            catch (java.io.IOException e) { error="io"; }
        }
        // Time is counted while the game window is open on this desktop.
        if (profile!=null && mineOpen!=null && mineOpen.getAsBoolean() && ++unsavedPlay>=1200) flushPlay();
        // Only poll the open game. A closed game's save is read once on focus.
        if (visible && tab==PROFILE_TAB && canPlay() && mineOpen!=null && mineOpen.getAsBoolean() && ++refreshTicks>=20) {
            refreshTicks=0;
            snapshot=readStats.get();
        }
    }

    boolean showingStats() { return tab==PROFILE_TAB && editor==null && viewing==null; }
    boolean showingLibrary() { return tab==LIBRARY_TAB; }
    boolean showingCommunity() { return tab==COMMUNITY_TAB; }
    Editor editor() { return editor; }
    Scroll pageScroll() { return scroll; }
    List<Profile.Card> players() { return players; }
    Profile profile() { return profile; }
    Profile.Card viewing() { return viewing; }
    List<Profile.Comment> comments() { return comments; }
    long playTicks() { return profile==null?0:profile.play()+unsavedPlay; }

    public App(Context context) {
        this.context=context;
        textures=context!=null?new ProfileTextures():null;
        if (context!=null) {
            root=FabricLoader.getInstance().getConfigDir().resolve("steamine");
            device=context.device();
        }
    }

    public App(Path path,UUID id) { this(null); root=path; device=id; }
    void useRoot(Path path) { root=path; }
    public String title() { return "Steamine"; }
    public int background() { return BODY; }
    boolean inLibrary() { return added; }

    public void close() {
        flushPlay();
        page(STORE_TAB);
        snapshot=null;
        confirming=false;
        download=0;
        pending=null;
        draft="";
        resetForm();
        if (textures!=null) textures.trim(24);
    }

    public void dispose() { if (textures!=null) textures.trim(0); }

    public boolean scroll(double x,double y,double delta) {
        if (profile==null || confirming) return false;
        if (editor!=null) return editor.wheel(x,y,delta);
        if (game!=null) return GamePage.VIEW.contains(x,y) && game.scroll.wheel(GamePage.VIEW,delta);
        if ((tab==PROFILE_TAB || tab==COMMUNITY_TAB) && PAGE.contains(x,y)) return scroll.wheel(PAGE,delta);
        return false;
    }

    void toggleFavorite() {
        try { profile.favorite(!favorite); favorite=profile.favorite(); }
        catch (java.io.IOException e) { error="io"; return; }
        if (!favorite && favoritesOnly) game=null;
    }

    public void click(double x,double y) {
        if (bank!=null && profile!=null && !confirming && !menu && error.isEmpty()
                && x>=6 && x<146 && y>=201 && y<214) {
            if (bank.owns(gold)) classic=!classic;
            else bank.checkout(gold);
            return;
        }
        searching=false;
        commenting=false;
        error="";
        if (profile==null) {
            if (pending!=null) return;
            if (USER.contains(x,y)) field=0;
            if (PIN.contains(x,y)) field=1;
            if (register && REPEAT.contains(x,y)) field=2;
            if (SWITCH.contains(x,y)) { register=!register; resetForm(); }
            if (SUBMIT.contains(x,y)) submit();
            return;
        }
        if (confirming) {
            if (CANCEL.contains(x,y)) confirming=false;
            else if (CONFIRM.contains(x,y)) buy();
            return;
        }
        if (menu) {
            menu=false;
            for (int i=0;i<MENU_ROWS;i++) if (menuRow(i).contains(x,y)) { menuAction(i); return; }
            if (!ACCOUNT.contains(x,y)) return;
            return;
        }
        if (library!=null && download==0 && SYNC.contains(x,y)) {
            if (waiting==0) {
                waiting=200;
                requestLibrary.accept("sync");
            }
            return;
        }
        if (ACCOUNT.contains(x,y)) { menu=true; return; }
        if (FRIENDS.contains(x,y)) { page(COMMUNITY_TAB); return; }
        if (STORE.contains(x,y)) page(STORE_TAB);
        else if (LIBRARY.contains(x,y)) page(LIBRARY_TAB);
        else if (COMMUNITY.contains(x,y)) page(COMMUNITY_TAB);
        else if (STATS.contains(x,y)) page(PROFILE_TAB);
        else if (editor!=null) {
            if (editor.click(x,y,Math.max(0,earnedCount()),snapshot)==Editor.CLOSE) editor=null;
        }
        else if (tab==PROFILE_TAB && sub!=null) {
            Profile.Card c=viewing!=null?viewing:profile.card();
            if (!sub.click(x,y,c,viewing==null)) { sub=null; scroll.reset(); }
        }
        else if (tab==PROFILE_TAB) { if (PAGE.contains(x,y)) clickProfile(x,scroll.page(y)); }
        else if (tab==COMMUNITY_TAB) { if (PAGE.contains(x,y)) clickCommunity(x,scroll.page(y)); }
        else if (tab==LIBRARY_TAB) clickLibrary(x,y);
        else if (game!=null) { if (!game.click(x,y)) game=null; }
        else clickStore(x,y);
    }

    private void clickCommunity(double x,double y) {
        for (int i=0;i<players.size();i++)
            if (playerRow(i).contains(x,y)) { openProfile(players.get(i)); return; }
    }

    private void clickLibrary(double x,double y) {
        if (!added) { if (SHOP.contains(x,y)) page(STORE_TAB); return; }
        if (PLAY.contains(x,y)) activate();
        else if (LIB_STAR.contains(x,y)) toggleFavorite();
        else if (LIB_MEDALS.contains(x,y)) page(PROFILE_TAB);
    }

    private void menuAction(int row) {
        switch (row) {
            case 0 -> page(PROFILE_TAB);
            case 1 -> { page(PROFILE_TAB); editor=new Editor(profile,Editor.BASIC); }
            case 2 -> { page(PROFILE_TAB); editor=new Editor(profile,Editor.SHOP); }
            default -> logout();
        }
    }

    boolean menuOpen() { return menu; }

    private void clickStore(double x,double y) {
        if (CLEAR.contains(x,y) && !query.isEmpty()) query="";
        else if (SEARCH.contains(x,y)) searching=true;
        else if (FIND.contains(x,y)) { if (matches()) openGame(); }
        else if (ALL.contains(x,y)) favoritesOnly=false;
        else if (FAVORITES.contains(x,y)) favoritesOnly=!favoritesOnly;
        else if (!matches()) { if (RESET.contains(x,y)) resetFilters(); }
        else if (PRICE.contains(x,y)) activate();
        else if (CAPSULE.contains(x,y)) openGame();
    }

    private void buy() {
        confirming=false;
        if (requestLibrary!=null) {
            if (waiting==0) {
                claiming=true;
                waiting=200;
                requestLibrary.accept("mine");
            }
            return;
        }
        try {
            profile.purchase();
            added=true;
            installed=profile.installed();
            page(LIBRARY_TAB);
            refresh.run();
        } catch (java.io.IOException e) { error="io"; }
    }

    void activate() {
        if (tab==COMMUNITY_TAB) return;
        if (tab==PROFILE_TAB) {
            if (viewing!=null) return;
            if (!canPlay()) { page(added?LIBRARY_TAB:STORE_TAB); return; }
            if (snapshot==null) focus(true);
            return;
        }
        if (!matches()) {
            resetFilters();
            return;
        }
        if (tab==LIBRARY_TAB) {
            if (!added) page(STORE_TAB);
            else if (!installed) download=download==0?100:0;
            else if (launch!=null) {
                launch.run();
                try { profile.launched(); } catch (java.io.IOException e) { error="io"; }
            }
        } else if (added) page(LIBRARY_TAB);
        else if (waiting==0) confirming=true;
    }

    public boolean key(KeyEvent event) {
        if ((event.modifiers() & (CTRL | ALT | SUPER))!=0) return false;
        int key=event.key();
        if (profile==null) return authKey(key);
        if (confirming) {
            if (key==256) confirming=false;
            return true;
        }
        if (menu && key==256) { menu=false; return true; }
        if (editor!=null) {
            if (editor.key(key)) return true;
            if (key==256) { editor=null; return true; }
            return false;
        }
        if (game!=null && game.key(key)) return true;
        if (sub!=null && key==256) { sub=null; scroll.reset(); return true; }
        if (commenting) {
            switch (key) {
                case 259 -> { if (!draft.isEmpty()) draft=draft.substring(0,draft.offsetByCodePoints(draft.length(),-1)); }
                case 256 -> commenting=false;
                case ENTER, KP_ENTER -> post();
                default -> { return false; }
            }
            return true;
        }
        if (searching) {
            switch (key) {
                case 259 -> {
                    if (!query.isEmpty()) query=query.substring(0,query.offsetByCodePoints(query.length(),-1));
                }
                case 256 -> { searching=false; query=""; }
                case ENTER, KP_ENTER -> {
                    searching=false;
                    if (matches() && (tab!=LIBRARY_TAB || added)) openGame();
                }
                default -> { return false; }
            }
            return true;
        }
        if (game!=null && key==256) { game=null; return true; }
        if (viewing!=null && key==256) { page(COMMUNITY_TAB); return true; }
        switch (key) {
            case LEFT -> page(tab-1);
            case RIGHT -> page(tab+1);
            case ENTER, KP_ENTER -> activate();
            default -> { return false; }
        }
        return true;
    }

    public void icon(GuiGraphicsExtractor g) {
        g.fill(0,0,22,21,INK);
        for (int i=0;i<5;i++) {
            g.fill(9-2*i,1+i,13+2*i,2+i,MINT);
            g.fill(1+2*i,6+i,3+2*i,16+i,BLUE);
            g.fill(19-2*i,6+i,21-2*i,16+i,0xff3775c8);
        }
        g.fill(5,10,7,13,WHITE);
    }

    // ---------------------------------------------------------------- render

    public void render(GuiGraphicsExtractor g,int mx,int my) {
        if (profile==null) { drawLogin(g,font(),mx,my); return; }
        drawHeader(g,mx,my);
        if (editor!=null) editor.render(g,mx,my,Math.max(0,earnedCount()),snapshot,textures);
        else if (tab==PROFILE_TAB && sub!=null) sub.render(g,mx,my,viewing!=null?viewing:profile.card(),viewing==null);
        else if (tab==PROFILE_TAB) drawProfile(g,mx,my);
        else if (tab==COMMUNITY_TAB) drawCommunity(g,mx,my);
        else if (tab==LIBRARY_TAB) drawLibrary(g,mx,my);
        else if (game!=null) game.render(g,mx,my);
        else drawStore(g,mx,my);
        drawStatusBar(g,mx,my);
        if (menu) drawMenu(g,mx,my);
        if (confirming) drawConfirm(g,mx,my);
    }

    private void drawHeader(GuiGraphicsExtractor g,int mx,int my) {
        Profile.Card me=profile.card();
        g.fill(6,21,418,44,goldTheme()?0xff443420:HEADER);
        if (goldTheme()) g.fill(6,42,418,44,GOLD);
        tab(g,STORE,caps(label("store")),tab==STORE_TAB,mx,my);
        tab(g,LIBRARY,caps(label("library")),tab==LIBRARY_TAB,mx,my);
        tab(g,COMMUNITY,caps(label("community")),tab==COMMUNITY_TAB,mx,my);
        tab(g,STATS,caps(me.display()),tab==PROFILE_TAB,mx,my);
        boolean hover=ACCOUNT.contains(mx,my) || menu;
        g.fill(ACCOUNT.left(),ACCOUNT.top(),ACCOUNT.right(),ACCOUNT.bottom(),hover?0xff3d4450:0xff2a2f38);
        Looks.avatar(g,textures,me.avatar(),me.face(),ACCOUNT.left()+3,ACCOUNT.top()+3,11);
        String balance=money(profile.wallet());
        int bw=font().width(balance);
        right(g,balance,ACCOUNT.right()-4,ACCOUNT.top()+5,MUTED);
        String nick=fit(me.display(),ACCOUNT.width()-bw-34);
        g.text(font(),nick,ACCOUNT.left()+18,ACCOUNT.top()+5,LIGHT,false);
        g.text(font(),"▾",ACCOUNT.left()+21+font().width(nick),ACCOUNT.top()+5,LIGHT,false);
    }

    private void drawMenu(GuiGraphicsExtractor g,int mx,int my) {
        Box last=menuRow(MENU_ROWS-1);
        g.fill(272,42,416,last.bottom()+4,0xff3d4450);
        g.fill(273,43,415,last.bottom()+3,0xff3a3f4b);
        String[] rows={label("menuProfile"),label("menuAccount")+" ",label("menuWallet")+" ",
            label("menuSwitch"),label("menuLogout")};
        String[] extra={"",profile.name(),money(profile.wallet()),"",""};
        for (int i=0;i<MENU_ROWS;i++) {
            Box b=menuRow(i);
            if (b.contains(mx,my)) g.fill(b.left()-2,b.top(),b.right()+1,b.bottom(),0xff4f5564);
            g.text(font(),rows[i],b.left()+6,b.top()+4,WHITE,false);
            if (!extra[i].isEmpty()) text(g,extra[i],b.left()+6+font().width(rows[i]),b.top()+4,LIGHT,b.width()-12-font().width(rows[i]));
        }
        g.fill(276,menuRow(3).top()-3,414,menuRow(3).top()-2,0xff5d6470);
    }

    private void tab(GuiGraphicsExtractor g,Box b,String s,boolean active,int mx,int my) {
        String fit=font().plainSubstrByWidth(s,b.width()-4);
        int color=active?ACCENT:b.contains(mx,my)?WHITE:TEXT;
        g.text(font(),fit,b.left()+2,b.top()+6,color,false);
        if (active) g.fill(b.left()+2,b.top()+16,b.left()+2+font().width(fit),b.top()+18,goldTheme()?GOLD:ACCENT);
    }

    private void drawStatusBar(GuiGraphicsExtractor g,int mx,int my) {
        g.fill(6,200,418,214,goldTheme()?0xff392919:BAR);
        g.fill(6,200,418,201,0xff2a2f38);
        String hint=!error.isEmpty()?label(error):game!=null||editor!=null||viewing!=null||sub!=null?"Esc":label("keys");
        if (bank!=null && error.isEmpty()) {
            String offer=bank.owns(gold)?(classic?"★ Gold":"◀ Classic"):"★ Gold    •    8 MC";
            text(g,offer,12,204,130,mx>=6 && mx<146 && my>=201?WHITE:GOLD);
        } else text(g,hint,12,204,error.isEmpty()?MUTED:RED,error.isEmpty()?110:182);
        if (download>0) {
            String state=label("loading")+"  "+(100-download)+"%";
            g.fill(150,206,220,209,0xff2a3a4a);
            g.fill(150,206,150+70*(100-download)/100,209,ACCENT);
            text(g,state,226,204,TEXT,136);
        } else if (library!=null) {
            boolean hover=waiting==0 && SYNC.contains(mx,my);
            if (hover) g.fill(SYNC.left(),SYNC.top(),SYNC.right(),SYNC.bottom(),0xff2a2f38);
            centered(g,fit(label(waiting>0?"sync":"refreshID"),120),SYNC,waiting>0?MUTED:hover?WHITE:LIGHT);
        } else if (error.isEmpty()) {
            String state=fit(label("downloads"),180);
            int x=218-font().width(state)/2;
            g.fill(x-12,204,x-4,205,MUTED);
            g.fill(x-9,206,x-7,208,MUTED);
            g.fill(x-12,210,x-4,211,MUTED);
            g.text(font(),state,x,204,MUTED,false);
        }
        boolean hover=FRIENDS.contains(mx,my);
        if (hover) g.fill(FRIENDS.left(),FRIENDS.top(),FRIENDS.right(),FRIENDS.bottom(),0xff2a2f38);
        String friends=label("friendsChat");
        g.text(font(),friends,FRIENDS.right()-14-font().width(friends),FRIENDS.top()+3,hover?WHITE:MUTED,false);
        g.fill(FRIENDS.right()-10,FRIENDS.top()+3,FRIENDS.right()-4,FRIENDS.top()+10,hover?WHITE:MUTED);
        g.fill(FRIENDS.right()-9,FRIENDS.top()+4,FRIENDS.right()-5,FRIENDS.top()+6,BAR);
    }

    // ---------------------------------------------------------------- store

    private void drawStore(GuiGraphicsExtractor g,int mx,int my) {
        vertical(g,6,44,418,200,0xff1f3a52,BODY);
        vertical(g,ALL.left()-2,46,414,62,NAV,NAV_DARK);
        if (!favoritesOnly || ALL.contains(mx,my)) g.fill(ALL.left(),46,ALL.right(),62,0xff3b78a5);
        centered(g,label("allGames"),new Box(ALL.left(),46,ALL.right(),62),WHITE);

        g.fill(SEARCH.left(),SEARCH.top(),SEARCH.right(),SEARCH.bottom(),searching?0xff22405a:FIELD);
        String input=query;
        while (font().width(input)>94 && !input.isEmpty()) input=input.substring(input.offsetByCodePoints(0,1));
        String shown=searching?input+"_":input.isEmpty()?label("search"):input;
        text(g,shown,SEARCH.left()+5,SEARCH.top()+3,searching||!input.isEmpty()?WHITE:MUTED,100);
        if (!query.isEmpty()) g.text(font(),"x",CLEAR.left()+3,CLEAR.top()+3,CLEAR.contains(mx,my)?LIGHT:TEXT,false);
        g.fill(FIND.left(),FIND.top(),FIND.right(),FIND.bottom(),FIND.contains(mx,my)?0xff4db3ff:ACCENT);
        magnifier(g,FIND.left()+4,FIND.top()+2,WHITE);

        if (favoritesOnly || FAVORITES.contains(mx,my)) g.fill(FAVORITES.left(),46,FAVORITES.right(),62,0xff3b78a5);
        centered(g,"★ "+label("favorites"),new Box(FAVORITES.left(),46,FAVORITES.right(),62),favoritesOnly?GOLD:WHITE);

        g.text(font(),label("featured"),12,67,WHITE,false);
        if (!matches()) {
            g.fill(12,78,410,196,0xff15212d);
            centered(g,label("noResults"),210,100,WHITE);
            centered(g,label("tryAgain"),210,114,MUTED);
            darkButton(g,RESET,label("reset"),RESET.contains(mx,my),LIGHT);
            return;
        }
        boolean hover=CAPSULE.contains(mx,my) && !PRICE.contains(mx,my);
        vertical(g,12,78,252,196,0xff0c1a2b,0xff19324b);
        for (int i=0;i<12;i++) {
            int w=8+(i*17)%30;
            g.fill(12,78+i*10,12+w,88+i*10,0xff1b3550);
            g.fill(252-w,82+i*10,252,92+i*10,0xff18304a);
        }
        cover(g,62,78,1.2f,false);
        if (hover) g.fill(12,78,252,79,LIGHT);
        vertical(g,252,78,410,196,hover?0xff2d5272:0xff24425d,0xff15283a);
        scaled(g,gameTitle(),260,84,1.25f,WHITE,false);
        text(g,label("genre")+"  ·  "+label("shafts"),260,98,LIGHT,146);
        int[][] crops={{-4,-6},{-40,-30},{-8,-48},{-36,-56}};
        for (int i=0;i<4;i++) {
            int x=260+i%2*73, y=110+i/2*26;
            g.fill(x,y,x+69,y+22,0xff0e1c2b);
            g.enableScissor(x,y,x+69,y+22);
            cover(g,x+crops[i][0],y+crops[i][1],1f,false);
            g.disableScissor();
            outline(g,x,y,x+69,y+22,0x40ffffff);
        }
        if (favorite) text(g,"★ "+label("favorites"),260,165,GOLD,140);
        else text(g,label("offlineHint"),260,165,MUTED,140);
        boolean priceHover=PRICE.contains(mx,my);
        g.fill(PRICE.left(),PRICE.top(),PRICE.right(),PRICE.bottom(),priceHover?0xff3d4450:0xff1c1f24);
        centered(g,added?label("owned"):Catalog.price(Catalog.MINE.price()),PRICE,added?LIGHT:WHITE);
    }

    // ---------------------------------------------------------------- library

    private void drawLibrary(GuiGraphicsExtractor g,int mx,int my) {
        g.fill(6,44,418,200,LIB_BG);
        g.fill(6,44,118,200,SIDEBAR);
        g.fill(118,44,119,200,0xff15171b);
        int y=50;
        if (added && favorite) {
            text(g,caps(label("favorites"))+" (1)",12,y,MUTED,104);
            gameRow(g,y+10);
            y+=28;
        }
        text(g,caps(label("collection"))+" ("+(added?1:0)+")",12,y,MUTED,104);
        if (added) gameRow(g,y+10);
        else text(g,label("empty"),12,y+12,0xff5d656e,104);

        if (!added) {
            centered(g,label("empty"),268,100,WHITE);
            centered(g,label("hint"),268,114,MUTED);
            blueButton(g,SHOP,label("browse"),SHOP.contains(mx,my));
            return;
        }
        vertical(g,119,44,418,122,0xff0b1626,0xff1c3550);
        for (int i=0;i<8;i++) {
            int w=10+(i*23)%40;
            g.fill(119,44+i*10,119+w,54+i*10,0xff172c44);
        }
        cover(g,318,47,.72f,false);
        scaled(g,gameTitle(),128,96,2f,WHITE,true);
        vertical(g,119,122,418,151,0xff23272e,0xff1a1d22);
        if (download>0) {
            g.fill(PLAY.left(),PLAY.top(),PLAY.right(),PLAY.bottom(),0xff102134);
            g.fill(PLAY.left(),PLAY.top(),PLAY.left()+PLAY.width()*(100-download)/100,PLAY.bottom(),0xff146da1);
            centered(g,(100-download)+"%   "+label("cancel"),PLAY,PLAY.contains(mx,my)?RED:WHITE);
        } else if (installed) greenButton(g,PLAY,"▶  "+caps(label("play")),PLAY.contains(mx,my));
        else blueButton(g,PLAY,label("download"),PLAY.contains(mx,my));
        int earned=earnedCount();
        if (installed) {
            g.text(font(),caps(label("played")),224,129,MUTED,false);
            g.text(font(),label("hours",hours(playTicks())),224,139,WHITE,false);
        } else {
            g.text(font(),caps(label("status")),224,129,MUTED,false);
            text(g,label(download>0?"loading":"notInstalled"),224,139,TEXT,70);
        }
        g.text(font(),caps(label("medals")),300,129,MUTED,false);
        g.text(font(),earned<0?"—":earned+" / "+MEDALS.length,300,139,WHITE,false);
        boolean starHover=LIB_STAR.contains(mx,my);
        g.fill(LIB_STAR.left(),LIB_STAR.top(),LIB_STAR.right(),LIB_STAR.bottom(),starHover?0xff3d4450:0xff2a2f38);
        g.text(font(),favorite?"★":"☆",LIB_STAR.left()+6,LIB_STAR.top()+4,favorite?GOLD:starHover?WHITE:MUTED,false);
        g.fill(126,156,410,196,SIDEBAR);
        g.text(font(),label("medals"),132,160,WHITE,false);
        String all=label("seeAll")+" ›";
        right(g,all,LIB_MEDALS.right()-2,LIB_MEDALS.top()+3,LIB_MEDALS.contains(mx,my)?WHITE:LIGHT);
        g.fill(132,172,404,175,0xff15171b);
        if (earned>0) g.fill(132,172,132+272*earned/MEDALS.length,175,ACCENT);
        for (int i=0;i<MEDALS.length;i++)
            trophy(g,132+i*14,180,snapshot!=null && snapshot.earned(MEDALS[i]));
        if (earned<0) text(g,label("openProfile"),222,181,MUTED,180);
    }

    private void gameRow(GuiGraphicsExtractor g,int y) {
        g.fill(8,y,116,y+13,0xff3d4450);
        miniIcon(g,11,y+2,.45f);
        text(g,gameTitle(),24,y+3,installed?WHITE:0xffa0a8b0,90);
    }

    private static void miniIcon(GuiGraphicsExtractor g,int x,int y,float scale) {
        g.pose().pushMatrix();
        g.pose().translate(x,y);
        g.pose().scale(scale,scale);
        g.fill(0,0,22,21,0xff0f1e32);
        g.fill(0,15,22,21,0xff294665);
        g.fill(7,5,15,17,0xff239aa6);
        g.fill(9,2,13,12,MINT);
        g.fill(9,2,11,6,WHITE);
        g.pose().popMatrix();
    }

    int earnedCount() {
        if (snapshot==null) return -1;
        int count=0;
        for (Medal medal:MEDALS) if (snapshot.earned(medal)) count++;
        return count;
    }

    // ---------------------------------------------------------------- community

    private void drawCommunity(GuiGraphicsExtractor g,int mx,int my) {
        vertical(g,6,44,418,200,0xff1b2838,0xff10161e);
        int py=scroll.mouse(PAGE,mx,my);
        scroll.begin(g,PAGE);
        scaled(g,label("players"),30,49,1.25f,WHITE,false);
        right(g,label("count",players.size()),394,51,MUTED);
        int bottom=70;
        if (players.isEmpty()) centered(g,label("noPlayers"),212,110,MUTED);
        for (int i=0;i<players.size();i++) {
            Profile.Card c=players.get(i);
            Box b=playerRow(i);
            boolean me=c.name().equalsIgnoreCase(profile.name());
            g.fill(b.left(),b.top(),b.right(),b.bottom(),b.contains(mx,py)?0xff2a3a4a:0xff1e2a36);
            Looks.avatar(g,textures,c.avatar(),c.face(),b.left()+4,b.top()+4,18);
            Looks.frame(g,c.frame(),b.left()+4,b.top()+4,18);
            String time=label("hours",hours(me?playTicks():c.play()));
            int room=b.right()-b.left()-36-font().width(time);
            text(g,c.display(),b.left()+28,b.top()+4,me?LIGHT:WHITE,room);
            text(g,me?label("online"):"@"+c.name(),b.left()+28,b.top()+15,me?LIGHT:MUTED,room);
            right(g,time,b.right()-6,b.top()+9,MUTED);
            bottom=b.bottom();
        }
        scroll.end(g,PAGE,bottom+6);
    }

    // ---------------------------------------------------------------- profile

    // One long page like a store profile: header, then a left column of blocks
    // (achievement showcase, recent activity, totals, comments) and a right column.
    // Positions depend only on data, so clicks work without a font.
    record Layout(int showcase,int activity,int stats,int comments,Box action,Box gameRow,Box comment,Box post,
                  Box games,Box inventory,int thumbs,int friends,int rightEnd) {}

    private static final int LEFT_X=30, LEFT_R=262, RIGHT_X=266, RIGHT_R=394, TOP=108, GAP=6;

    private boolean hasData() { return canPlay() && snapshot!=null; }

    Layout layout(Profile.Card c,boolean own,int friends) {
        boolean data=hasData();
        int y=TOP;
        int showcase=y;
        Box action=null;
        if (data) y+=18+3*38;
        else { action=new Box(40,y+32,170,y+48); y+=18+36; }
        y+=GAP;
        int activity=y;
        Box gameRow=null;
        if (c.owns()) { gameRow=new Box(34,y+18,258,y+62); y+=66; } else y+=36;
        y+=GAP;
        int stats=-1;
        if (data) { stats=y; y+=18+2*34; y+=GAP; }
        int comments=y;
        Box comment=new Box(34,y+18,188,y+33), post=new Box(190,y+18,258,y+33);
        int r=TOP;
        Box games=new Box(RIGHT_X,r+50,RIGHT_R,r+64), inventory=new Box(RIGHT_X,r+66,RIGHT_R,r+80);
        int thumbs=r+84;
        int friendsTop=r+(own?126:112);
        int rightEnd=friendsTop+14+Math.max(1,friends)*20+4;
        return new Layout(showcase,activity,stats,comments,action,gameRow,comment,post,games,inventory,thumbs,friendsTop,rightEnd);
    }

    static Box thumb(Layout l,int i) { return new Box(RIGHT_X+6+i*30,l.thumbs(),RIGHT_X+32+i*30,l.thumbs()+20); }
    static Box friend(Layout l,int i) { return new Box(RIGHT_X,l.friends()+14+i*20,RIGHT_R,l.friends()+32+i*20); }
    static Box medalCell(Layout l,int i) { return new Box(34+i%2*114,l.showcase()+18+i/2*38,144+i%2*114,l.showcase()+52+i/2*38); }
    static Box metricCell(Layout l,int i) { return new Box(34+i%2*114,l.stats()+18+i/2*34,144+i%2*114,l.stats()+48+i/2*34); }

    private List<Profile.Card> friends(Profile.Card c) {
        var out=new java.util.ArrayList<Profile.Card>();
        for (Profile.Card p:players) if (!p.name().equalsIgnoreCase(c.name())) out.add(p);
        return out;
    }

    private void clickProfile(double x,double y) {
        boolean own=viewing==null;
        Profile.Card c=own?profile.card():viewing;
        var friends=friends(c);
        Layout l=layout(c,own,friends.size());
        if (EDIT.contains(x,y)) {
            if (own) editor=new Editor(profile,Editor.BASIC);
            else page(COMMUNITY_TAB);
            return;
        }
        if (l.comment().contains(x,y)) { commenting=true; return; }
        if (l.post().contains(x,y)) { post(); return; }
        for (int i=0;i<friends.size();i++) if (friend(l,i).contains(x,y)) { openProfile(friends.get(i)); return; }
        if (l.games().contains(x,y)) { openSub(ProfilePages.GAMES,0); return; }
        if (l.inventory().contains(x,y)) { openSub(ProfilePages.INVENTORY,0); return; }
        var items=c.inventory();
        for (int i=0;i<Math.min(4,items.size());i++)
            if (thumb(l,i).contains(x,y)) { openSub(ProfilePages.INVENTORY,i); return; }
        if (!own) return;
        if (l.action()!=null && l.action().contains(x,y)) {
            if (!canPlay()) activate();
            else focus(true);
        } else if (l.gameRow()!=null && l.gameRow().contains(x,y)) page(LIBRARY_TAB);
    }

    void openSub(int which,int selected) {
        sub=new ProfilePages(this,which);
        sub.selected=selected;
        scroll.reset();
    }

    ProfilePages sub() { return sub; }

    private void block(GuiGraphicsExtractor g,int top,int bottom,String title,String extra,int panel) {
        g.fill(LEFT_X,top,LEFT_R,bottom,panel);
        g.fill(LEFT_X,top,LEFT_R,top+14,0x40000000);
        int room=LEFT_R-LEFT_X-12-(extra.isEmpty()?0:font().width(extra)+8);
        text(g,title,LEFT_X+6,top+3,WHITE,room);
        if (!extra.isEmpty()) right(g,extra,LEFT_R-6,top+3,MUTED);
    }

    private void drawProfile(GuiGraphicsExtractor g,int mx,int my) {
        boolean own=viewing==null;
        Profile.Card c=own?profile.card():viewing;
        Looks.Theme t=Looks.theme(c.theme());
        int panel=alpha(t.panel(),0xff), side=alpha(t.side(),0xff);
        var friends=friends(c);
        Layout l=layout(c,own,friends.size());
        Looks.background(g,textures,c.bg(),c.bgImage(),6,44,412,156);
        int py=scroll.mouse(PAGE,mx,my);
        scroll.begin(g,PAGE);

        // Header.
        g.fill(LEFT_X,48,RIGHT_R,104,panel);
        Looks.avatar(g,textures,c.avatar(),c.face(),36,52,48);
        Looks.frame(g,c.frame(),36,52,48);
        scaled(g,fit(c.display(),104),92,54,1.5f,WHITE,false);
        String about=c.about().isEmpty()?(own?label("noAbout"):"@"+c.name()):c.about();
        var lines=font().split(net.minecraft.network.chat.FormattedText.of(about),156);
        for (int i=0;i<Math.min(2,lines.size());i++) g.text(font(),lines.get(i),92,70+i*10,c.about().isEmpty()?MUTED:TEXT,false);
        if (c.badge()>=0) {
            trophy(g,92,92,true);
            text(g,label(MEDALS[c.badge()].key),104,93,GOLD,146);
        }
        int level=Math.max(0,earnedCount());
        String levelText=label("level");
        scaled(g,levelText,254,55,1.25f,WHITE,false);
        ring(g,258+(int)(font().width(levelText)*1.25f),51,level);
        darkButton(g,EDIT,own?label("editProfile"):"‹ "+label("community"),EDIT.contains(mx,py),TEXT);

        // Left column.
        boolean data=hasData();
        int showcaseEnd=l.activity()-GAP;
        String score=data?earnedCount()+" / "+MEDALS.length:"";
        block(g,l.showcase(),showcaseEnd,label("showcase"),score,panel);
        if (data) {
            for (int i=0;i<MEDALS.length;i++) {
                Medal medal=MEDALS[i];
                boolean got=snapshot.earned(medal);
                Box b=medalCell(l,i);
                g.fill(b.left(),b.top(),b.right(),b.bottom(),got?0x30ffffff:0x50000000);
                trophy(g,b.left()+4,b.top()+4,got);
                var name=font().split(net.minecraft.network.chat.FormattedText.of(label(medal.key)),b.width()-20);
                for (int k=0;k<Math.min(2,name.size());k++) g.text(font(),name.get(k),b.left()+16,b.top()+4+k*9,got?WHITE:TEXT,false);
                long value=snapshot.progress(medal);
                int pixels=(int)((b.width()-8)*Math.min(value,medal.target)/medal.target);
                g.fill(b.left()+4,b.bottom()-5,b.right()-4,b.bottom()-3,0x80000000);
                if (pixels>0) g.fill(b.left()+4,b.bottom()-5,b.left()+4+pixels,b.bottom()-3,got?GREEN:t.accent());
            }
        } else {
            String why=!added?"needBuy":!installed?"needInstall":"unavailable";
            text(g,label(why),36,l.showcase()+19,TEXT,220);
            Box a=l.action();
            if (own) {
                if (!canPlay()) blueButton(g,a,label(added?"view":"browse"),a.contains(mx,py));
                else darkButton(g,a,label("retry"),a.contains(mx,py),LIGHT);
            }
        }

        long play=own?playTicks():c.play();
        int activityEnd=(l.stats()>0?l.stats():l.comments())-GAP;
        block(g,l.activity(),activityEnd,label("recent"),label("hoursTotal",hours(play)),panel);
        if (l.gameRow()!=null) {
            Box r=l.gameRow();
            g.fill(r.left(),r.top(),r.right(),r.bottom(),own && r.contains(mx,py)?0x50ffffff:0x40000000);
            miniIcon(g,r.left()+4,r.top()+5,1.6f);
            String hoursLine=label("hours",hours(play));
            text(g,gameTitle(),r.left()+44,r.top()+6,WHITE,r.width()-52-font().width(hoursLine));
            right(g,hoursLine,r.right()-4,r.top()+6,MUTED);
            int earned=Math.max(0,earnedCount());
            text(g,label("medals")+"  "+earned+" / "+MEDALS.length,r.left()+44,r.top()+19,TEXT,r.width()-50);
            g.fill(r.left()+44,r.top()+33,r.right()-6,r.top()+35,0x60000000);
            if (earned>0) g.fill(r.left()+44,r.top()+33,r.left()+44+(r.width()-50)*earned/MEDALS.length,r.top()+35,t.accent());
        } else text(g,label("noGames"),36,l.activity()+19,MUTED,220);

        if (l.stats()>0) {
            block(g,l.stats(),l.comments()-GAP,label("summary"),"",panel);
            String[] keys={"strikes","mined","upgrades","descents"};
            long[] values={snapshot.strikes(),snapshot.mined(),snapshot.upgrades(),snapshot.descents()};
            for (int i=0;i<4;i++) metric(g,metricCell(l,i),keys[i],values[i],t);
        }

        block(g,l.comments(),commentsEnd,label("comments"),label("count",comments.size()),panel);
        field(g,l.comment(),draft,label("leaveComment"),commenting);
        blueButton(g,l.post(),label("post"),l.post().contains(mx,py));
        commentsEnd=drawComments(g,l.comments()+40,t)+4;

        // Right column.
        int r=TOP;
        int rightEnd=Math.max(l.rightEnd(),commentsEnd);
        g.fill(RIGHT_X,r,RIGHT_R,rightEnd,side);
        if (own) scaled(g,label("online"),RIGHT_X+6,r+5,1.25f,t.accent(),false);
        else text(g,label("onThisPc"),RIGHT_X+6,r+6,MUTED,116);
        sideRow(g,r+22,label("badges"),data?earnedCount()+"":"0",false,mx,py);
        for (int i=0;i<MEDALS.length;i++) trophy(g,RIGHT_X+6+i*16,r+36,data && snapshot.earned(MEDALS[i]));
        sideRow(g,l.games().top(),label("games"),c.owns()?"1":"0",true,mx,py);
        var items=c.inventory();
        sideRow(g,l.inventory().top(),label("inventory"),items.size()+"",true,mx,py);
        for (int i=0;i<Math.min(4,items.size());i++) {
            Looks.Item item=items.get(i);
            Box b=thumb(l,i);
            g.fill(b.left(),b.top(),b.right(),b.bottom(),0x40000000);
            if (item.kind()==Looks.Kind.FRAME) {
                Looks.avatar(g,textures,c.avatar(),c.face(),b.left()+6,b.top()+3,14);
                Looks.frame(g,item.index(),b.left()+6,b.top()+3,14);
            } else Looks.background(g,textures,item.index(),"",b.left()+1,b.top()+1,b.width()-2,b.height()-2);
            if (b.contains(mx,py)) outline(g,b.left(),b.top(),b.right(),b.bottom(),LIGHT);
        }
        if (items.isEmpty()) text(g,label("emptyShort"),RIGHT_X+6,l.thumbs()+6,MUTED,116);
        if (own) text(g,"● "+label("points",profile.points(level)),RIGHT_X+6,r+112,GOLD,116);
        sideRow(g,l.friends(),label("friends"),friends.size()+"",false,mx,py);
        if (friends.isEmpty()) text(g,label("noFriends"),RIGHT_X+6,l.friends()+18,MUTED,116);
        for (int i=0;i<friends.size();i++) {
            Profile.Card f=friends.get(i);
            Box b=friend(l,i);
            if (b.contains(mx,py)) g.fill(b.left(),b.top(),b.right(),b.bottom(),0x30ffffff);
            Looks.avatar(g,textures,f.avatar(),f.face(),b.left()+6,b.top()+2,14);
            String time=label("hours",hours(f.play()));
            text(g,f.display(),b.left()+24,b.top()+5,TEXT,b.width()-34-font().width(time));
            right(g,time,b.right()-5,b.top()+5,MUTED);
        }

        scroll.end(g,PAGE,Math.max(rightEnd,commentsEnd)+6);
    }

    private int commentsEnd=200;

    private void sideRow(GuiGraphicsExtractor g,int y,String caption,String count,boolean link,int mx,int my) {
        Box b=new Box(RIGHT_X,y,RIGHT_R,y+14);
        if (link && b.contains(mx,my)) g.fill(b.left(),b.top(),b.right(),b.bottom(),0x30ffffff);
        int countWidth=count.isEmpty()?0:font().width(count)+8;
        text(g,caption,RIGHT_X+6,y+3,link && b.contains(mx,my)?WHITE:TEXT,116-countWidth);
        if (!count.isEmpty()) right(g,count,RIGHT_R-6,y+3,MUTED);
    }

    private void metric(GuiGraphicsExtractor g,Box b,String key,long value,Looks.Theme t) {
        g.fill(b.left(),b.top(),b.right(),b.bottom(),0x50000000);
        g.fill(b.left(),b.top(),b.left()+2,b.bottom(),t.accent());
        text(g,label(key),b.left()+7,b.top()+4,MUTED,b.width()-10);
        String digits=Long.toString(value);
        StringBuilder grouped=new StringBuilder();
        for (int i=0;i<digits.length();i++) {
            if (i>0 && (digits.length()-i)%3==0) grouped.append(' ');
            grouped.append(digits.charAt(i));
        }
        text(g,grouped.toString(),b.left()+7,b.top()+17,WHITE,b.width()-10);
    }

    private static final DateTimeFormatter WHEN=DateTimeFormatter.ofPattern("dd.MM HH:mm").withZone(ZoneId.systemDefault());

    // Draws the comment list from y and returns the bottom.
    private int drawComments(GuiGraphicsExtractor g,int y,Looks.Theme t) {
        if (comments.isEmpty()) return y+10*wrap(g,label("noComments"),36,y,220,MUTED);
        for (Profile.Comment c:comments) {
            Profile.Card author=cardOf(c.author());
            if (author!=null) Looks.avatar(g,textures,author.avatar(),author.face(),36,y+1,16);
            else g.fill(36,y+1,52,y+17,0xff3a404c);
            String when=WHEN.format(Instant.ofEpochSecond(c.time()));
            String who=author!=null?author.display():c.author();
            text(g,who,58,y,t.accent(),194-font().width(when)-6);
            right(g,when,256,y,MUTED);
            int lines=wrap(g,c.text(),58,y+11,198,TEXT);
            y+=Math.max(20,11+lines*10)+6;
        }
        return y;
    }

    Profile.Card cardOf(String user) {
        for (Profile.Card c:players) if (c.name().equalsIgnoreCase(user)) return c;
        return null;
    }

    // ---------------------------------------------------------------- dialogs and sign-in

    private void drawConfirm(GuiGraphicsExtractor g,int mx,int my) {
        g.fill(6,21,418,214,0xb0000000);
        g.fill(106,76,318,156,BODY);
        g.fill(106,76,318,78,ACCENT);
        text(g,label("purchase")+(library!=null?" · MineID":""),118,86,WHITE,190);
        text(g,gameTitle(),118,102,TEXT,190);
        right(g,Catalog.price(Catalog.MINE.price()),306,102,LIGHT);
        g.fill(118,114,306,115,0xff2a3f52);
        darkButton(g,CANCEL,label("cancel"),CANCEL.contains(mx,my),TEXT);
        greenButton(g,CONFIRM,label("confirm"),CONFIRM.contains(mx,my));
    }

    private void input(GuiGraphicsExtractor g,Font f,Box b,int index,String caption,String value) {
        g.text(f,label(caption),b.left(),b.top()-10,field==index?LIGHT:MUTED,false);
        g.fill(b.left(),b.top(),b.right(),b.bottom(),field==index?0xff32353c:0xff2a2d33);
        if (field==index) g.fill(b.left(),b.bottom()-1,b.right(),b.bottom(),ACCENT);
        g.text(f,value+(field==index && pending==null?"_":""),b.left()+6,b.top()+6,WHITE,false);
    }

    private void drawLogin(GuiGraphicsExtractor g,Font f,int mx,int my) {
        vertical(g,6,21,418,214,0xff1b2838,0xff0e141b);
        g.fill(44,29,380,207,0xff181a21);
        g.fill(44,29,380,31,ACCENT);
        vertical(g,44,31,167,186,0xff213a52,0xff181a21);
        g.pose().pushMatrix();
        g.pose().translate(83,47);
        g.pose().scale(2f,2f);
        icon(g);
        g.pose().popMatrix();
        g.text(f,"S T E A M I N E",63,102,WHITE,false);
        g.text(f,label("localShort"),52,121,LIGHT,false);
        g.text(f,caps(label(register?"register":"login")),176,39,LIGHT,false);
        input(g,f,USER,0,"username",name);
        input(g,f,PIN,1,"pin","*".repeat(pin.length()));
        if (register) input(g,f,REPEAT,2,"repeat","*".repeat(repeat.length()));
        else g.text(f,label("safety"),176,132,MUTED,false);
        darkButton(g,SWITCH,label(register?"login":"register"),SWITCH.contains(mx,my),LIGHT);
        blueButton(g,SUBMIT,pending!=null?"...":label(register?"create":"login"),SUBMIT.contains(mx,my));
        String msg=cooldown>0?label("wait")+" "+((cooldown+19)/20):label(error.isEmpty()?"warning":error);
        g.text(f,f.plainSubstrByWidth(msg,316),52,193,error.isEmpty()?MUTED:RED,false);
    }

    // Draws the 117 x 98 cover with its top-left corner at (x, y).
    static void cover(GuiGraphicsExtractor g,int x,int y,float scale,boolean empty) {
        g.pose().pushMatrix();
        g.pose().translate(x,y);
        g.pose().scale(scale,scale);
        g.pose().translate(-84,-74);
        coverArt(g,empty);
        g.pose().popMatrix();
    }

    private static void coverArt(GuiGraphicsExtractor g,boolean empty) {
        g.fill(84,74,201,172,0xff0f1e32);
        if (empty) {
            for (int y=103;y<=143;y+=20) g.fill(111,y,174,y+3,0xff456788);
            g.fill(136,115,149,118,MINT);
            g.fill(141,110,144,123,MINT);
            return;
        }
        // Cave walls, crystal clusters and a diagonal pickaxe.
        for (int i=0;i<9;i++) {
            int w=7+(i*13)%21;
            g.fill(84,74+i*10,84+w,84+i*10,0xff233f5c);
            g.fill(201-w,82+i*10,201,92+i*10,0xff203751);
        }
        g.fill(84,157,201,172,0xff294665);
        for (int x=94;x<=178;x+=42) {
            g.fill(x,152,x+10,163,0xff239aa6);
            g.fill(x+3,146,x+8,157,MINT);
            g.fill(x+3,146,x+6,150,WHITE);
        }
        for (int i=0;i<9;i++) {
            int x=113+i*5,y=139-i*5;
            g.fill(x,y,x+9,y+9,0xff975437);
            g.fill(x,y,x+6,y+6,0xffffbf63);
        }
        g.fill(129,92,155,102,BLUE);
        g.fill(149,97,163,111,BLUE);
        g.fill(158,106,168,132,BLUE);
        g.fill(129,92,155,96,WHITE);
        g.fill(163,106,168,121,MINT);
        g.fill(112,101,121,104,MINT);
        g.fill(115,98,118,107,MINT);
    }
}
