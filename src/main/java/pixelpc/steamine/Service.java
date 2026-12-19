package pixelpc.steamine;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.Executor;

// Server side of Steamine. Accounts, licenses, profiles, comments, reviews, friends, chat
// and the market live here, in one folder of the world. Transport-agnostic: the network
// binding (and tests) pass in clients and executors. All state changes run on "main".
public final class Service {
    public interface Client {
        UUID player();
        UUID device();
        default boolean supports(String id) { return true; }
        void send(String op,Wire.Msg msg);
    }

    // MineBank behind Steamine: the store credit of the MineID signed in on the player's desktop.
    // Without one (tests, preview, no MineID) the Steamine account's own wallet is used.
    public record Funding(long bank,long credit,long revision,String status) {}
    public interface Wallet {
        default java.util.concurrent.CompletableFuture<pixelpc.Bimine.Funding> coinFund(
                UUID account,int coin,long amount,long revision,long key) {
            return java.util.concurrent.CompletableFuture.failedFuture(new UnsupportedOperationException());
        }
        java.util.concurrent.CompletableFuture<Funding> fund(UUID account,long amount,long revision);
        UUID account(UUID player);
        // Adds delta (negative to charge). Completes with the new balance, or -1 if refused.
        java.util.concurrent.CompletableFuture<Long> pay(UUID account,long delta);
    }

    public static final int CHAT=200, CHAT_KEPT=200, MAX_PRICE=1_000_000_00;
    private static final int MAX_FAILURES=5;
    private static final long COOLDOWN_MS=30_000;

    private final Path root;
    private final Executor slow, main;
    private final Map<UUID,Session> sessions=new LinkedHashMap<>();
    // One live object per account, shared by every session that uses it.
    private final Map<String,Profile> loaded=new HashMap<>();

    private static final class Session {
        Client client;
        Profile profile;
        boolean pending;
        // Steamine credit of this MineID, its last known balance and a payment in flight.
        UUID account;
        long balance=-1;
        boolean paying;
        int failures;
        long cooldown;
    }

    public Service(Path root,Executor slow,Executor main) {
        this.root=root;
        this.slow=slow;
        this.main=main;
    }

    public Path root() { return root; }

    private record Purchase(Profile profile,String game) {}
    private final Set<Purchase> pendingPurchases=new HashSet<>();
    private Wallet bank;
    public void bank(Wallet wallet) { bank=wallet; }

    private boolean banked(Session s) { return bank!=null && s.account!=null; }

    private long wallet(Session s) { return banked(s)?Math.max(0,s.balance):s.profile.wallet(); }

    // Reads the store balance again and sends fresh private state.
    private void balance(Session s) {
        if (!banked(s)) { me(s); return; }
        bank.pay(s.account,0).whenComplete((value,error)->main.execute(()->{
            if (error==null && value>=0) s.balance=value;
            if (s.profile!=null) me(s);
        }));
    }

    private void coinFund(Session s,Wire.Msg msg) {
        if (!banked(s) || !s.account.equals(bank.account(s.client.player()))) { error(s,"denied"); return; }
        if (s.paying) { error(s,"busy"); return; }
        long amount=msg.big("amount",-1),revision=msg.big("revision",-1),key=msg.big("key",-1);
        int coin=msg.num("coin",-1);
        if (amount<0 || coin<0 || coin>=pixelpc.Bimine.Coin.values().length ||
                amount>0 && (revision<0 || key<=0)) { error(s,"invalidSum"); return; }
        var profile=s.profile;
        UUID id=s.account;
        s.paying=true;
        bank.coinFund(id,coin,amount,revision,key).whenComplete((result,failure)->main.execute(()->{
            s.paying=false;
            if (s.profile!=profile || !id.equals(s.account) || sessions.get(s.client.player())!=s ||
                    !id.equals(bank.account(s.client.player()))) return;
            if (failure!=null) { error(s,"io"); return; }
            for (Session other:sessions.values()) if (id.equals(other.account) && other.profile!=null) {
                other.balance=result.balance();
                me(other);
            }
            Wire.Msg reply=Wire.msg().put("status",result.status()).put("revision",result.revision());
            for (int i=0;i<result.keys().length;i++)
                reply.put("k"+i,result.keys()[i]).put("h"+i,result.quantities()[i]);
            s.client.send("coinFund",reply);
        }));
    }

    private void fund(Session s,Wire.Msg msg) {
        if (!banked(s) || !s.account.equals(bank.account(s.client.player()))) { error(s,"denied"); return; }
        if (s.paying) { error(s,"busy"); return; }
        long amount=msg.big("amount",-1), revision=msg.big("revision",-1);
        if (amount<0 || (amount>0 && revision<0)) { error(s,"invalidSum"); return; }
        var profile=s.profile;
        UUID id=s.account;
        s.paying=true;
        bank.fund(id,amount,revision).whenComplete((result,failure)->main.execute(()->{
            s.paying=false;
            if (s.profile!=profile || !id.equals(s.account) || sessions.get(s.client.player())!=s) return;
            if (failure!=null) { error(s,"io"); return; }
            for (Session other:sessions.values()) if (id.equals(other.account) && other.profile!=null) {
                other.balance=result.credit();
                me(other);
            }
            s.client.send("fund",Wire.msg().put("bank",result.bank()).put("revision",result.revision())
                .put("status",result.status()));
        }));
    }

    // Charges (negative) or pays the session's wallet, then runs done(true) or done(false).
    private void pay(Session s,long delta,java.util.function.Consumer<Boolean> done) throws IOException {
        if (!banked(s)) {
            if (delta<0 && s.profile.wallet()<-delta) { done.accept(false); return; }
            s.profile.addWallet(delta);
            done.accept(true);
            return;
        }
        if (s.paying) { error(s,"busy"); return; }
        s.paying=true;
        bank.pay(s.account,delta).whenComplete((value,error)->main.execute(()->{
            s.paying=false;
            if (error!=null) { error(s,"io"); return; }
            if (value>=0) s.balance=value;
            done.accept(value>=0);
        }));
    }

    private static String key(String name) { return name.toLowerCase(Locale.ROOT); }

    private Profile account(String name) throws IOException {
        if (!Profile.validName(name)) return null;
        Profile p=loaded.get(key(name));
        if (p!=null) return p;
        p=Profile.open(root,name);
        if (p!=null) loaded.put(key(name),p);
        return p;
    }

    private List<Session> online(String name) {
        var out=new ArrayList<Session>();
        for (Session s:sessions.values()) if (s.profile!=null && s.profile.name().equalsIgnoreCase(name)) out.add(s);
        return out;
    }

    public boolean isOnline(String name) { return !online(name).isEmpty(); }

    public void leave(UUID player) {
        Session s=sessions.remove(player);
        if (s!=null && s.profile!=null) signedOff(s.profile.name());
    }

    // Last time each account was signed in, for "Online 2 h ago" in friend lists.
    private Path seenFile() { return root.resolve("seen.properties"); }

    long seen(String name) {
        for (String line:Text.read(seenFile()))
            if (line.startsWith(key(name)+"=")) {
                try { return Long.parseLong(line.substring(line.indexOf('=')+1)); } catch (NumberFormatException e) { return 0; }
            }
        return 0;
    }

    private void signedOff(String name) {
        if (isOnline(name)) return;
        var lines=new ArrayList<String>();
        for (String line:Text.read(seenFile())) if (!line.startsWith(key(name)+"=")) lines.add(line);
        lines.add(key(name)+"="+System.currentTimeMillis()/1000);
        try { Text.write(root,seenFile(),lines); } catch (IOException ignored) {}
        notifyFriends(name);
    }

    // Friends of an account see its presence change.
    private void notifyFriends(String name) {
        for (Session o:sessions.values()) if (o.profile!=null && isFriend(o.profile.name(),name)) friends(o);
    }

    // ---------------------------------------------------------------- dispatch

    public void handle(Client client,String op,Wire.Msg m) {
        Session s=sessions.computeIfAbsent(client.player(),k->new Session());
        s.client=client;
        try {
            if (op.equals("login")) { login(s,m); return; }
            if (op.equals("logout")) {
                String was=s.profile!=null?s.profile.name():null;
                s.profile=null;
                if (was!=null) signedOff(was);
                return;
            }
            Profile me=s.profile;
            if (me==null) { client.send("login",Wire.msg().put("status","signedOut")); return; }
            switch (op) {
                case "me" -> balance(s);
                case "fund" -> fund(s,m);
                case "coinFund" -> coinFund(s,m);
                case "purchase" -> {
                    String game=game(m);
                    if (Games.get(game)==null) { error(s,"unknown"); return; }
                    if (me.owns(game)) { refresh(me); return; }
                    if (!banked(s)) {
                        if (!me.purchase(game)) error(s,"noMoney");
                        refresh(me);
                        return;
                    }
                    UUID payer=s.account;
                    if (!payer.equals(bank.account(client.player()))) { error(s,"denied"); return; }
                    var purchase=new Purchase(me,game);
                    if (s.paying || !pendingPurchases.add(purchase)) { error(s,"busy"); return; }
                    s.paying=true;
                    var wallet=bank;
                    long price=Games.get(game).price();
                    java.util.concurrent.CompletableFuture<Long> charge;
                    try { charge=wallet.pay(payer,-price); }
                    catch (RuntimeException failure) {
                        s.paying=false;
                        pendingPurchases.remove(purchase);
                        error(s,"io");
                        return;
                    }
                    charge.whenComplete((value,failure)->main.execute(()->{
                        s.paying=false;
                        pendingPurchases.remove(purchase);
                        boolean active=sessions.get(client.player())==s && s.profile==me && payer.equals(s.account);
                        if (failure!=null || value<0) {
                            if (active) error(s,failure==null?"noMoney":"io");
                            return;
                        }
                        // Complete the original order even if the buyer has disconnected.
                        try { me.grant(game); }
                        catch (IOException e) {
                            wallet.pay(payer,price).whenComplete((v,err)->main.execute(()->{
                                if (err!=null || v<0) System.getLogger(Service.class.getName()).log(
                                    System.Logger.Level.ERROR,"License refund failed for "+payer+" "+game,err);
                                if (sessions.get(client.player())==s && s.profile==me) error(s,"io");
                            }));
                            return;
                        }
                        for (Session other:online(me.name())) if (payer.equals(other.account)) other.balance=value;
                        refresh(me);
                    }));
                }
                case "install" -> {
                    String game=game(m);
                    if (!client.supports(game)) { error(s,"incompatible"); return; }
                    if (Games.get(game)!=null && me.owns(game)) me.install(client.device(),game);
                    refresh(me);
                }
                case "favorite" -> { me.favorite(game(m),m.flag("value")); refresh(me); }
                case "customize" -> customize(s,m);
                case "buy" -> buyItem(s,m);
                case "play" -> { me.addPlay(m.big("ticks",0)); refresh(me); }
                case "launched" -> { if (!client.supports(Games.MINE)) { error(s,"incompatible"); return; } me.launched(); refresh(me); }
                case "medals" -> me.medals(m.num("mask",0));
                case "players" -> players(s);
                case "profile" -> profile(s,m.get("name"));
                case "image" -> image(s,m);
                case "comments" -> comments(s,m.get("owner"));
                case "comment" -> {
                    String owner=m.get("owner");
                    if (Profile.comment(root,owner,me.name(),m.get("text"))) {
                        comments(s,owner);
                        for (Session o:online(owner)) if (o!=s) comments(o,owner);
                    } else error(s,"commentEmpty");
                }
                case "reviews" -> reviews(s,m.get("game"));
                case "review" -> {
                    if (me.review(root,m.get("game"),m.flag("positive"),m.get("text"))) reviews(s,m.get("game"));
                    else error(s,"reviewEmpty");
                }
                case "friends" -> friends(s);
                case "friend" -> friend(s,m.get("name"),m.get("action"));
                case "friendCode" -> friendCode(s,m.get("code"));
                case "chat" -> chat(s,m.get("with"));
                case "say" -> say(s,m.get("to"),m.get("text"));
                case "market" -> market(s);
                case "sell" -> sell(s,m.get("item"),m.big("price",0));
                case "marketBuy" -> marketBuy(s,m.get("id"));
                case "cancel" -> cancel(s,m.get("id"));
                default -> error(s,"unknown");
            }
        } catch (IOException e) {
            error(s,"io");
        } catch (IllegalStateException e) {
            error(s,"denied");
        }
    }

    private static String game(Wire.Msg m) { return m.get("game").isEmpty()?Games.MINE:m.get("game"); }

    private static void error(Session s,String code) { s.client.send("error",Wire.msg().put("code",code)); }

    // ---------------------------------------------------------------- accounts

    private void login(Session s,Wire.Msg m) {
        if (s.pending) return;
        long now=System.currentTimeMillis();
        if (now<s.cooldown) {
            s.client.send("login",Wire.msg().put("status","wait").put("seconds",(s.cooldown-now+999)/1000));
            return;
        }
        String name=m.get("name"), pin=m.get("pin");
        boolean register=m.flag("register");
        s.pending=true;
        slow.execute(()->{
            String status;
            Profile found=null;
            try {
                found=Profile.access(root,name,pin,register);
                status=found==null?"invalid":"ok";
            } catch (FileAlreadyExistsException e) { status="taken"; }
            catch (Exception e) { status="io"; }
            String result=status;
            Profile verified=found;
            main.execute(()->finishLogin(s,result,verified));
        });
    }

    private void finishLogin(Session s,String status,Profile verified) {
        s.pending=false;
        if (!status.equals("ok")) {
            if (status.equals("invalid") && ++s.failures>=MAX_FAILURES) {
                s.failures=0;
                s.cooldown=System.currentTimeMillis()+COOLDOWN_MS;
            }
            s.client.send("login",Wire.msg().put("status",status));
            return;
        }
        s.failures=0;
        // Reuse the live object if another session already loaded this account.
        s.profile=loaded.computeIfAbsent(key(verified.name()),k->verified);
        s.client.send("login",Wire.msg().put("status","ok").put("name",s.profile.name()));
        s.account=bank==null?null:bank.account(s.client.player());
        s.balance=-1;
        balance(s);
        friends(s);
        for (Session o:sessions.values()) if (o!=s && o.profile!=null && isFriend(o.profile.name(),s.profile.name())) friends(o);
    }

    private void me(Session s) {
        Profile p=s.profile;
        var msg=Wire.msg();
        var row=new LinkedHashMap<String,String>();
        Wire.card(row,p.card(),true);
        row.forEach(msg::put);
        var installed=new ArrayList<String>();
        for (String g:p.games()) if (p.installed(s.client.device(),g)) installed.add(g);
        msg.put("stars",String.join(",",p.stars())).put("installedGames",String.join(",",installed));
        msg.put("spent",p.spent()).put("star",p.favorite()?"1":"0").put("installed",p.installed(s.client.device())?"1":"0")
            .put("wallet",wallet(s)).put("bank",banked(s)?"1":"0").put("last",p.lastLaunch());
        s.client.send("me",msg);
    }

    // Sends fresh private state to every session of the account.
    private void refresh(Profile p) { for (Session o:online(p.name())) me(o); }

    private void customize(Session s,Wire.Msg m) throws IOException {
        s.profile.customize(new Profile.Look(m.get("nick"),m.get("about"),m.get("avatar"),m.num("face",0),
            m.num("frame",0),m.num("bg",0),m.get("bgimg"),m.num("theme",0),m.num("badge",-1)));
        refresh(s.profile);
        s.client.send("saved",Wire.msg());
    }

    private void buyItem(Session s,Wire.Msg m) throws IOException {
        Items.Item item=Items.item(m.get("item"));
        if (item==null) { error(s,"unknown"); return; }
        boolean ok=s.profile.buy(item,m.num("medals",0));
        refresh(s.profile);
        s.client.send("bought",Wire.msg().put("item",item.id()).put("ok",ok?"1":"0"));
    }

    // ---------------------------------------------------------------- community

    private void players(Session s) {
        var msg=Wire.msg();
        for (Profile.Card c:Profile.cards(root)) {
            var row=msg.row();
            Wire.card(row,c,false);
            row.put("online",isOnline(c.name())?"1":"0");
            row.put("friend",state(s.profile.name(),c.name()));
        }
        s.client.send("players",msg);
    }

    private void profile(Session s,String name) throws IOException {
        Profile p=account(name);
        if (p==null) { error(s,"noPlayer"); return; }
        var msg=Wire.msg();
        var row=new LinkedHashMap<String,String>();
        Wire.card(row,p.card(),true);
        row.forEach(msg::put);
        msg.put("online",isOnline(p.name())?"1":"0").put("friend",state(s.profile.name(),p.name()))
            .put("friends",friendNames(p.name()).size());
        s.client.send("profile",msg);
    }

    private void image(Session s,Wire.Msg m) throws IOException {
        Profile p=account(m.get("name"));
        if (p==null) return;
        Profile.Card c=p.card();
        boolean avatar=m.get("kind").equals("av");
        s.client.send("image",Wire.msg().put("name",c.name()).put("kind",avatar?"av":"bi")
            .put("data",avatar?c.avatar():c.bgImage()));
    }

    private void comments(Session s,String owner) {
        var msg=Wire.msg().put("owner",owner);
        for (Profile.Comment c:Profile.comments(root,owner)) {
            var row=msg.row();
            row.put("time",Long.toString(c.time()));
            row.put("author",c.author());
            row.put("text",c.text());
        }
        s.client.send("comments",msg);
    }

    private void reviews(Session s,String game) {
        var msg=Wire.msg().put("game",game);
        for (Profile.Review r:Profile.reviews(root,game)) {
            var row=msg.row();
            row.put("time",Long.toString(r.time()));
            row.put("author",r.author());
            row.put("positive",r.positive()?"1":"0");
            row.put("play",Long.toString(r.play()));
            row.put("text",r.text());
        }
        s.client.send("reviews",msg);
    }

    // ---------------------------------------------------------------- friends

    private Path friendFile(String name) { return root.resolve("friends-"+key(name)+".properties"); }

    private Properties friendData(String name) {
        var p=new Properties();
        for (String line:Text.read(friendFile(name))) {
            int eq=line.indexOf('=');
            if (eq>0) p.setProperty(line.substring(0,eq),line.substring(eq+1));
        }
        return p;
    }

    private void saveFriends(String name,Properties p) throws IOException {
        var lines=new ArrayList<String>();
        for (String k:new TreeSet<>(p.stringPropertyNames())) lines.add(k+"="+p.getProperty(k));
        Text.write(root,friendFile(name),lines);
    }

    // "friend", "sent", "received" or "" from the point of view of "me".
    String state(String me,String other) {
        if (me.equalsIgnoreCase(other)) return "self";
        return friendData(me).getProperty(key(other),"");
    }

    boolean isFriend(String a,String b) { return state(a,b).equals("friend"); }

    private List<String> friendNames(String name) {
        var out=new ArrayList<String>();
        friendData(name).forEach((k,v)->{ if ("friend".equals(v)) out.add((String)k); });
        return out;
    }

    private void friends(Session s) {
        var msg=Wire.msg();
        var data=friendData(s.profile.name());
        var names=new TreeSet<>(data.stringPropertyNames());
        for (String k:names) {
            if (k.startsWith(FAV)) continue;
            Profile.Card c=Profile.card(root,k);
            if (c==null) continue;
            var row=msg.row();
            Wire.card(row,c,false);
            row.put("state",data.getProperty(k));
            row.put("online",isOnline(c.name())?"1":"0");
            row.put("seen",Long.toString(seen(c.name())));
            row.put("fav",data.containsKey(FAV+k)?"1":"0");
        }
        s.client.send("friends",msg);
    }

    // Marks a favorite friend in the owner's file; never a player name.
    private static final String FAV="*";

    private boolean friend(Session s,String other,String action) throws IOException {
        String me=s.profile.name();
        if (me.equalsIgnoreCase(other) || account(other)==null) { error(s,"noPlayer"); return false; }
        var mine=friendData(me);
        var theirs=friendData(other);
        String state=mine.getProperty(key(other),"");
        boolean blockedByThem="blocked".equals(theirs.getProperty(key(me)));
        switch (action) {
            case "add", "accept" -> {
                if (state.equals("received")) {
                    mine.setProperty(key(other),"friend");
                    theirs.setProperty(key(me),"friend");
                } else if (state.isEmpty()) {
                    if (!action.equals("add")) return false;
                    if (blockedByThem) { error(s,"blockedBy"); return false; }
                    mine.setProperty(key(other),"sent");
                    theirs.setProperty(key(me),"received");
                } else return false;
            }
            case "remove", "decline", "unblock" -> {
                mine.remove(key(other));
                mine.remove(FAV+key(other));
                if (!blockedByThem) theirs.remove(key(me));
                theirs.remove(FAV+key(me));
            }
            case "block" -> {
                mine.setProperty(key(other),"blocked");
                mine.remove(FAV+key(other));
                if (!blockedByThem) theirs.remove(key(me));
                theirs.remove(FAV+key(me));
            }
            case "favorite", "unfavorite" -> {
                if (!state.equals("friend")) return false;
                if (action.equals("favorite")) mine.setProperty(FAV+key(other),"1");
                else mine.remove(FAV+key(other));
                saveFriends(me,mine);
                for (Session o:online(me)) friends(o);
                return true;
            }
            default -> { error(s,"unknown"); return false; }
        }
        saveFriends(me,mine);
        saveFriends(other,theirs);
        friends(s);
        for (Session o:online(other)) friends(o);
        for (Session o:online(me)) if (o!=s) friends(o);
        return true;
    }

    // A friend request by the nine-digit code shown on the "Add a friend" page.
    private void friendCode(Session s,String code) throws IOException {
        String digits=code.replaceAll("[^0-9]","");
        if (!digits.isEmpty() && digits.length()<=10) {
            long value=Long.parseLong(digits);
            for (Profile.Card c:Profile.cards(root))
                if (Profile.friendCode(c.name())==value) {
                    if (c.name().equalsIgnoreCase(s.profile.name())) { error(s,"ownCode"); return; }
                    if (!friend(s,c.name(),"add")) return;
                    s.client.send("codeSent",Wire.msg().put("name",c.name()));
                    return;
                }
        }
        error(s,"noCode");
    }

    // ---------------------------------------------------------------- chat

    private Path chatFile(String a,String b) {
        String x=key(a), y=key(b);
        return root.resolve("chat-"+(x.compareTo(y)<0?x+"+"+y:y+"+"+x)+".txt");
    }

    private void chat(Session s,String with) {
        if (!isFriend(s.profile.name(),with)) { error(s,"notFriend"); return; }
        var msg=Wire.msg().put("with",with);
        var lines=Text.read(chatFile(s.profile.name(),with));
        for (String line:lines.subList(Math.max(0,lines.size()-100),lines.size())) {
            String[] p=line.split("\t",3);
            if (p.length!=3) continue;
            var row=msg.row();
            row.put("time",p[0]);
            row.put("author",p[1]);
            row.put("text",p[2]);
        }
        s.client.send("chat",msg);
    }

    private void say(Session s,String to,String text) throws IOException {
        String me=s.profile.name();
        if (!isFriend(me,to)) { error(s,"notFriend"); return; }
        String body=Profile.clean(text.replace('\t',' '),CHAT);
        if (body.isEmpty()) return;
        Path file=chatFile(me,to);
        var lines=new ArrayList<>(Text.read(file));
        long time=System.currentTimeMillis()/1000;
        lines.add(time+"\t"+me+"\t"+body);
        while (lines.size()>CHAT_KEPT) lines.remove(0);
        Text.write(root,file,lines);
        chat(s,to);
        for (Session o:online(me)) if (o!=s) chat(o,to);
        for (Session o:online(to)) {
            chat(o,me);
            o.client.send("message",Wire.msg().put("from",me).put("text",body).put("time",time));
        }
    }

    // ---------------------------------------------------------------- market

    // account: the seller's MineID store credit that receives the money, or null for the Steamine wallet.
    record Listing(String id,String seller,String item,long price,long time,UUID account) {}

    private Path marketFile() { return root.resolve("market.txt"); }

    List<Listing> listings() {
        var out=new ArrayList<Listing>();
        for (String line:Text.read(marketFile())) {
            String[] p=line.split("\t");
            if (p.length<5 || p.length>6 || Items.item(p[2])==null) continue;
            try { out.add(new Listing(p[0],p[1],p[2],Long.parseLong(p[3]),Long.parseLong(p[4]),p.length==6?UUID.fromString(p[5]):null)); }
            catch (IllegalArgumentException ignored) {}
        }
        return out;
    }

    private void saveListings(List<Listing> list) throws IOException {
        var lines=new ArrayList<String>();
        for (Listing l:list) lines.add(l.id()+"\t"+l.seller()+"\t"+l.item()+"\t"+l.price()+"\t"+l.time()+(l.account()!=null?"\t"+l.account():""));
        Text.write(root,marketFile(),lines);
    }

    private void market(Session s) {
        var msg=Wire.msg();
        for (Listing l:listings()) {
            var row=msg.row();
            row.put("id",l.id());
            row.put("seller",l.seller());
            Profile.Card c=Profile.card(root,l.seller());
            row.put("display",c==null?l.seller():c.display());
            row.put("item",l.item());
            row.put("price",Long.toString(l.price()));
            row.put("time",Long.toString(l.time()));
        }
        s.client.send("market",msg);
    }

    private void sell(Session s,String id,long price) throws IOException {
        Profile me=s.profile;
        Items.Item item=Items.item(id);
        if (item==null || !item.tradable() || !me.owns(item)) { error(s,"notOwned"); return; }
        if (price<1 || price>MAX_PRICE) { error(s,"badPrice"); return; }
        var list=listings();
        me.takeItem(item.id());
        list.add(new Listing(UUID.randomUUID().toString().substring(0,8),me.name(),item.id(),price,System.currentTimeMillis()/1000,
            banked(s)?s.account:null));
        saveListings(list);
        refresh(me);
        market(s);
    }

    private void marketBuy(Session s,String id) throws IOException {
        Profile me=s.profile;
        Listing found=listings().stream().filter(l->l.id().equals(id)).findFirst().orElse(null);
        if (found==null) { error(s,"sold"); market(s); return; }
        if (found.seller().equalsIgnoreCase(me.name())) { error(s,"ownListing"); return; }
        Items.Item item=Items.item(found.item());
        if (me.owns(item)) { error(s,"alreadyOwned"); return; }
        if (!banked(s) && me.wallet()<found.price()) { error(s,"noMoney"); return; }
        pay(s,-found.price(),ok->{
            try {
                if (!ok) { error(s,"noMoney"); return; }
                // The listing may have gone while MineBank was answering: give the money back.
                var list=listings();
                Listing still=list.stream().filter(l->l.id().equals(id)).findFirst().orElse(null);
                if (still==null || me.owns(item)) {
                    pay(s,found.price(),back->{});
                    error(s,still==null?"sold":"alreadyOwned");
                    market(s);
                    return;
                }
                me.giveItem(item.id());
                list.remove(still);
                saveListings(list);
                Profile seller=account(found.seller());
                if (found.account()!=null && bank!=null) {
                    bank.pay(found.account(),found.price()).whenComplete((v,e)->main.execute(()->{
                        if (seller!=null) for (Session o:online(seller.name())) balance(o);
                    }));
                } else if (seller!=null) seller.addWallet(found.price());
                refresh(me);
                if (seller!=null) {
                    refresh(seller);
                    for (Session o:online(seller.name()))
                        o.client.send("sold",Wire.msg().put("item",item.id()).put("price",found.price()).put("buyer",me.name()));
                }
                market(s);
            } catch (IOException e) { error(s,"io"); }
        });
    }

    private void cancel(Session s,String id) throws IOException {
        var list=listings();
        Listing found=list.stream().filter(l->l.id().equals(id) && l.seller().equalsIgnoreCase(s.profile.name()))
            .findFirst().orElse(null);
        if (found==null) { error(s,"sold"); market(s); return; }
        s.profile.giveItem(found.item());
        list.remove(found);
        saveListings(list);
        refresh(s.profile);
        market(s);
    }
}
