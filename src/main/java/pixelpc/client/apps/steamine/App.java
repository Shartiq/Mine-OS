package pixelpc.client.apps.steamine;

import pixelpc.steamine.Items;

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
import static pixelpc.BankRules.Product.gold;
import pixelpc.Control;
import pixelpc.client.DesktopApp;
import pixelpc.client.apps.mine.MineStats;
import pixelpc.client.apps.mine.MineStats.Medal;
import pixelpc.client.apps.minecord.ProfileTextures;
import pixelpc.steamine.Profile;
import pixelpc.steamine.Wire;

// Full-window client laid out like a desktop game store: store, library, community and profile.
public final class App implements DesktopApp {
    // Kept for the icon and cover art.
    private static final int INK=0xff1b2838, MINT=0xff66c0f4, BLUE=0xff68c9ff;
    static final int STORE_TAB=0, LIBRARY_TAB=1, COMMUNITY_TAB=2, PROFILE_TAB=3;

    // Header.
    private static final Box STORE=new Box(10,23,60,42), LIBRARY=new Box(62,23,132,42),
        COMMUNITY=new Box(134,23,206,42), STATS=new Box(208,23,270,42), ACCOUNT=new Box(292,24,414,41);
    // Account menu rows under the account button.
    static Box menuRow(int i) { return new Box(276,44+i*15+(i>=3?5:0),414,59+i*15+(i>=3?5:0)); }
    private static final int MENU_ROWS=5;
    // Dropdowns under the header tabs, shown while the mouse is over a tab, like in Steam.
    static final String[][] DROPDOWN={
        {"dropPopular","dropRecommended","dropWishlist","dropCalendar","dropPointsShop","dropNews","dropCharts"},
        {"dropLibraryHome","dropCollections","dropDownloads"},
        {"dropCommunityHome","dropDiscussions","dropWorkshop","market","dropBroadcasts"},
        {"dropActivity","dropProfile","dropFriends","dropGroups","dropContent","dropBadges","dropInventory","dropYearReview"}};
    private static Box tabBox(int t) { return switch (t) { case STORE_TAB -> STORE; case LIBRARY_TAB -> LIBRARY; case COMMUNITY_TAB -> COMMUNITY; default -> STATS; }; }
    static Box dropRow(int t,int i) { int x=tabBox(t).left(); return new Box(x,43+i*13,x+96,56+i*13); }
    private static Box dropArea(int t) { int x=tabBox(t).left(); return new Box(x,40,x+96,44+DROPDOWN[t].length*13); }
    int hoverTab=-1;
    // Store navigation and the featured capsule.
    private boolean programs;
    private static final Box PROGRAMS=new Box(85,46,183,62);
    private static final Box ALL=new Box(12,46,84,62), SEARCH=new Box(186,48,296,61),
        CLEAR=new Box(284,48,296,61), FIND=new Box(296,48,312,61), FAVORITES=new Box(318,46,414,62),
        CAPSULE=new Box(12,78,410,196), PRICE=new Box(326,177,406,193), RESET=new Box(150,132,270,150),
        PREV=new Box(14,124,26,150), NEXT=new Box(238,124,250,150), STORE_VIEW=new Box(6,62,418,200);
    static Box storeRow(int i) { return new Box(12,214+i*40,410,250+i*40); }
    // Library.
    private static final Box PLAY=new Box(126,128,216,145), LIB_STAR=new Box(388,129,407,145),
        LIB_MEDALS=new Box(318,157,407,169), SHOP=new Box(208,132,328,150);
    // Profile.
    private static final Box EDIT=new Box(254,80,390,96), PAGE=new Box(6,44,418,200);
    // Status bar: friends and chat opens the community page.
    private static final Box FRIENDS=new Box(330,201,414,214), DOWNLOADS_BAR=new Box(150,201,290,214);
    // Purchase dialog.
    private static final Box CANCEL=new Box(120,128,206,146), CONFIRM=new Box(218,128,304,146);


    private static final int LEFT=263, RIGHT=262, ENTER=257, KP_ENTER=335;
    private static final int CTRL=2, ALT=4, SUPER=8;
    private final Context context;
    private int tab;
    boolean added, favorite;
    // Store capsule position, library selection, game being bought and game being downloaded.
    int featured;
    Catalog.Entry pick, buying;
    String loadingGame="";
    final Scroll storeScroll=new Scroll();
    final java.util.Map<String,Runnable> launchers=new java.util.HashMap<>();
    final java.util.Map<String,String> records=new java.util.HashMap<>();
    private boolean searching, favoritesOnly, menu;
    private boolean mobileMenu;
    private boolean portrait;
    private Catalog.Entry mobileItem;
    private int mobileOffset;
    GamePage game;
    ProfilePages sub;
    private String query="";

    Account profile;
    private Hub hub=(op,msg)->{};
    private Runnable refresh=()->{};
    private boolean register, confirming;
    boolean installed;
    private int field, download, cooldown;
    private int installTicks=100;
    public void installTime(int ticks) { installTicks=Math.max(1,ticks); }
    private int installedPercent() { return 100-Math.ceilDiv(download*100,installTicks); }
    private String name="", pin="", repeat="";
    String error="";
    private boolean pending;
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
    // MineBank of this desktop: the gold theme, and a nudge to refresh the Emer balance.
    public void bindBank(pixelpc.client.apps.minebank.App bank) { this.bank=bank; }
    public Window window() { return Window.FULL; }
    public void onAccessChanged(Runnable callback) { refresh=callback; }
    public boolean canPlay() { return profile!=null && added && installed; }
    public boolean canPlay(String game) { return profile!=null && profile.owns(game) && profile.installed(game); }
    boolean owns(Catalog.Entry e) { return profile!=null && profile.owns(e.id()); }
    boolean installedGame(Catalog.Entry e) { return profile!=null && profile.installed(e.id()); }
    boolean fav(Catalog.Entry e) { return profile!=null && profile.favorite(e.id()); }

    // Launch callback of a game window on this desktop, and its best result for the library.
    public void bindGame(String game,Runnable open,java.util.function.Supplier<String> record) {
        launchers.put(game,open);
        if (record!=null) recordSources.put(game,record);
    }
    private final java.util.Map<String,java.util.function.Supplier<String>> recordSources=new java.util.HashMap<>();
    pixelpc.PcSpecs specs;
    public void hardware(pixelpc.PcSpecs pc) { specs=pc; installTime(pc.installTicks()); }
    String missing(Catalog.Entry game) {
        return specs==null?"":pixelpc.Edition.software(game.id()).summary(specs);
    }
    private boolean compatible(Catalog.Entry game) {
        if (missing(game).isEmpty()) return true;
        error="incompatible";
        return false;
    }
    public boolean downloading() { return download>0; }
    public boolean signedIn() { return profile!=null; }

    private void resetForm() {
        field=0;
        pin=repeat=error="";
    }

    private void logout() {
        close();
        send("logout",Wire.msg());
        profile=null;
        added=installed=favorite=false;
        name="";
        register=false;
        refresh.run();
    }

    void send(String op,Wire.Msg msg) { hub.send(op,msg); }

    private void submit() {
        if (pending || cooldown>0) return;
        if (!name.matches("[A-Za-z0-9_]{3,16}")) { error="badName"; return; }
        if (!pin.matches("[0-9]{6,8}")) { error="badPin"; return; }
        if (register && !pin.equals(repeat)) { error="mismatch"; return; }
        if (!hub.available()) { error="noServer"; return; }
        String user=name, secret=pin;
        boolean create=register;
        resetForm();
        pending=true;
        send("login",Wire.msg().put("name",user).put("pin",secret).put("register",create?"1":"0"));
    }

    private boolean authKey(int key) {
        if (pending) return true;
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

    List<Catalog.Entry> filtered() {
        var out=new java.util.ArrayList<Catalog.Entry>();
        for (Catalog.Entry e:Catalog.ALL) if ((e.kind()==Catalog.Kind.APP)==programs && e.matches(query) && (!favoritesOnly || fav(e))) out.add(e);
        return out;
    }

    Catalog.Entry featuredEntry() {
        var list=filtered();
        return list.isEmpty()?Catalog.MINE:list.get(Math.floorMod(featured,list.size()));
    }

    void openGame() { openGame(featuredEntry()); }

    void openGame(Catalog.Entry entry) {
        game=new GamePage(this,entry);
        // Ask after the page is current, so an immediate reply finds it.
        game.reload();
        if (players.isEmpty()) send("players",Wire.msg());
    }
    boolean favorite() { return favorite; }
    boolean matches() { return !filtered().isEmpty(); }

    private void resetFilters() {
        programs=false;
        query="";
        favoritesOnly=false;
        searching=false;
    }

    public boolean type(String input) {
        if (funding!=null) { funding.type(input); return true; }
        if (profile==null) {
            if (pending) return true;
            if (field==0 && input.matches("[A-Za-z0-9_]+") && name.length()+input.length()<=16) name+=input;
            if (input.matches("[0-9]+")) {
                if (field==1 && pin.length()+input.length()<=8) pin+=input;
                if (field==2 && repeat.length()+input.length()<=8) repeat+=input;
            }
            return true;
        }
        if (panel.open && panel.type(input)) return true;
        if (editor!=null) return editor.type(input);
        if (game!=null && game.type(input)) return true;
        if (tab==COMMUNITY_TAB && viewing==null && sub==null && community.type(input)) return true;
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
        mobileMenu=false;
        mobileItem=null;
        mobileOffset=0;
        soon=null;
        downloads=false;
        notes.page=false;
        notes.open=false;
        game=null;
        sub=null;
        menu=false;
        storeScroll.reset();
        resetFilters();
        editor=null;
        viewing=null;
        commenting=false;
        scroll.reset();
        tab=Math.max(STORE_TAB,Math.min(PROFILE_TAB,index));
        if (tab==COMMUNITY_TAB) community.open(community.view);
        if (tab==PROFILE_TAB) loadComments();
        if (tab==LIBRARY_TAB || tab==PROFILE_TAB) focus(true);
    }

    private String owner() { return viewing!=null?viewing.name():profile.name(); }

    private void loadComments() {
        if (profile==null) { comments=List.of(); return; }
        send("comments",Wire.msg().put("owner",owner()));
        if (players.isEmpty()) send("players",Wire.msg());
    }

    void openProfile(Profile.Card card) {
        page(PROFILE_TAB);
        if (!card.name().equalsIgnoreCase(profile.name())) {
            viewing=card;
            send("profile",Wire.msg().put("name",card.name()));
        }
        loadComments();
    }

    private void post() {
        if (draft.isBlank()) return;
        send("comment",Wire.msg().put("owner",owner()).put("text",draft));
        draft="";
        commenting=false;
    }

    // ---------------------------------------------------------------- server replies

    // A friend relation and presence as reported by the server.
    record Friend(Profile.Card card,String state,boolean online,long seen,boolean fav) {
        boolean friend() { return state.equals("friend"); }
    }
    List<Friend> friendList=List.of();
    final java.util.Map<String,String> playerState=new java.util.HashMap<>();
    final java.util.Set<String> onlineNow=new java.util.HashSet<>();
    // Server image versions per player ("name:kind" -> hash) and downloaded images.
    private final java.util.Map<String,String> versions=new java.util.HashMap<>();
    private final java.util.Map<String,String> images=new java.util.HashMap<>();
    private final java.util.Set<String> requested=new java.util.HashSet<>();
    Chat chat=new Chat(this);
    Market market=new Market(this);
    final CommunityPage community=new CommunityPage(this);
    final FriendsPanel panel=new FriendsPanel(this);

    void openChat(String name) { community.view=CommunityPage.CHAT; page(COMMUNITY_TAB); chat.open(name); }
    void openCommunity(int view) { community.view=view; page(COMMUNITY_TAB); }

    boolean showingChat() { return tab==COMMUNITY_TAB && viewing==null && sub==null && community.view==CommunityPage.CHAT; }
    boolean showingMarket() { return tab==COMMUNITY_TAB && community.view==CommunityPage.MARKET; }

    public void receive(net.minecraft.network.protocol.common.custom.CustomPacketPayload packet) {
        if (packet instanceof pixelpc.SteaminePacket p) handle(p.op(),Wire.Msg.decode(p.data()));
        // The MineBank balance changed (ATM, transfer, salary): ask Steamine for the fresh wallet.
        if (packet instanceof Control cmd && cmd.action().equals("bankBalance") && profile!=null) send("me",Wire.msg());
    }

    void handle(String op,Wire.Msg m) {
        switch (op) {
            case "login" -> {
                pending=false;
                String status=m.get("status");
                if (status.equals("wait")) { error="wait"; cooldown=(int)m.big("seconds",30)*20; }
                else if (!status.equals("ok")) error=status.equals("signedOut")?"":status;
            }
            case "fund" -> { if (funding!=null) funding.receive(m); }
            case "coinFund" -> { if (funding!=null) funding.coins(m); }
            case "me" -> {
                banked=m.flag("bank");
                boolean first=profile==null;
                if (first) profile=new Account(m);
                else profile.update(m);
                added=profile.owns();
                installed=profile.installed();
                favorite=profile.favorite();
                if (!favorite && favoritesOnly) game=null;
                remember(profile.card(),m.get("av"),m.get("bi"));
                if (first) {
                    register=false;
                    error="";
                    send("players",Wire.msg());
                }
                refresh.run();
            }
            case "players" -> {
                var list=new java.util.ArrayList<Profile.Card>();
                playerState.clear();
                onlineNow.clear();
                for (var row:m.rows()) {
                    Profile.Card c=Wire.card(row);
                    list.add(c);
                    playerState.put(c.name().toLowerCase(Locale.ROOT),Wire.get(row,"friend"));
                    if (Wire.get(row,"online").equals("1")) onlineNow.add(c.name().toLowerCase(Locale.ROOT));
                    remember(c,Wire.get(row,"av"),Wire.get(row,"bi"));
                }
                players=List.copyOf(list);
            }
            case "profile" -> {
                Profile.Card c=Wire.card(m);
                remember(c,m.get("av"),m.get("bi"));
                playerState.put(c.name().toLowerCase(Locale.ROOT),m.get("friend"));
                if (viewing!=null && viewing.name().equalsIgnoreCase(c.name())) viewing=c;
            }
            case "comments" -> { if (profile!=null && m.get("owner").equalsIgnoreCase(owner())) comments=comments(m); }
            case "reviews" -> { if (game!=null && game.game.id().equals(m.get("game"))) game.update(reviews(m)); }
            case "image" -> {
                String data=m.get("data");
                images.put(m.get("name").toLowerCase(Locale.ROOT)+":"+m.get("kind")+":"+(data.isEmpty()?"":Integer.toHexString(data.hashCode())),data);
            }
            case "friends" -> {
                // Relations missing from the new list are gone.
                var before=new java.util.HashMap<String,String>();
                for (Friend f:friendList) before.put(f.card().name().toLowerCase(Locale.ROOT),f.state());
                for (Friend f:friendList) playerState.remove(f.card().name().toLowerCase(Locale.ROOT));
                var list=new java.util.ArrayList<Friend>();
                for (var row:m.rows()) {
                    Profile.Card c=Wire.card(row);
                    remember(c,Wire.get(row,"av"),Wire.get(row,"bi"));
                    list.add(new Friend(c,Wire.get(row,"state"),Wire.get(row,"online").equals("1"),Wire.big(row,"seen",0),Wire.get(row,"fav").equals("1")));
                    playerState.put(c.name().toLowerCase(Locale.ROOT),Wire.get(row,"state"));
                }
                for (Friend f:list)
                    if (f.friend() && "sent".equals(before.get(f.card().name().toLowerCase(Locale.ROOT))))
                        notes.add("noteAccepted",Notifications.FRIENDS,f.card().display());
                friendList=List.copyOf(list);
            }
            case "chat", "message" -> chat.handle(op,m);
            case "codeSent" -> { community.codeMessage="codeSent"; community.codeName=m.get("name"); community.code=""; }
            case "market", "sold" -> {
                market.handle(op,m);
                pixelpc.steamine.Items.Item sold=op.equals("sold")?pixelpc.steamine.Items.item(m.get("item")):null;
                if (sold!=null) notes.add("noteSold",Notifications.MARKET,sold.key(),m.get("buyer"),Long.toString(m.big("price",0)));
            }
            case "saved" -> { if (editor!=null) editor.saved(); }
            case "bought" -> { if (editor!=null) editor.bought(m.flag("ok")); }
            case "error" -> {
                if (funding!=null) { funding.fail(m.get("code")); return; }
                String code=m.get("code");
                if (game!=null && code.startsWith("review")) game.message=code;
                else if (editor!=null && code.equals("denied")) editor.failed("denied");
                else if (showingCommunity() && community.view==CommunityPage.FIND && java.util.Set.of("noCode","ownCode","blockedBy").contains(code))
                    community.codeMessage=code;
                else if (market.open() && java.util.Set.of("badPrice","noMoney","alreadyOwned","sold","ownListing","notOwned").contains(code))
                    market.message=code;
                else error=code;
            }
            default -> {}
        }
    }

    private static List<Profile.Comment> comments(Wire.Msg m) {
        var out=new java.util.ArrayList<Profile.Comment>();
        for (var row:m.rows()) out.add(new Profile.Comment(Wire.big(row,"time",0),Wire.get(row,"author"),Wire.get(row,"text")));
        return List.copyOf(out);
    }

    private static List<Profile.Review> reviews(Wire.Msg m) {
        var out=new java.util.ArrayList<Profile.Review>();
        for (var row:m.rows()) out.add(new Profile.Review(Wire.big(row,"time",0),Wire.get(row,"author"),
            Wire.get(row,"positive").equals("1"),Wire.big(row,"play",0),Wire.get(row,"text")));
        return List.copyOf(out);
    }

    private void remember(Profile.Card c,String av,String bi) {
        String k=c.name().toLowerCase(Locale.ROOT);
        versions.put(k+":av",av);
        versions.put(k+":bi",bi);
        if (!c.avatar().isEmpty()) images.put(k+":av:"+av,c.avatar());
        if (!c.bgImage().isEmpty()) images.put(k+":bi:"+bi,c.bgImage());
    }

    // Custom avatar ("av") or background ("bi") of a player, downloaded on first use.
    String image(Profile.Card c,String kind) {
        String own=kind.equals("av")?c.avatar():c.bgImage();
        if (!own.isEmpty()) return own;
        String k=c.name().toLowerCase(Locale.ROOT);
        String version=versions.getOrDefault(k+":"+kind,"");
        if (version.isEmpty()) return "";
        String cached=images.get(k+":"+kind+":"+version);
        if (cached!=null) return cached;
        if (requested.add(k+":"+kind+":"+version)) send("image",Wire.msg().put("name",c.name()).put("kind",kind));
        return "";
    }

    String friendState(String name) { return playerState.getOrDefault(name.toLowerCase(Locale.ROOT),""); }
    boolean online(String name) {
        if (profile!=null && profile.name().equalsIgnoreCase(name)) return true;
        for (Friend f:friendList) if (f.card().name().equalsIgnoreCase(name)) return f.online();
        return onlineNow.contains(name.toLowerCase(Locale.ROOT));
    }

    private void refreshRecords() {
        recordSources.forEach((id,source)->{
            String value=source.get();
            if (value!=null && !value.isEmpty()) records.put(id,value);
        });
    }

    public void focus(boolean visible) {
        if (!visible) searching=false;
        if (visible) refreshRecords();
        if (visible && (tab==LIBRARY_TAB || tab==PROFILE_TAB) && canPlay() && readStats!=null) {
            snapshot=readStats.get();
            reportMedals();
        }
    }

    private void flushPlay() {
        if (profile==null || unsavedPlay==0) return;
        send("play",Wire.msg().put("ticks",unsavedPlay));
        unsavedPlay=0;
    }

    public void tick(boolean visible) {
        if (funding!=null) funding.tick();
        if (cooldown>0) cooldown--;
        if (editor!=null) editor.tick();
        chat.tick();
        if (download>0 && --download==0) send("install",Wire.msg().put("game",loadingGame));
        // Time is counted while the game window is open on this desktop.
        if (profile!=null && mineOpen!=null && mineOpen.getAsBoolean() && ++unsavedPlay>=1200) flushPlay();
        // Only poll the open game. A closed game's save is read once on focus.
        if (visible && tab==PROFILE_TAB && canPlay() && mineOpen!=null && mineOpen.getAsBoolean() && ++refreshTicks>=20) {
            refreshTicks=0;
            snapshot=readStats.get();
            reportMedals();
        }
    }

    boolean showingStats() { return tab==PROFILE_TAB && editor==null && viewing==null; }
    boolean showingLibrary() { return tab==LIBRARY_TAB; }
    boolean showingCommunity() { return tab==COMMUNITY_TAB; }
    Editor editor() { return editor; }
    Scroll pageScroll() { return scroll; }
    List<Profile.Card> players() { return players; }
    Account profile() { return profile; }
    Profile.Card viewing() { return viewing; }
    List<Profile.Comment> comments() { return comments; }
    long playTicks() { return profile==null?0:profile.play()+unsavedPlay; }

    public App(Context context) {
        this.context=context;
        textures=context!=null?new ProfileTextures():null;
        if (context!=null) {
            device=context.device();
            hub=Hub.remote();
        }
    }

    // Tests and the preview: the server service runs in-process on this folder.
    public App(Path path,UUID id) { this(null); root=path; device=id; hub=Hub.local(path,id,this::handle); }
    void useRoot(Path path) { root=path; hub=Hub.local(path,device,this::handle); }
    public String title() { return "Steamine"; }
    public int background() { return BODY; }
    boolean inLibrary() { return added; }

    public void close() {
        funding=null;
        flushPlay();
        page(STORE_TAB);
        panel.close();
        snapshot=null;
        confirming=false;
        download=0;
        pending=false;
        draft="";
        resetForm();
        if (textures!=null) textures.trim(24);
    }

    public void dispose() { if (textures!=null) textures.trim(0); }

    public boolean scroll(double x,double y,double delta) {
        if (funding!=null) return true;
        if (profile==null || confirming) return false;
        if (panel.open && FriendsPanel.AREA.contains(x,y)) return panel.wheel(x,y,delta);
        if (editor!=null) return editor.wheel(x,y,delta);
        if (game!=null) return GamePage.VIEW.contains(x,y) && game.scroll.wheel(GamePage.VIEW,delta);
        if (tab==COMMUNITY_TAB && viewing==null) return community.wheel(x,y,delta);
        if (tab==STORE_TAB && game==null && STORE_VIEW.contains(x,y)) return storeScroll.wheel(STORE_VIEW,delta);
        if (tab==PROFILE_TAB && PAGE.contains(x,y)) return scroll.wheel(PAGE,delta);
        return false;
    }

    void toggleFavorite(Catalog.Entry e) {
        send("favorite",Wire.msg().put("game",e.id()).put("value",fav(e)?"0":"1"));
    }

    public void click(double x,double y) {
        if (funding!=null) { funding.click(x,y); return; }
        if (bank!=null && profile!=null && !confirming && !menu && !panel.open && !notes.open && error.isEmpty()
                && chat.toastTicks==0 && x>=6 && x<146 && y>=201 && y<214) {
            if (bank.owns(gold)) classic=!classic;
            else bank.checkout(gold);
            return;
        }
        searching=false;
        commenting=false;
        error="";
        if (profile==null) {
            if (pending) return;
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
        if (notes.open) { if (notes.click(x,y)) return; }
        else if (Notifications.BELL.contains(x,y)) { menu=false; notes.toggle(); return; }
        if (panel.open) {
            if (panel.click(x,y)) return;
            panel.close();
            if (FRIENDS.contains(x,y)) return;
        }
        if (menu) {
            menu=false;
            for (int i=0;i<MENU_ROWS;i++) if (menuRow(i).contains(x,y)) { menuAction(i); return; }
            if (!ACCOUNT.contains(x,y)) return;
            return;
        }
        if (hoverTab>=0) {
            int t=hoverTab;
            for (int i=0;i<DROPDOWN[t].length;i++) if (dropRow(t,i).contains(x,y)) { dropAction(t,i); return; }
            hoverTab=-1;
        }
        if (ACCOUNT.contains(x,y)) { menu=true; return; }
        if (FRIENDS.contains(x,y)) { panel.toggle(); return; }
        if (DOWNLOADS_BAR.contains(x,y) && error.isEmpty()) { page(LIBRARY_TAB); downloads=true; return; }
        if (STORE.contains(x,y)) page(STORE_TAB);
        else if (LIBRARY.contains(x,y)) page(LIBRARY_TAB);
        else if (COMMUNITY.contains(x,y)) {
            if (community.view==CommunityPage.CHAT) community.view=CommunityPage.FRIENDS;
            page(COMMUNITY_TAB);
        }
        else if (STATS.contains(x,y)) page(PROFILE_TAB);
        else if (soon!=null || downloads) {}
        else if (notes.page) notes.clickPage(x,y);
        else if (editor!=null) {
            if (editor.click(x,y,Math.max(0,earnedCount()),snapshot)==Editor.CLOSE) editor=null;
        }
        else if (tab==PROFILE_TAB && sub!=null) {
            Profile.Card c=viewing!=null?viewing:profile.card();
            if (!sub.click(x,y,c,viewing==null)) { sub=null; scroll.reset(); }
        }
        else if (tab==PROFILE_TAB) { if (PAGE.contains(x,y)) clickProfile(x,scroll.page(y)); }
        else if (tab==COMMUNITY_TAB) community.click(x,y);
        else if (tab==LIBRARY_TAB) clickLibrary(x,y);
        else if (game!=null) { if (!game.click(x,y)) game=null; }
        else clickStore(x,y);
    }

    private void clickLibrary(double x,double y) {
        Catalog.Entry e=libraryEntry();
        if (e==null) { if (SHOP.contains(x,y)) page(STORE_TAB); return; }
        for (LibRow r:libraryRows()) if (r.entry()!=null && r.box().contains(x,y)) { pick=r.entry(); return; }
        if (PLAY.contains(x,y)) activate();
        else if (LIB_STAR.contains(x,y)) toggleFavorite(e);
        else if (e.medals() && LIB_MEDALS.contains(x,y)) page(PROFILE_TAB);
    }

    FundingDialog funding;
    private boolean banked;
    private void menuAction(int row) {
        switch (row) {
            case 0 -> page(PROFILE_TAB);
            case 1 -> { page(PROFILE_TAB); editor=new Editor(this,Editor.BASIC); }
            case 2 -> {
                if (banked) {
                    funding=new FundingDialog(this);
                    funding.request(0);
                } else { page(PROFILE_TAB); editor=new Editor(this,Editor.SHOP); }
            }
            default -> logout();
        }
    }

    boolean menuOpen() { return menu; }

    // Follows the mouse: a header tab opens its dropdown, which stays while the mouse is on it.
    void hover(double x,double y) {
        if (funding!=null || menu || confirming || profile==null || notes.open) { hoverTab=-1; return; }
        for (int t=STORE_TAB;t<=PROFILE_TAB;t++) if (tabBox(t).contains(x,y)) { hoverTab=t; return; }
        if (hoverTab>=0 && dropArea(hoverTab).contains(x,y)) return;
        hoverTab=-1;
    }

    // Sections that do not exist yet open a "Coming soon" page under the right tab.
    private static final java.util.Set<String> SOON=java.util.Set.of("dropRecommended","dropCalendar","dropNews","dropCharts",
        "dropCollections","dropDiscussions","dropWorkshop","dropBroadcasts","dropActivity","dropGroups","dropContent","dropBadges","dropYearReview");

    private void dropAction(int t,int row) {
        hoverTab=-1;
        String key=DROPDOWN[t][row];
        if (SOON.contains(key)) { page(t); soon=key; return; }
        switch (key) {
            case "dropWishlist" -> { page(STORE_TAB); favoritesOnly=true; }
            case "dropPointsShop" -> { page(PROFILE_TAB); editor=new Editor(this,Editor.SHOP); }
            case "dropDownloads" -> { page(LIBRARY_TAB); downloads=true; }
            case "dropLibraryHome" -> page(LIBRARY_TAB);
            case "dropCommunityHome", "dropFriends" -> openCommunity(CommunityPage.FRIENDS);
            case "market" -> openCommunity(CommunityPage.MARKET);
            case "dropInventory" -> { page(PROFILE_TAB); openSub(ProfilePages.INVENTORY,0); }
            case "dropProfile" -> page(PROFILE_TAB);
            default -> page(STORE_TAB);
        }
    }

    // Placeholder title of a section that is not ready, or null.
    String soon;
    boolean downloads;
    final Notifications notes=new Notifications(this);

    void showNotifications() { page(tab); notes.page=true; }

    private void drawSoon(GuiGraphicsExtractor g) {
        vertical(g,6,44,418,200,0xff1f3a52,0xff131b25);
        g.fill(30,48,394,62,0xff1d6f93);
        g.text(font(),caps(label(soon)),36,51,WHITE,false);
        scaled(g,"Coming soon",212-(int)(font().width("Coming soon")*1.5f/2),104,1.5f,WHITE,false);
        centered(g,label("soonText"),212,124,MUTED);
    }

    private void drawDownloads(GuiGraphicsExtractor g,int mx,int my) {
        g.fill(6,44,418,200,0xff1d2026);
        horizontal(g,6,44,418,96,0xff0e3a6b,0xff0c1118);
        boolean active=download>0;
        String speed=active?String.format(java.util.Locale.ROOT,"%.1f ",240.0/installTicks)+label("mbps"):"0 "+label("bps");
        String[][] stats={{"statNet",speed},{"statMax",speed},{"statDisk",speed}};
        for (int i=0;i<3;i++) {
            int x=222+i*64;
            g.fill(x,50,x+2,56,i<2?ACCENT:GREEN);
            g.text(font(),caps(label(stats[i][0])),x+5,49,TEXT,false);
            g.text(font(),stats[i][1],x+5,59,WHITE,false);
        }
        String next=label("downloadsNext");
        scaled(g,next,12,102,1.25f,WHITE,false);
        int nx=14+(int)(font().width(next)*1.25f);
        g.text(font(),"("+(active?1:0)+")",nx+4,104,MUTED,false);
        g.fill(nx+24,107,300,108,0xff3a3e46);
        right(g,label("autoUpdates"),410,104,MUTED);
        if (!active) { g.text(font(),label("noDownloads"),18,122,TEXT,false); return; }
        Catalog.Entry e=Catalog.get(loadingGame);
        if (e==null) return;
        g.fill(12,118,410,152,0xff2a2f38);
        g.enableScissor(14,120,60,150);
        Covers.cover(g,e.id(),14,120,46f/Covers.W);
        g.disableScissor();
        text(g,e.name(),66,123,WHITE,200);
        int pct=installedPercent();
        g.fill(66,138,330,142,0xff1a1d23);
        g.fill(66,138,66+264*pct/100,142,ACCENT);
        right(g,pct+"%",404,136,TEXT);
        text(g,label("downloading"),66,145,MUTED,200);
    }

    private void drawDropdown(GuiGraphicsExtractor g,int mx,int my) {
        int t=hoverTab;
        Box area=dropArea(t);
        g.fill(area.left()-1,44,area.right()+2,area.bottom()+2,0x88000000);
        g.fill(area.left(),43,area.right(),area.bottom(),0xff3d4450);
        for (int i=0;i<DROPDOWN[t].length;i++) {
            Box b=dropRow(t,i);
            boolean hover=b.contains(mx,my);
            if (hover) g.fill(b.left(),b.top(),b.right(),b.bottom(),0xff4f5564);
            text(g,label(DROPDOWN[t][i]),b.left()+6,b.top()+3,hover?WHITE:TEXT,b.width()-10);
        }
    }

    private void clickStore(double x,double y) {
        if (CLEAR.contains(x,y) && !query.isEmpty()) query="";
        else if (SEARCH.contains(x,y)) searching=true;
        else if (FIND.contains(x,y)) { if (matches()) openGame(); }
        else if (ALL.contains(x,y) || PROGRAMS.contains(x,y)) {
            resetFilters();
            programs=PROGRAMS.contains(x,y);
            featured=0;
            storeScroll.reset();
        }
        else if (FAVORITES.contains(x,y)) favoritesOnly=!favoritesOnly;
        else if (STORE_VIEW.contains(x,y)) {
            double py=storeScroll.page(y);
            var list=filtered();
            if (list.isEmpty()) { if (RESET.contains(x,py)) resetFilters(); return; }
            if (list.size()>1 && PREV.contains(x,py)) featured=Math.floorMod(featured-1,list.size());
            else if (list.size()>1 && NEXT.contains(x,py)) featured=Math.floorMod(featured+1,list.size());
            else if (PRICE.contains(x,py)) activate();
            else if (CAPSULE.contains(x,py)) openGame();
            else for (int i=0;i<list.size();i++) if (storeRow(i).contains(x,py)) { openGame(list.get(i)); return; }
        }
    }

    // Buy button of a store page: open the library for owned games, else confirm the purchase.
    void buyFlow(Catalog.Entry e) {
        if (owns(e)) { pick=e; page(LIBRARY_TAB); }
        else { buying=e; confirming=true; }
    }

    private void buy() {
        confirming=false;
        Catalog.Entry e=buying==null?Catalog.MINE:buying;
        if (profile.wallet()<e.price()) { error="noMoney"; return; }
        send("purchase",Wire.msg().put("game",e.id()));
        pick=e;
        page(LIBRARY_TAB);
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
            Catalog.Entry e=libraryEntry();
            if (e==null) page(STORE_TAB);
            else if (!compatible(e)) return;
            else if (!installedGame(e)) {
                // One download at a time; a click on the running one cancels it.
                if (download>0 && loadingGame.equals(e.id())) download=0;
                else { loadingGame=e.id(); download=installTicks; }
            } else {
                Runnable open=e.medals()?launch:launchers.get(e.id());
                if (open!=null) open.run();
                if (e.medals()) send("launched",Wire.msg());
            }
        } else buyFlow(featuredEntry());
    }

    public boolean key(KeyEvent event) {
        if (funding!=null) { funding.key(event.key()); return true; }
        if ((event.modifiers() & (CTRL | ALT | SUPER))!=0) return false;
        int key=event.key();
        if (profile==null) return authKey(key);
        if (confirming) {
            if (key==256) confirming=false;
            return true;
        }
        if (menu && key==256) { menu=false; return true; }
        if (panel.open && panel.key(key)) return true;
        if (notes.open && key==256) { notes.open=false; return true; }
        if ((soon!=null || downloads || notes.page) && key==256) { page(tab); return true; }
        if (editor!=null) {
            if (editor.key(key)) return true;
            if (key==256) { editor=null; return true; }
            return false;
        }
        if (game!=null && game.key(key)) return true;
        if (tab==COMMUNITY_TAB && viewing==null && sub==null && community.key(key)) return true;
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
                    if (!portrait && matches() && (tab!=LIBRARY_TAB || added)) openGame();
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
            case ENTER, KP_ENTER -> {
                if (!portrait) activate();
            }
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

    public boolean mobileBack() {
        if (confirming) { confirming=false; return true; }
        if (mobileMenu) { mobileMenu=false; return true; }
        if (mobileItem!=null) { mobileItem=null; error=""; return true; }
        if (funding!=null) { funding=null; return true; }
        if (profile!=null && (tab!=STORE_TAB || game!=null || notes.page || downloads || searching || !query.isEmpty())) {
            page(STORE_TAB);
            return true;
        }
        return false;
    }

    private void mobileLogin(pixelpc.client.MobileUI ui) {
        ui.center("S T E A M I N E",96,14,160,1.35f,0xff75cfff);
        String[] fields={name,"*".repeat(pin.length()),"*".repeat(repeat.length())};
        String[] titles={"username","pin","repeat"};
        for (int i=0;i<(register?3:2);i++) {
            int y=37+i*41,index=i;
            ui.text(label(titles[i]),12,y,165,LIGHT);
            ui.card(10,y+11,172,24,field==i?0xff34597d:0xff243344);
            ui.text(fields[i]+(field==i?"_":""),16,y+19,155,WHITE);
            ui.hit(10,y+11,172,24,()->field=index);
        }
        ui.button(10,165,172,26,pending?"...":label(register?"create":"login"),0xff167bbc,this::submit);
        ui.button(10,195,172,22,label(register?"login":"register"),0xff263a51,()->{
            if (!pending) { register=!register; resetForm(); }
        });
        String message=cooldown>0?label("wait")+" "+((cooldown+19)/20):label(error.isEmpty()?"warning":error);
        int y=222;
        for (var line:font().split(net.minecraft.network.chat.Component.literal(message),171)) {
            ui.g.text(font(),line,11,y,error.isEmpty()?MUTED:RED,false);
            y+=10;
        }
    }

    public boolean mobile(pixelpc.client.MobileUI ui) {
        portrait=true;
        int dark=0xff1a2331, tile=0xff283749, blue=0xff146da1;
        if (profile!=null && (funding!=null || notes.page || editor!=null || downloads || soon!=null ||
                game!=null || tab==COMMUNITY_TAB || tab==PROFILE_TAB || panel.open || notes.open)) return false;
        ui.g.fill(0,0,192,252,0xff121b27);
        if (profile==null) { mobileLogin(ui); return true; }
        if (confirming) {
            var item=buying==null?Catalog.MINE:buying;
            ui.center(label("purchase"),96,20,174,1.2f,WHITE);
            Covers.cover(ui.g,item.id(),43,45,.9f);
            ui.center(item.name(),96,142,176,1.1f,WHITE);
            ui.center(Catalog.price(item.price()),96,159,165,1,LIGHT);
            ui.center(label("balance")+" "+money(profile.wallet()),96,173,170,1,MUTED);
            ui.center(missing(item),96,188,180,.85f,RED);
            ui.button(6,211,87,28,label("cancel"),tile,()->confirming=false);
            ui.button(98,211,88,28,label("confirm"),0xff426c27,this::buy);
            return true;
        }
        if (mobileMenu) {
            ui.text(profile.name(),10,10,89,WHITE);
            ui.center(money(profile.wallet()),145,10,88,1,LIGHT);
            String[] keys={"store","library","favorites","notifications","community","chatTab","logout"};
            for (int i=0;i<keys.length;i++) {
                int row=i,y=28+i*27;
                ui.button(6,y,180,25,label(keys[i]),tile,()->{
                    mobileMenu=false;
                    switch (row) {
                        case 0 -> page(STORE_TAB);
                        case 1 -> page(LIBRARY_TAB);
                        case 2 -> { page(STORE_TAB); favoritesOnly=true; }
                        case 3 -> showNotifications();
                        case 4 -> page(COMMUNITY_TAB);
                        case 5 -> openCommunity(CommunityPage.CHAT);
                        default -> logout();
                    }
                });
            }
        } else if (mobileItem!=null) {
            var item=mobileItem;
            ui.button(5,5,28,21,"<",tile,()->mobileItem=null);
            ui.center(item.name(),96,11,116,1.15f,WHITE);
            ui.button(158,5,28,21,fav(item)?"★":"☆",tile,()->toggleFavorite(item));
            Covers.cover(ui.g,item.id(),37,31,1);
            ui.center(item.developer()+"  /  "+item.release(),96,134,168,.85f,LIGHT);
            ui.center(!missing(item).isEmpty()?missing(item):label(item.genre()),96,150,180,1,MUTED);
            boolean busy=download>0 && item.id().equals(loadingGame);
            String action=busy?installedPercent()+"%":!owns(item)?Catalog.price(item.price()):
                installedGame(item)?label("play"):pixelpc.client.MobileUI.tr("download");
            ui.button(8,169,116,28,action,0xff416e26,()->{
                error="";
                if (!owns(item)) buyFlow(item);
                else { page(LIBRARY_TAB); pick=item; mobileItem=item; activate(); }
            });
            ui.button(127,169,58,28,label("details"),tile,()->{page(STORE_TAB);openGame(item);});
        } else {
            ui.button(5,4,115,23,searching || !query.isEmpty()?query+(searching?"_":""):label("search"),tile,()->searching=true);
            ui.button(124,4,63,23,money(profile.wallet()),dark,()->menuAction(2));
            if (tab==STORE_TAB && !favoritesOnly && query.isEmpty()) {
                pixelpc.client.MobileUI.picture(ui.g,1,0,31,192,56);
                ui.g.fill(0,31,192,87,0x7700142e);
                ui.center("S T E A M I N E",96,47,181,1.6f,WHITE);
                ui.center(label("store"),96,68,155,1,0xff98e8ff);
            }
            int top=tab==STORE_TAB && !favoritesOnly && query.isEmpty()?91:36;
            var rows=new java.util.ArrayList<Catalog.Entry>();
            for (var entry:Catalog.ALL) if ((tab!=LIBRARY_TAB || owns(entry)) && entry.matches(query)
                    && (!favoritesOnly || fav(entry))) rows.add(entry);
            mobileOffset=Math.clamp(mobileOffset,0,Math.max(0,rows.size()-3));
            ui.wheel=delta->mobileOffset-=(int)Math.signum(delta);
            if (rows.isEmpty()) ui.center(label(tab==LIBRARY_TAB?"library":"search")+"  ·  0",96,108,170,1,MUTED);
            for (int i=0;i<3 && i+mobileOffset<rows.size();i++) {
                var item=rows.get(i+mobileOffset);
                int y=top+i*39;
                ui.card(5,y,182,36,tile);
                Covers.cover(ui.g,item.id(),8,y+2,.32f);
                ui.text(item.name(),51,y+5,131,WHITE);
                String sub=installedGame(item)?label("play"):owns(item)?pixelpc.client.MobileUI.tr("download"):Catalog.price(item.price());
                ui.text(sub,51,y+20,130,0xffa4db78);
                ui.hit(5,y,182,36,()->{ searching=false; mobileItem=item; error=""; });
            }
        }
        if (!error.isEmpty()) ui.center(label(error),96,214,178,.9f,RED);
        ui.button(3,227,57,23,label("store"),tab==STORE_TAB && !mobileMenu?blue:dark,()->page(STORE_TAB));
        ui.button(62,227,76,23,label("library"),tab==LIBRARY_TAB && !mobileMenu?blue:dark,()->page(LIBRARY_TAB));
        ui.button(140,227,49,23,pixelpc.client.MobileUI.tr("menu"),mobileMenu?blue:dark,()->{searching=false;mobileMenu=!mobileMenu;});
        return true;
    }

    public void render(GuiGraphicsExtractor g,int mx,int my) {
        if (profile==null) { drawLogin(g,font(),mx,my); return; }
        if (mx>=0) hover(mx,my);
        drawHeader(g,mx,my);
        if (soon!=null) drawSoon(g);
        else if (notes.page) notes.drawPage(g,mx,my);
        else if (downloads) drawDownloads(g,mx,my);
        else if (editor!=null) editor.render(g,mx,my,Math.max(0,earnedCount()),snapshot,textures);
        else if (tab==PROFILE_TAB && sub!=null) sub.render(g,mx,my,viewing!=null?viewing:profile.card(),viewing==null);
        else if (tab==PROFILE_TAB) drawProfile(g,mx,my);
        else if (tab==COMMUNITY_TAB) community.render(g,mx,my);
        else if (tab==LIBRARY_TAB) drawLibrary(g,mx,my);
        else if (game!=null) game.render(g,mx,my);
        else drawStore(g,mx,my);
        drawStatusBar(g,mx,my);
        if (panel.open) panel.render(g,mx,my);
        if (hoverTab>=0) drawDropdown(g,mx,my);
        if (notes.open) notes.drawDropdown(g,mx,my);
        if (menu) drawMenu(g,mx,my);
        if (confirming) drawConfirm(g,mx,my);
        if (funding!=null) funding.draw(g,mx,my,profile.wallet());
    }

    private void drawHeader(GuiGraphicsExtractor g,int mx,int my) {
        Profile.Card me=profile.card();
        g.fill(6,21,418,44,goldTheme()?0xff443420:HEADER);
        if (goldTheme()) g.fill(6,42,418,44,GOLD);
        tab(g,STORE,caps(label("store")),tab==STORE_TAB,mx,my);
        tab(g,LIBRARY,caps(label("library")),tab==LIBRARY_TAB,mx,my);
        tab(g,COMMUNITY,caps(label("community")),tab==COMMUNITY_TAB,mx,my);
        tab(g,STATS,caps(me.display()),tab==PROFILE_TAB,mx,my);
        notes.drawBell(g,mx,my);
        boolean hover=ACCOUNT.contains(mx,my) || menu;
        g.fill(ACCOUNT.left(),ACCOUNT.top(),ACCOUNT.right(),ACCOUNT.bottom(),hover?0xff3d4450:0xff2a2f38);
        Looks.avatar(g,textures,image(me,"av"),me.face(),ACCOUNT.left()+3,ACCOUNT.top()+3,11);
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
        String[] rows={label("menuProfile"),label("menuAccount")+" ",label(banked?"fundAdd":"menuWallet")+" ",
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
        String notice=chat.toastTicks>0?chat.notice():"";
        if (!notice.isEmpty() && error.isEmpty()) text(g,"✉ "+notice,12,204,GOLD,200);
        else if (bank!=null && error.isEmpty()) {
            String offer=bank.owns(gold)?(classic?"★ Gold":"◀ Classic"):"★ Gold    •    8 Ɛ";
            text(g,offer,12,204,mx>=6 && mx<146 && my>=201?WHITE:GOLD,130);
        } else text(g,hint,12,204,error.isEmpty()?MUTED:RED,error.isEmpty()?110:200);
        if (download>0) {
            String state=label("loading")+"  "+installedPercent()+"%";
            g.fill(150,206,220,209,0xff2a3a4a);
            g.fill(150,206,150+70*installedPercent()/100,209,ACCENT);
            text(g,state,226,204,TEXT,136);
        } else if (error.isEmpty() && notice.isEmpty()) {
            String state=fit(label("downloads"),180);
            int x=218-font().width(state)/2;
            g.fill(x-12,204,x-4,205,MUTED);
            g.fill(x-9,206,x-7,208,MUTED);
            g.fill(x-12,210,x-4,211,MUTED);
            g.text(font(),state,x,204,MUTED,false);
        }
        boolean hover=FRIENDS.contains(mx,my) || panel.open;
        if (hover) g.fill(FRIENDS.left(),FRIENDS.top(),FRIENDS.right(),FRIENDS.bottom(),0xff2a2f38);
        int unread=chat.unreadTotal();
        String friends=label("friendsChat")+(unread>0?" ("+unread+")":"");
        g.text(font(),friends,FRIENDS.right()-14-font().width(friends),FRIENDS.top()+3,hover?WHITE:MUTED,false);
        g.fill(FRIENDS.right()-10,FRIENDS.top()+3,FRIENDS.right()-4,FRIENDS.top()+10,hover?WHITE:MUTED);
        g.fill(FRIENDS.right()-9,FRIENDS.top()+4,FRIENDS.right()-5,FRIENDS.top()+6,BAR);
    }

    // ---------------------------------------------------------------- store

    private void drawStore(GuiGraphicsExtractor g,int mx,int my) {
        vertical(g,6,44,418,200,0xff1f3a52,BODY);
        int py=storeScroll.mouse(STORE_VIEW,mx,my);
        storeScroll.begin(g,STORE_VIEW);
        int bottom=drawStorePage(g,mx,py);
        storeScroll.end(g,STORE_VIEW,bottom+6);
        // Store navigation, painted over the page.
        vertical(g,ALL.left()-2,46,414,62,NAV,NAV_DARK);
        if ((!programs && !favoritesOnly) || ALL.contains(mx,my)) g.fill(ALL.left(),46,ALL.right(),62,0xff3b78a5);
        centered(g,label("allGames"),new Box(ALL.left(),46,ALL.right(),62),WHITE);
        if (programs || PROGRAMS.contains(mx,my)) g.fill(85,46,183,62,0xff3b78a5);
        centered(g,label("programs"),PROGRAMS,WHITE);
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
    }

    private int drawStorePage(GuiGraphicsExtractor g,int mx,int my) {
        g.text(font(),label("featured"),12,67,WHITE,false);
        var list=filtered();
        if (list.isEmpty()) {
            g.fill(12,78,410,196,0xff15212d);
            centered(g,label("noResults"),210,100,WHITE);
            centered(g,label("tryAgain"),210,114,MUTED);
            darkButton(g,RESET,label("reset"),RESET.contains(mx,my),LIGHT);
            return 196;
        }
        Catalog.Entry e=featuredEntry();
        if (list.size()>1) right(g,(featured%list.size()+1)+" / "+list.size(),410,67,MUTED);
        boolean hover=CAPSULE.contains(mx,my) && !PRICE.contains(mx,my) && !PREV.contains(mx,my) && !NEXT.contains(mx,my);
        vertical(g,12,78,252,196,0xff0c1a2b,0xff19324b);
        for (int i=0;i<12;i++) {
            int w=8+(i*17)%30;
            g.fill(12,78+i*10,12+w,88+i*10,0xff1b3550);
            g.fill(252-w,82+i*10,252,92+i*10,0xff18304a);
        }
        Covers.cover(g,e.id(),62,78,1.2f);
        if (hover) g.fill(12,78,252,79,LIGHT);
        if (list.size()>1) {
            for (Box b:new Box[]{PREV,NEXT}) {
                g.fill(b.left(),b.top(),b.right(),b.bottom(),b.contains(mx,my)?0xa0000000:0x60000000);
                centered(g,b==PREV?"‹":"›",b,WHITE);
            }
        }
        vertical(g,252,78,410,196,hover?0xff2d5272:0xff24425d,0xff15283a);
        scaled(g,e.name(),260,84,1.25f,WHITE,false);
        text(g,label(e.genre())+"  ·  "+label(e.tags()[0]),260,98,LIGHT,146);
        int[][] crops={{-4,-6},{-40,-30},{-8,-48},{-36,-56}};
        for (int i=0;i<4;i++) {
            int x=260+i%2*73, y=110+i/2*26;
            g.fill(x,y,x+69,y+22,0xff0e1c2b);
            g.enableScissor(x,y,x+69,y+22);
            Covers.cover(g,e.id(),x+crops[i][0],y+crops[i][1],1f);
            g.disableScissor();
            outline(g,x,y,x+69,y+22,0x40ffffff);
        }
        if (fav(e)) text(g,"★ "+label("favorites"),260,165,GOLD,140);
        else text(g,label(e.about()[0]),260,165,MUTED,140);
        boolean priceHover=PRICE.contains(mx,my);
        g.fill(PRICE.left(),PRICE.top(),PRICE.right(),PRICE.bottom(),priceHover?0xff3d4450:0xff1c1f24);
        centered(g,owns(e)?label("owned"):Catalog.price(e.price()),PRICE,owns(e)?LIGHT:WHITE);
        // Every matching game below the capsule.
        g.text(font(),caps(label(programs?"programs":"allGames"))+" ("+list.size()+")",12,204,MUTED,false);
        for (int i=0;i<list.size();i++) {
            Catalog.Entry it=list.get(i);
            Box r=storeRow(i);
            g.fill(r.left(),r.top(),r.right(),r.bottom(),r.contains(mx,my)?0xff2a4a66:0xff16283a);
            g.fill(r.left()+3,r.top()+3,r.left()+43,r.top()+33,0xff0f1e32);
            g.enableScissor(r.left()+3,r.top()+3,r.left()+43,r.top()+33);
            Covers.cover(g,it.id(),r.left()+3,r.top()+3,40f/Covers.W);
            g.disableScissor();
            text(g,it.name(),r.left()+50,r.top()+6,WHITE,220);
            text(g,label(it.genre())+" · "+label(it.kind()==Catalog.Kind.GAME?"kindGameOne":"kindAppOne")+" · "+label(it.tags()[0]),
                r.left()+50,r.top()+19,MUTED,220);
            String price=owns(it)?label("owned"):Catalog.price(it.price());
            int pw=font().width(price)+10;
            g.fill(r.right()-6-pw,r.top()+10,r.right()-6,r.top()+26,owns(it)?0xff2f4459:0xff1c1f24);
            centered(g,price,new Box(r.right()-6-pw,r.top()+10,r.right()-6,r.top()+26),owns(it)?LIGHT:WHITE);
        }
        return storeRow(list.size()-1).bottom();
    }

    // ---------------------------------------------------------------- library

    // Owned games in sidebar order: favourites first, then the whole collection.
    record LibRow(Catalog.Entry entry,int y,String header) {
        Box box() { return new Box(8,y,116,y+13); }
    }

    List<LibRow> libraryRows() {
        var out=new java.util.ArrayList<LibRow>();
        var owned=new java.util.ArrayList<Catalog.Entry>();
        for (Catalog.Entry e:Catalog.ALL) if (owns(e)) owned.add(e);
        var stars=owned.stream().filter(this::fav).toList();
        int y=50;
        if (!stars.isEmpty()) {
            out.add(new LibRow(null,y,"favorites:"+stars.size()));
            y+=10;
            for (Catalog.Entry e:stars) { out.add(new LibRow(e,y,null)); y+=15; }
            y+=4;
        }
        for (var kind:Catalog.Kind.values()) {
            var group=owned.stream().filter(e->e.kind()==kind).toList();
            if (group.isEmpty()) continue;
            out.add(new LibRow(null,y,(kind==Catalog.Kind.APP?"programs:":"collection:")+group.size()));
            y+=10;
            for (Catalog.Entry e:group) { out.add(new LibRow(e,y,null)); y+=15; }
        }
        return out;
    }

    // The game shown in the library: the picked one if still owned, else the first owned.
    Catalog.Entry libraryEntry() {
        if (pick!=null && owns(pick)) return pick;
        for (Catalog.Entry e:Catalog.ALL) if (owns(e)) return e;
        return null;
    }

    private void drawLibrary(GuiGraphicsExtractor g,int mx,int my) {
        g.fill(6,44,418,200,LIB_BG);
        g.fill(6,44,118,200,SIDEBAR);
        g.fill(118,44,119,200,0xff15171b);
        Catalog.Entry e=libraryEntry();
        for (LibRow r:libraryRows()) {
            if (r.entry()==null) {
                String[] h=r.header().split(":");
                text(g,caps(label(h[0]))+" ("+h[1]+")",12,r.y(),MUTED,104);
                continue;
            }
            Box b=r.box();
            boolean active=e!=null && r.entry()==e;
            if (active || b.contains(mx,my)) g.fill(b.left(),b.top(),b.right(),b.bottom(),active?0xff3d4450:0xff2d323b);
            g.fill(11,b.top()+2,20,b.top()+11,0xff0f1e32);
            g.enableScissor(11,b.top()+2,20,b.top()+11);
            Covers.cover(g,r.entry().id(),11,b.top()+2,9f/Covers.W*1.3f);
            g.disableScissor();
            boolean ready=installedGame(r.entry());
            text(g,r.entry().name(),24,b.top()+3,ready?WHITE:0xffa0a8b0,90);
        }
        if (e==null) {
            text(g,label("empty"),12,62,0xff5d656e,104);
            centered(g,label("empty"),268,100,WHITE);
            centered(g,label("hint"),268,114,MUTED);
            blueButton(g,SHOP,label("browse"),SHOP.contains(mx,my));
            return;
        }
        boolean ready=installedGame(e);
        boolean loading=download>0 && loadingGame.equals(e.id());
        vertical(g,119,44,418,122,0xff0b1626,0xff1c3550);
        for (int i=0;i<8;i++) {
            int w=10+(i*23)%40;
            g.fill(119,44+i*10,119+w,54+i*10,0xff172c44);
        }
        Covers.cover(g,e.id(),318,47,.72f);
        scaled(g,e.name(),128,96,2f,WHITE,true);
        vertical(g,119,122,418,151,0xff23272e,0xff1a1d22);
        if (!missing(e).isEmpty()) {
            g.fill(PLAY.left(),PLAY.top(),PLAY.right(),PLAY.bottom(),0xff593541);
            centered(g,label("requirements"),PLAY,WHITE);
        } else if (loading) {
            g.fill(PLAY.left(),PLAY.top(),PLAY.right(),PLAY.bottom(),0xff102134);
            g.fill(PLAY.left(),PLAY.top(),PLAY.left()+PLAY.width()*installedPercent()/100,PLAY.bottom(),0xff146da1);
            centered(g,installedPercent()+"%   "+label("cancel"),PLAY,PLAY.contains(mx,my)?RED:WHITE);
        } else if (ready) greenButton(g,PLAY,"▶  "+caps(label(e.kind()==Catalog.Kind.APP?"launchProgram":"play")),PLAY.contains(mx,my));
        else blueButton(g,PLAY,label("download"),PLAY.contains(mx,my));
        if (ready && e.medals()) {
            g.text(font(),caps(label("played")),224,129,MUTED,false);
            g.text(font(),label("hours",hours(playTicks())),224,139,WHITE,false);
        } else if (ready) {
            g.text(font(),caps(label("record")),224,129,MUTED,false);
            g.text(font(),records.getOrDefault(e.id(),"—"),224,139,WHITE,false);
        } else {
            g.text(font(),caps(label("status")),224,129,MUTED,false);
            text(g,label(loading?"loading":"notInstalled"),224,139,TEXT,70);
        }
        boolean starHover=LIB_STAR.contains(mx,my);
        g.fill(LIB_STAR.left(),LIB_STAR.top(),LIB_STAR.right(),LIB_STAR.bottom(),starHover?0xff3d4450:0xff2a2f38);
        g.text(font(),fav(e)?"★":"☆",LIB_STAR.left()+6,LIB_STAR.top()+4,fav(e)?GOLD:starHover?WHITE:MUTED,false);
        if (!missing(e).isEmpty()) {
            g.fill(126,156,410,196,SIDEBAR);
            text(g,label("incompatible"),132,163,RED,272);
            text(g,missing(e),132,179,WHITE,272);
            return;
        }
        if (!e.medals()) {
            g.fill(126,156,410,196,SIDEBAR);
            g.text(font(),label("aboutGame"),132,160,WHITE,false);
            text(g,label(e.about()[1]),132,172,TEXT,272);
            text(g,label(e.about()[2]),132,183,MUTED,272);
            return;
        }
        int earned=earnedCount();
        g.text(font(),caps(label("medals")),300,129,MUTED,false);
        g.text(font(),earned<0?"—":earned+" / "+MEDALS.length,300,139,WHITE,false);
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

    // Tells the server which achievements the local Deep Dig save has, for other players.
    private void reportMedals() {
        if (snapshot==null || profile==null) return;
        int mask=0;
        for (int i=0;i<MEDALS.length;i++) if (snapshot.earned(MEDALS[i])) mask|=1<<i;
        if (mask!=profile.card().medals()) send("medals",Wire.msg().put("mask",mask));
    }

    // Achievement of a profile: the live local save for the own profile, the reported set otherwise.
    private boolean medal(Profile.Card c,boolean own,int i) {
        return own?snapshot!=null && snapshot.earned(MEDALS[i]):c.earned(i);
    }

    private int level(Profile.Card c,boolean own) { return own?Math.max(0,earnedCount()):c.level(); }

    int earnedCount() {
        if (snapshot==null) return -1;
        int count=0;
        for (Medal medal:MEDALS) if (snapshot.earned(medal)) count++;
        return count;
    }

    // ---------------------------------------------------------------- community

    // ---------------------------------------------------------------- profile

    // One long page like a store profile: header, then a left column of blocks
    // (achievement showcase, recent activity, totals, comments) and a right column.
    // Positions depend only on data, so clicks work without a font.
    record Layout(int showcase,int activity,int stats,int comments,Box action,Box gameRow,Box comment,Box post,
                  Box games,Box inventory,int thumbs,int friends,int rightEnd) {}

    private static final int LEFT_X=30, LEFT_R=262, RIGHT_X=266, RIGHT_R=394, TOP=108, GAP=6;

    private boolean hasData() { return canPlay() && snapshot!=null; }

    Layout layout(Profile.Card c,boolean own,int friends) {
        boolean data=!own || hasData();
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
        if (own && data) { stats=y; y+=18+2*34; y+=GAP; }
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

    // Friends shown in a profile's side column: the real friend list for the own profile.
    private List<Profile.Card> friends(Profile.Card c) {
        var out=new java.util.ArrayList<Profile.Card>();
        if (profile!=null && c.name().equalsIgnoreCase(profile.name()))
            for (Friend f:friendList) if (f.state().equals("friend")) out.add(f.card());
        return out;
    }

    // Header button on another player's profile.
    private String friendLabel(Profile.Card c) {
        return switch (friendState(c.name())) {
            case "friend" -> label("sendMessage");
            case "sent" -> label("requestSent");
            case "received" -> label("acceptRequest");
            default -> "+ "+label("addFriendLong");
        };
    }

    private void friendAction(Profile.Card c) {
        switch (friendState(c.name())) {
            case "friend" -> { community.view=CommunityPage.CHAT; page(COMMUNITY_TAB); chat.open(c.name()); }
            case "sent" -> {}
            case "received" -> send("friend",Wire.msg().put("name",c.name()).put("action","accept"));
            default -> send("friend",Wire.msg().put("name",c.name()).put("action","add"));
        }
    }

    private void clickProfile(double x,double y) {
        boolean own=viewing==null;
        Profile.Card c=own?profile.card():viewing;
        var friends=friends(c);
        Layout l=layout(c,own,friends.size());
        if (EDIT.contains(x,y)) {
            if (own) editor=new Editor(this,Editor.BASIC);
            else friendAction(c);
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
        Looks.background(g,textures,c.bg(),image(c,"bi"),6,44,412,156);
        int py=scroll.mouse(PAGE,mx,my);
        scroll.begin(g,PAGE);

        // Header.
        g.fill(LEFT_X,48,RIGHT_R,104,panel);
        Looks.avatar(g,textures,image(c,"av"),c.face(),36,52,48);
        Looks.frame(g,c.frame(),36,52,48);
        scaled(g,fit(c.display(),104),92,54,1.5f,WHITE,false);
        String about=c.about().isEmpty()?(own?label("noAbout"):"@"+c.name()):c.about();
        var lines=font().split(net.minecraft.network.chat.FormattedText.of(about),156);
        for (int i=0;i<Math.min(2,lines.size());i++) g.text(font(),lines.get(i),92,70+i*10,c.about().isEmpty()?MUTED:TEXT,false);
        if (c.badge()>=0) {
            trophy(g,92,92,true);
            text(g,label(MEDALS[c.badge()].key),104,93,GOLD,146);
        }
        int level=level(c,own);
        String levelText=label("level");
        scaled(g,levelText,254,55,1.25f,WHITE,false);
        ring(g,258+(int)(font().width(levelText)*1.25f),51,level);
        if (own) darkButton(g,EDIT,label("editProfile"),EDIT.contains(mx,py),TEXT);
        else if (friendState(c.name()).equals("")) greenButton(g,EDIT,friendLabel(c),EDIT.contains(mx,py));
        else darkButton(g,EDIT,friendLabel(c),EDIT.contains(mx,py),friendState(c.name()).equals("sent")?MUTED:TEXT);

        // Left column.
        boolean data=!own || hasData();
        int showcaseEnd=l.activity()-GAP;
        String score=data?level(c,own)+" / "+MEDALS.length:"";
        block(g,l.showcase(),showcaseEnd,label("showcase"),score,panel);
        if (data) {
            for (int i=0;i<MEDALS.length;i++) {
                Medal medal=MEDALS[i];
                boolean got=medal(c,own,i);
                Box b=medalCell(l,i);
                g.fill(b.left(),b.top(),b.right(),b.bottom(),got?0x30ffffff:0x50000000);
                trophy(g,b.left()+4,b.top()+4,got);
                var name=font().split(net.minecraft.network.chat.FormattedText.of(label(medal.key)),b.width()-20);
                for (int k=0;k<Math.min(2,name.size());k++) g.text(font(),name.get(k),b.left()+16,b.top()+4+k*9,got?WHITE:TEXT,false);
                long value=own?snapshot.progress(medal):got?medal.target:0;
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
            int earned=level(c,own);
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
        else if (online(c.name())) scaled(g,label("online"),RIGHT_X+6,r+5,1.25f,t.accent(),false);
        else scaled(g,label("offline"),RIGHT_X+6,r+5,1.25f,MUTED,false);
        sideRow(g,r+22,label("badges"),data?level(c,own)+"":"0",false,mx,py);
        for (int i=0;i<MEDALS.length;i++) trophy(g,RIGHT_X+6+i*16,r+36,data && medal(c,own,i));
        sideRow(g,l.games().top(),label("games"),c.owns()?"1":"0",true,mx,py);
        var items=c.inventory();
        sideRow(g,l.inventory().top(),label("inventory"),items.size()+"",true,mx,py);
        for (int i=0;i<Math.min(4,items.size());i++) {
            Items.Item item=items.get(i);
            Box b=thumb(l,i);
            g.fill(b.left(),b.top(),b.right(),b.bottom(),0x40000000);
            if (item.kind()==Items.Kind.FRAME) {
                Looks.avatar(g,textures,image(c,"av"),c.face(),b.left()+6,b.top()+3,14);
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
            Looks.avatar(g,textures,image(f,"av"),f.face(),b.left()+6,b.top()+2,14);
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
            if (author!=null) Looks.avatar(g,textures,image(author,"av"),author.face(),36,y+1,16);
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
        g.text(font(),label("purchase"),118,86,WHITE,false);
        Catalog.Entry e=buying==null?Catalog.MINE:buying;
        String price=Catalog.price(e.price());
        text(g,e.name(),118,102,TEXT,180-font().width(price));
        right(g,price,306,102,LIGHT);
        if (e.price()>0) right(g,label("balance")+" "+money(profile.wallet()),306,120,profile.wallet()>=e.price()?MUTED:RED);
        if (!missing(e).isEmpty()) {
            g.fill(106,47,318,76,0xff482e3a);
            text(g,label("incompatible"),116,52,0xffffbba3,193);
            text(g,missing(e),116,64,WHITE,193);
        }
        g.fill(118,114,306,115,0xff2a3f52);
        darkButton(g,CANCEL,label("cancel"),CANCEL.contains(mx,my),TEXT);
        greenButton(g,CONFIRM,label("confirm"),CONFIRM.contains(mx,my));
    }

    private void input(GuiGraphicsExtractor g,Font f,Box b,int index,String caption,String value) {
        g.text(f,label(caption),b.left(),b.top()-10,field==index?LIGHT:MUTED,false);
        g.fill(b.left(),b.top(),b.right(),b.bottom(),field==index?0xff32353c:0xff2a2d33);
        if (field==index) g.fill(b.left(),b.bottom()-1,b.right(),b.bottom(),ACCENT);
        g.text(f,value+(field==index && !pending?"_":""),b.left()+6,b.top()+6,WHITE,false);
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
        blueButton(g,SUBMIT,pending?"...":label(register?"create":"login"),SUBMIT.contains(mx,my));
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
