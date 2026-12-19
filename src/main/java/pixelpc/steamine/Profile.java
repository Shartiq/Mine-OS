package pixelpc.steamine;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

// One Steamine account, stored by the server in <world>/steamine. Only the server reads
// these files; clients receive public cards and their own private state over the network.
public final class Profile {
    public static final int NICK=20, ABOUT=60, COMMENT=160, COMMENTS_KEPT=100, REVIEW=200;
    // RGB565 images in Base64, as produced by the Minecord image picker.
    public static final int AVATAR_B64=48*48*2*4/3, BACKGROUND_B64=180*48*2*4/3;
    private static final int START_POINTS=100, MEDAL_POINTS=100, MINUTE_POINTS=5;
    // Starting Emer balance in cents, a placeholder until the server economy exists.
    public static final long START_WALLET=5000;

    // Everything another player may see. Never contains the PIN hash.
    public record Card(String name,String nick,String about,String avatar,int face,int frame,int bg,String bgImage,
                       int theme,int badge,long play,Set<String> games,Set<String> items,int medals) {
        // Owns Deep Dig, the first game.
        public boolean owns() { return games.contains(Games.MINE); }
        public boolean owns(String game) { return games.contains(game); }
        // Deep Dig achievements reported by the player's client, one bit per medal.
        public boolean earned(int medal) { return (medals>>medal&1)==1; }
        public int level() { return Integer.bitCount(medals); }
        public String display() { return nick.isBlank()?name:nick; }
        public boolean has(Items.Item item) { return item.cost()==0 || items.contains(item.id()); }
        // Owned cosmetics shown in the inventory: starter items and purchases.
        public List<Items.Item> inventory() {
            var out=new ArrayList<Items.Item>();
            for (int i=1;i<Items.FRAMES;i++) if (has(Items.frame(i))) out.add(Items.frame(i));
            for (int i=1;i<Items.CUSTOM_BACKGROUND;i++) if (has(Items.background(i))) out.add(Items.background(i));
            return out;
        }
    }

    public record Comment(long time,String author,String text) {}
    // A store review: recommendation, play time when written, and text.
    public record Review(long time,String author,boolean positive,long play,String text) {}
    public record Look(String nick,String about,String avatar,int face,int frame,int bg,String bgImage,int theme,int badge) {}

    private final Path file;
    private final Properties data;

    private Profile(Path file,Properties data) {
        this.file=file;
        this.data=data;
    }

    // Nine-digit friend code derived from the account name, the same on every server.
    public static long friendCode(String name) {
        long h=1125899906842597L;
        for (char c:name.toLowerCase(java.util.Locale.ROOT).toCharArray()) h=31*h+c;
        h^=h>>>29;
        h*=0xbf58476d1ce4e5b9L;
        h^=h>>>32;
        return 100_000_000L+Math.floorMod(h,900_000_000L);
    }

    public static boolean validName(String name) { return name!=null && name.matches("[A-Za-z0-9_]{3,16}"); }

    private static byte[] derive(String pin,byte[] salt) throws GeneralSecurityException {
        var spec=new PBEKeySpec(pin.toCharArray(),salt,210000,256);
        try { return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded(); }
        finally { spec.clearPassword(); }
    }

    static Path userFile(Path root,String name) {
        return root.resolve("user-"+name.toLowerCase(Locale.ROOT)+".properties");
    }

    // Signs in or registers. Returns null for a bad name, PIN or password.
    // Throws FileAlreadyExistsException when registering a taken name.
    public static Profile access(Path root,String name,String pin,boolean register)
            throws IOException,GeneralSecurityException {
        if (!validName(name) || pin==null || !pin.matches("[0-9]{6,8}")) return null;
        Path file=userFile(root,name);
        var data=new Properties();
        if (register) {
            Files.createDirectories(root);
            byte[] salt=new byte[16];
            new SecureRandom().nextBytes(salt);
            data.setProperty("name",name);
            data.setProperty("salt",HexFormat.of().formatHex(salt));
            data.setProperty("hash",HexFormat.of().formatHex(derive(pin,salt)));
            data.setProperty("wallet",Long.toString(START_WALLET));
            try(var out=Files.newOutputStream(file,StandardOpenOption.CREATE_NEW)) {
                data.store(out,"Steamine");
            }
        } else {
            if (Files.notExists(file)) return null;
            try(var in=Files.newInputStream(file)) { data.load(in); }
            var hex=HexFormat.of();
            byte[] candidate=derive(pin,hex.parseHex(data.getProperty("salt","")));
            if (!MessageDigest.isEqual(candidate,hex.parseHex(data.getProperty("hash","")))) return null;
        }
        return new Profile(file,data);
    }

    // Opens an existing account without a PIN, for server-side transfers to another player.
    static Profile open(Path root,String name) throws IOException {
        if (!validName(name)) return null;
        Path file=userFile(root,name);
        if (Files.notExists(file)) return null;
        var data=new Properties();
        try(var in=Files.newInputStream(file)) { data.load(in); }
        return new Profile(file,data);
    }

    public String name() { return data.getProperty("name","?"); }
    // Licenses. Deep Dig keeps its original "mine" flag; other games are listed in "games".
    private static Set<String> games(Properties p) {
        var set=new LinkedHashSet<String>();
        if (Boolean.parseBoolean(p.getProperty("mine"))) set.add(Games.MINE);
        for (String id:p.getProperty("games","").split(",")) if (Games.get(id)!=null) set.add(id);
        return set;
    }

    private static Set<String> stars(Properties p) {
        var set=new LinkedHashSet<String>();
        if (Boolean.parseBoolean(p.getProperty("star"))) set.add(Games.MINE);
        for (String id:p.getProperty("stars","").split(",")) if (Games.get(id)!=null) set.add(id);
        return set;
    }

    public Set<String> games() { return games(data); }
    public boolean owns() { return owns(Games.MINE); }
    public boolean owns(String game) { return games(data).contains(game); }
    public boolean favorite() { return favorite(Games.MINE); }
    public boolean favorite(String game) { return stars(data).contains(game); }
    public Set<String> stars() { return stars(data); }

    // Installations belong to a workstation (device), licenses to the account.
    private Path installation(UUID device,String game) {
        return file.getParent().resolve(game.equals(Games.MINE)?device+".mine":device+"-"+game+".game");
    }

    public boolean installed(UUID device) { return installed(device,Games.MINE); }
    public boolean installed(UUID device,String game) { return owns(game) && Files.isRegularFile(installation(device,game)); }

    public void install(UUID device) throws IOException { install(device,Games.MINE); }

    public void install(UUID device,String game) throws IOException {
        if (!owns(game)) throw new IllegalStateException("License required");
        Files.writeString(installation(device,game),game+"-v1");
    }

    public void purchase() throws IOException { purchase(Games.MINE); }

    // Buys a game license, paying its price from the wallet. Returns false without enough Emer.
    public boolean purchase(String id) throws IOException {
        Games.Game game=Games.get(id);
        if (game==null) throw new IllegalStateException("Unknown game");
        if (owns(id)) return true;
        if (wallet()<game.price()) return false;
        saveLicense(id,Map.of("wallet",Long.toString(wallet()-game.price())));
        return true;
    }

    // Adds a license that was paid elsewhere (MineBank).
    void grant(String id) throws IOException {
        if (Games.get(id)==null) throw new IllegalStateException("Unknown game");
        if (owns(id)) return;
        saveLicense(id,Map.of());
    }

    private void saveLicense(String id,Map<String,String> payment) throws IOException {
        var changes=new java.util.HashMap<>(payment);
        if (id.equals(Games.MINE)) changes.put("mine","true");
        else {
            var set=games(data);
            set.add(id);
            set.remove(Games.MINE);
            changes.put("games",String.join(",",set));
        }
        update(changes);
    }

    public void favorite(boolean value) throws IOException { favorite(Games.MINE,value); }

    public void favorite(String id,boolean value) throws IOException {
        if (Games.get(id)==null) return;
        if (id.equals(Games.MINE)) { update(Map.of("star",Boolean.toString(value))); return; }
        var set=stars(data);
        set.remove(Games.MINE);
        if (value) set.add(id); else set.remove(id);
        update(Map.of("stars",String.join(",",set)));
    }

    // ---------------------------------------------------------------- public card

    private static int number(Properties p,String key,int min,int max,int fallback) {
        try {
            int value=Integer.parseInt(p.getProperty(key,""));
            return value<min || value>max?fallback:value;
        } catch (NumberFormatException e) { return fallback; }
    }

    private static long count(Properties p,String key) {
        try { return Math.max(0,Long.parseLong(p.getProperty(key,"0"))); }
        catch (NumberFormatException e) { return 0; }
    }

    private static String image(Properties p,String key,int length) {
        String value=p.getProperty(key,"");
        if (value.length()!=length) return "";
        try { Base64.getDecoder().decode(value); return value; }
        catch (IllegalArgumentException e) { return ""; }
    }

    public static String clean(String value,int limit) {
        String text=value.replaceAll("[\\p{Cc}\\p{Cf}§\\p{Zl}\\p{Zp}]","").strip();
        int end=text.offsetByCodePoints(0,Math.min(limit,text.codePointCount(0,text.length())));
        return text.substring(0,end);
    }

    private static Card card(Properties p) {
        Set<String> items=items(p);
        int frame=number(p,"frame",0,Items.FRAMES-1,0);
        if (!owned(items,Items.frame(frame))) frame=0;
        int bg=number(p,"bg",0,Items.BACKGROUNDS-1,0);
        if (!owned(items,Items.background(bg))) bg=0;
        return new Card(p.getProperty("name","?"),clean(p.getProperty("nick",""),NICK),
            clean(p.getProperty("about",""),ABOUT),image(p,"avatar",AVATAR_B64),
            number(p,"face",0,Items.AVATARS-1,0),frame,bg,image(p,"bgimg",BACKGROUND_B64),
            number(p,"theme",0,Items.THEMES-1,0),number(p,"badge",-1,5,-1),count(p,"play"),
            Set.copyOf(games(p)),Set.copyOf(items),number(p,"medals",0,63,0));
    }

    public Card card() { return card(data); }

    // Every account on this server, sorted by name.
    public static List<Card> cards(Path root) {
        var out=new ArrayList<Card>();
        if (root==null || !Files.isDirectory(root)) return out;
        try (var files=Files.newDirectoryStream(root,"user-*.properties")) {
            for (Path file:files) {
                var p=new Properties();
                try (var in=Files.newInputStream(file)) { p.load(in); }
                catch (IOException | IllegalArgumentException e) { continue; }
                if (validName(p.getProperty("name",""))) out.add(card(p));
            }
        } catch (IOException e) { return out; }
        out.sort(Comparator.comparing(c->c.name().toLowerCase(Locale.ROOT)));
        return out;
    }

    public static Card card(Path root,String name) {
        try {
            Profile p=open(root,name);
            return p==null?null:p.card();
        } catch (IOException e) { return null; }
    }

    // ---------------------------------------------------------------- customisation

    public void customize(Look look) throws IOException {
        if (!owns(Items.frame(Math.floorMod(look.frame(),Items.FRAMES)))
                || !owns(Items.background(Math.floorMod(look.bg(),Items.BACKGROUNDS))))
            throw new IllegalStateException("Item not owned");
        var next=new LinkedHashMap<String,String>();
        next.put("nick",clean(look.nick(),NICK));
        next.put("about",clean(look.about(),ABOUT));
        next.put("avatar",look.avatar().length()==AVATAR_B64?look.avatar():"");
        next.put("face",Integer.toString(Math.floorMod(look.face(),Items.AVATARS)));
        next.put("frame",Integer.toString(Math.floorMod(look.frame(),Items.FRAMES)));
        next.put("bg",Integer.toString(Math.floorMod(look.bg(),Items.BACKGROUNDS)));
        next.put("bgimg",look.bgImage().length()==BACKGROUND_B64?look.bgImage():"");
        next.put("theme",Integer.toString(Math.floorMod(look.theme(),Items.THEMES)));
        next.put("badge",Integer.toString(Math.max(-1,Math.min(5,look.badge()))));
        update(next);
    }

    // ---------------------------------------------------------------- playtime, points, items

    public long play() { return count(data,"play"); }
    public long spent() { return count(data,"spent"); }

    public void addPlay(long ticks) throws IOException {
        if (ticks>0) update(Map.of("play",Long.toString(play()+Math.min(ticks,72000))));
    }

    private static Set<String> items(Properties p) {
        var set=new LinkedHashSet<String>();
        for (String id:p.getProperty("items","").split(",")) if (Items.item(id)!=null) set.add(id);
        return set;
    }

    private static boolean owned(Set<String> items,Items.Item item) {
        return item.cost()==0 || items.contains(item.id());
    }

    public boolean owns(Items.Item item) { return owned(items(data),item); }

    // Points: a start bonus, achievements of Deep Dig and minutes played, minus purchases.
    public static int points(long play,long spent,int medals) {
        long earned=START_POINTS+(long)Math.max(0,Math.min(6,medals))*MEDAL_POINTS+play/1200*MINUTE_POINTS;
        return (int)Math.max(0,Math.min(Integer.MAX_VALUE,earned-spent));
    }

    public int points(int medals) { return points(play(),spent(),medals); }

    public boolean buy(Items.Item item,int medals) throws IOException {
        if (owns(item)) return true;
        if (points(medals)<item.cost()) return false;
        var items=items(data);
        items.add(item.id());
        update(Map.of("items",String.join(",",items),"spent",Long.toString(spent()+item.cost())));
        return true;
    }

    void giveItem(String id) throws IOException {
        var items=items(data);
        if (items.add(id)) update(Map.of("items",String.join(",",items)));
    }

    void takeItem(String id) throws IOException {
        var items=items(data);
        if (items.remove(id)) update(Map.of("items",String.join(",",items)));
    }

    // ---------------------------------------------------------------- wallet and launches

    // Emer balance in cents.
    public long wallet() {
        String value=data.getProperty("wallet");
        return value==null?START_WALLET:count(data,"wallet");
    }

    void addWallet(long delta) throws IOException {
        long next=wallet()+delta;
        if (next<0) throw new IllegalStateException("Not enough Emer");
        update(Map.of("wallet",Long.toString(next)));
    }

    // Achievements are tracked by the client's local Deep Dig save; the server keeps the
    // last reported set so other players can see them.
    public void medals(int mask) throws IOException {
        int clean=mask&63;
        if (clean!=card().medals()) update(Map.of("medals",Integer.toString(clean)));
    }

    // Seconds since the epoch of the last launch, 0 if never launched.
    public long lastLaunch() { return count(data,"last"); }

    public void launched() throws IOException { update(Map.of("last",Long.toString(System.currentTimeMillis()/1000))); }

    // ---------------------------------------------------------------- reviews

    private static Path reviewFile(Path root,String game) { return root.resolve("reviews-"+game+".txt"); }

    // Newest first, one review per author.
    public static List<Review> reviews(Path root,String game) {
        var out=new ArrayList<Review>();
        if (root==null || !game.matches("[a-z0-9_]+")) return out;
        for (String line:Text.read(reviewFile(root,game))) {
            String[] p=line.split("\t",5);
            if (p.length!=5 || !validName(p[1])) continue;
            try {
                out.add(new Review(Long.parseLong(p[0]),p[1],p[2].equals("1"),Math.max(0,Long.parseLong(p[3])),clean(p[4],REVIEW)));
            } catch (NumberFormatException ignored) {}
        }
        Collections.reverse(out);
        return out;
    }

    // Writes or replaces the author's review. Only owners of the game may review it.
    public boolean review(Path root,String game,boolean positive,String text) throws IOException {
        String body=clean(text.replace('\t',' '),REVIEW);
        if (body.isEmpty() || !game.matches("[a-z0-9_]+") || !owns(game)) return false;
        var lines=new ArrayList<String>();
        for (String line:Text.read(reviewFile(root,game))) {
            String[] p=line.split("\t",3);
            if (p.length<3 || !p[1].equalsIgnoreCase(name())) lines.add(line);
        }
        lines.add(System.currentTimeMillis()/1000+"\t"+name()+"\t"+(positive?"1":"0")+"\t"+play()+"\t"+body);
        Text.write(root,reviewFile(root,game),lines);
        return true;
    }

    // ---------------------------------------------------------------- comments

    private static Path commentFile(Path root,String owner) {
        return root.resolve("comments-"+owner.toLowerCase(Locale.ROOT)+".txt");
    }

    // Newest first.
    public static List<Comment> comments(Path root,String owner) {
        var out=new ArrayList<Comment>();
        if (root==null || !validName(owner)) return out;
        for (String line:Text.read(commentFile(root,owner))) {
            String[] parts=line.split("\t",3);
            if (parts.length!=3 || !validName(parts[1])) continue;
            try { out.add(new Comment(Long.parseLong(parts[0]),parts[1],clean(parts[2],COMMENT))); }
            catch (NumberFormatException ignored) {}
        }
        Collections.reverse(out);
        return out;
    }

    public static boolean comment(Path root,String owner,String author,String text) throws IOException {
        String body=clean(text.replace('\t',' '),COMMENT);
        if (body.isEmpty() || !validName(owner) || !validName(author)) return false;
        if (Files.notExists(userFile(root,owner))) return false;
        var lines=new ArrayList<>(Text.read(commentFile(root,owner)));
        lines.add(System.currentTimeMillis()/1000+"\t"+author+"\t"+body);
        while (lines.size()>COMMENTS_KEPT) lines.remove(0);
        Text.write(root,commentFile(root,owner),lines);
        return true;
    }

    // ---------------------------------------------------------------- storage

    private void update(Map<String,String> changes) throws IOException {
        Properties next=new Properties();
        next.putAll(data);
        changes.forEach(next::setProperty);
        Path tmp=Files.createTempFile(file.getParent(),"steamine-",".tmp");
        try {
            try(var out=Files.newOutputStream(tmp)) { next.store(out,"Steamine"); }
            Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING);
            data.putAll(next);
        } finally { Files.deleteIfExists(tmp); }
    }

    // Re-reads the file, e.g. after another session changed this account.
    public void reload() throws IOException {
        var fresh=new Properties();
        try(var in=Files.newInputStream(file)) { fresh.load(in); }
        data.clear();
        data.putAll(fresh);
    }
}
