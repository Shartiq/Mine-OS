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
        void send(String op,Wire.Msg msg);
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
        int failures;
        long cooldown;
    }

    public Service(Path root,Executor slow,Executor main) {
        this.root=root;
        this.slow=slow;
        this.main=main;
    }

    public Path root() { return root; }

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

    public void leave(UUID player) { sessions.remove(player); }

    // ---------------------------------------------------------------- dispatch

    public void handle(Client client,String op,Wire.Msg m) {
        Session s=sessions.computeIfAbsent(client.player(),k->new Session());
        s.client=client;
        try {
            if (op.equals("login")) { login(s,m); return; }
            if (op.equals("logout")) { s.profile=null; return; }
            Profile me=s.profile;
            if (me==null) { client.send("login",Wire.msg().put("status","signedOut")); return; }
            switch (op) {
                case "me" -> me(s);
                case "purchase" -> {
                    String game=game(m);
                    if (Games.get(game)==null) { error(s,"unknown"); return; }
                    if (!me.purchase(game)) error(s,"noMoney");
                    refresh(me);
                }
                case "install" -> {
                    String game=game(m);
                    if (Games.get(game)!=null && me.owns(game)) me.install(client.device(),game);
                    refresh(me);
                }
                case "favorite" -> { me.favorite(game(m),m.flag("value")); refresh(me); }
                case "customize" -> customize(s,m);
                case "buy" -> buyItem(s,m);
                case "play" -> { me.addPlay(m.big("ticks",0)); refresh(me); }
                case "launched" -> { me.launched(); refresh(me); }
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
        me(s);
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
            .put("wallet",p.wallet()).put("last",p.lastLaunch());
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
            Profile.Card c=Profile.card(root,k);
            if (c==null) continue;
            var row=msg.row();
            Wire.card(row,c,false);
            row.put("state",data.getProperty(k));
            row.put("online",isOnline(c.name())?"1":"0");
        }
        s.client.send("friends",msg);
    }

    private void friend(Session s,String other,String action) throws IOException {
        String me=s.profile.name();
        if (me.equalsIgnoreCase(other) || account(other)==null) { error(s,"noPlayer"); return; }
        var mine=friendData(me);
        var theirs=friendData(other);
        String state=mine.getProperty(key(other),"");
        switch (action) {
            case "add", "accept" -> {
                if (state.equals("received")) {
                    mine.setProperty(key(other),"friend");
                    theirs.setProperty(key(me),"friend");
                } else if (state.isEmpty()) {
                    if (!action.equals("add")) return;
                    mine.setProperty(key(other),"sent");
                    theirs.setProperty(key(me),"received");
                } else return;
            }
            case "remove", "decline" -> {
                mine.remove(key(other));
                theirs.remove(key(me));
            }
            default -> { error(s,"unknown"); return; }
        }
        saveFriends(me,mine);
        saveFriends(other,theirs);
        friends(s);
        for (Session o:online(other)) friends(o);
        for (Session o:online(me)) if (o!=s) friends(o);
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

    record Listing(String id,String seller,String item,long price,long time) {}

    private Path marketFile() { return root.resolve("market.txt"); }

    List<Listing> listings() {
        var out=new ArrayList<Listing>();
        for (String line:Text.read(marketFile())) {
            String[] p=line.split("\t");
            if (p.length!=5 || Items.item(p[2])==null) continue;
            try { out.add(new Listing(p[0],p[1],p[2],Long.parseLong(p[3]),Long.parseLong(p[4]))); }
            catch (NumberFormatException ignored) {}
        }
        return out;
    }

    private void saveListings(List<Listing> list) throws IOException {
        var lines=new ArrayList<String>();
        for (Listing l:list) lines.add(l.id()+"\t"+l.seller()+"\t"+l.item()+"\t"+l.price()+"\t"+l.time());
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
        list.add(new Listing(UUID.randomUUID().toString().substring(0,8),me.name(),item.id(),price,System.currentTimeMillis()/1000));
        saveListings(list);
        refresh(me);
        market(s);
    }

    private void marketBuy(Session s,String id) throws IOException {
        Profile me=s.profile;
        var list=listings();
        Listing found=list.stream().filter(l->l.id().equals(id)).findFirst().orElse(null);
        if (found==null) { error(s,"sold"); market(s); return; }
        if (found.seller().equalsIgnoreCase(me.name())) { error(s,"ownListing"); return; }
        Items.Item item=Items.item(found.item());
        if (me.owns(item)) { error(s,"alreadyOwned"); return; }
        if (me.wallet()<found.price()) { error(s,"noMoney"); return; }
        Profile seller=account(found.seller());
        me.addWallet(-found.price());
        me.giveItem(item.id());
        if (seller!=null) seller.addWallet(found.price());
        list.remove(found);
        saveListings(list);
        refresh(me);
        if (seller!=null) {
            refresh(seller);
            for (Session o:online(seller.name()))
                o.client.send("sold",Wire.msg().put("item",item.id()).put("price",found.price()).put("buyer",me.name()));
        }
        market(s);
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
