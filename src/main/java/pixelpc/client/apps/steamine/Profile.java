package pixelpc.client.apps.steamine;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

// Local game profiles only. Never send these credentials to a server.
final class Profile {
    static final int NICK=20, ABOUT=60, COMMENT=160, COMMENTS_KEPT=100;
    // RGB565 images in Base64, as produced by the Minecord image picker.
    static final int AVATAR_B64=48*48*2*4/3, BACKGROUND_B64=180*48*2*4/3;
    private static final int START_POINTS=100, MEDAL_POINTS=100, MINUTE_POINTS=5;

    // Everything another player on this PC may see. Never contains the PIN hash.
    record Card(String name,String nick,String about,String avatar,int face,int frame,int bg,String bgImage,
                int theme,int badge,long play,boolean owns,Set<String> items) {
        String display() { return nick.isBlank()?name:nick; }
        boolean has(Looks.Item item) { return item.cost()==0 || items.contains(item.id()); }
        // Owned cosmetics shown in the inventory: starter items and purchases.
        List<Looks.Item> inventory() {
            var out=new ArrayList<Looks.Item>();
            for (int i=1;i<Looks.FRAMES;i++) if (has(Looks.frame(i))) out.add(Looks.frame(i));
            for (int i=1;i<Looks.CUSTOM_BACKGROUND;i++) if (has(Looks.background(i))) out.add(Looks.background(i));
            return out;
        }
    }

    record Comment(long time,String author,String text) {}

    // A store review: recommendation, play time when written, and text.
    record Review(long time,String author,boolean positive,long play,String text) {}
    static final int REVIEW=200;

    private final Path file, installation;
    private final Properties data;
    private pixelpc.GameLibrary library;

    // A server snapshot overrides local entitlements without modifying the offline profile.
    void bindLibrary(pixelpc.GameLibrary state) { library=state; }

    private Profile(Path file,Path installation,Properties data) {
        this.file=file;
        this.installation=installation;
        this.data=data;
    }

    private static byte[] derive(String pin,byte[] salt) throws GeneralSecurityException {
        var spec=new PBEKeySpec(pin.toCharArray(),salt,210000,256);
        try { return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded(); }
        finally { spec.clearPassword(); }
    }

    private static Path userFile(Path root,String name) {
        return root.resolve("user-"+name.toLowerCase(Locale.ROOT)+".properties");
    }

    static Profile access(Path root,UUID device,String name,String pin,boolean register)
            throws IOException,GeneralSecurityException {
        if (!name.matches("[A-Za-z0-9_]{3,16}") || !pin.matches("[0-9]{6,8}")) return null;
        Path file=userFile(root,name);
        var data=new Properties();
        if (register) {
            Files.createDirectories(root);
            byte[] salt=new byte[16];
            new SecureRandom().nextBytes(salt);
            data.setProperty("name",name);
            data.setProperty("salt",HexFormat.of().formatHex(salt));
            data.setProperty("hash",HexFormat.of().formatHex(derive(pin,salt)));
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
        return new Profile(file,root.resolve(device+".mine"),data);
    }

    String name() { return data.getProperty("name","?"); }
    boolean owns() { return library!=null?library.mine():Boolean.parseBoolean(data.getProperty("mine")); }
    boolean favorite() { return Boolean.parseBoolean(data.getProperty("star")); }
    boolean installed() { return owns() && Files.isRegularFile(installation); }

    void install() throws IOException {
        if (!owns()) throw new IllegalStateException("License required");
        Files.writeString(installation,"mine-v1");
    }

    void purchase() throws IOException {
        if (library!=null) throw new IllegalStateException("Server purchase required");
        if (!owns()) update(Map.of("mine","true"));
    }
    void favorite(boolean value) throws IOException { update(Map.of("star",Boolean.toString(value))); }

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

    static String clean(String value,int limit) {
        String text=value.replaceAll("[\\p{Cc}\\p{Cf}§\\p{Zl}\\p{Zp}]","").strip();
        int end=text.offsetByCodePoints(0,Math.min(limit,text.codePointCount(0,text.length())));
        return text.substring(0,end);
    }

    private static Card card(Properties p) {
        Set<String> items=items(p);
        int frame=number(p,"frame",0,Looks.FRAMES-1,0);
        if (!owned(items,Looks.frame(frame))) frame=0;
        int bg=number(p,"bg",0,Looks.BACKGROUNDS-1,0);
        if (!owned(items,Looks.background(bg))) bg=0;
        return new Card(p.getProperty("name","?"),clean(p.getProperty("nick",""),NICK),
            clean(p.getProperty("about",""),ABOUT),image(p,"avatar",AVATAR_B64),
            number(p,"face",0,Looks.AVATARS-1,0),frame,bg,image(p,"bgimg",BACKGROUND_B64),
            number(p,"theme",0,Looks.THEMES-1,0),number(p,"badge",-1,5,-1),count(p,"play"),
            Boolean.parseBoolean(p.getProperty("mine")),Set.copyOf(items));
    }

    Card card() {
        if (library==null) return card(data);
        var view=new Properties(data);
        view.setProperty("mine",Boolean.toString(owns()));
        return card(view);
    }

    // Every account stored in this Minecraft profile, for the community page.
    static List<Card> cards(Path root) {
        var out=new ArrayList<Card>();
        if (root==null || !Files.isDirectory(root)) return out;
        try (var files=Files.newDirectoryStream(root,"user-*.properties")) {
            for (Path file:files) {
                var p=new Properties();
                try (var in=Files.newInputStream(file)) { p.load(in); }
                catch (IOException | IllegalArgumentException e) { continue; }
                if (p.getProperty("name","").matches("[A-Za-z0-9_]{3,16}")) out.add(card(p));
            }
        } catch (IOException e) { return out; }
        out.sort(Comparator.comparing(c->c.name().toLowerCase(Locale.ROOT)));
        return out;
    }

    // ---------------------------------------------------------------- customisation

    record Look(String nick,String about,String avatar,int face,int frame,int bg,String bgImage,int theme,int badge) {}

    void customize(Look look) throws IOException {
        if (!owns(Looks.frame(look.frame())) || !owns(Looks.background(look.bg())))
            throw new IllegalStateException("Item not owned");
        var next=new LinkedHashMap<String,String>();
        next.put("nick",clean(look.nick(),NICK));
        next.put("about",clean(look.about(),ABOUT));
        next.put("avatar",look.avatar().length()==AVATAR_B64?look.avatar():"");
        next.put("face",Integer.toString(Math.floorMod(look.face(),Looks.AVATARS)));
        next.put("frame",Integer.toString(look.frame()));
        next.put("bg",Integer.toString(look.bg()));
        next.put("bgimg",look.bgImage().length()==BACKGROUND_B64?look.bgImage():"");
        next.put("theme",Integer.toString(Math.floorMod(look.theme(),Looks.THEMES)));
        next.put("badge",Integer.toString(Math.max(-1,Math.min(5,look.badge()))));
        update(next);
    }

    // ---------------------------------------------------------------- playtime, points, items

    long play() { return count(data,"play"); }

    void addPlay(long ticks) throws IOException {
        if (ticks>0) update(Map.of("play",Long.toString(play()+ticks)));
    }

    private static Set<String> items(Properties p) {
        var set=new LinkedHashSet<String>();
        for (String id:p.getProperty("items","").split(",")) if (Looks.item(id)!=null) set.add(id);
        return set;
    }

    private static boolean owned(Set<String> items,Looks.Item item) {
        return item.cost()==0 || items.contains(item.id());
    }

    boolean owns(Looks.Item item) { return owned(items(data),item); }

    int points(int medals) {
        long earned=START_POINTS+(long)medals*MEDAL_POINTS+play()/1200*MINUTE_POINTS;
        return (int)Math.max(0,Math.min(Integer.MAX_VALUE,earned-count(data,"spent")));
    }

    boolean buy(Looks.Item item,int medals) throws IOException {
        if (owns(item)) return true;
        if (points(medals)<item.cost()) return false;
        var items=items(data);
        items.add(item.id());
        update(Map.of("items",String.join(",",items),"spent",Long.toString(count(data,"spent")+item.cost())));
        return true;
    }

    // ---------------------------------------------------------------- wallet and launches

    // MineCoin balance in cents.
    long wallet() { return library!=null?library.balance():count(data,"wallet"); }

    // Seconds since the epoch of the last launch, 0 if never launched.
    long lastLaunch() { return count(data,"last"); }

    void launched() throws IOException { update(Map.of("last",Long.toString(System.currentTimeMillis()/1000))); }

    // ---------------------------------------------------------------- reviews

    private static Path reviewFile(Path root,String game) { return root.resolve("reviews-"+game+".txt"); }

    // Newest first, one review per author.
    static List<Review> reviews(Path root,String game) {
        var out=new ArrayList<Review>();
        if (root==null || !game.matches("[a-z0-9_]+")) return out;
        Path file=reviewFile(root,game);
        if (!Files.isRegularFile(file)) return out;
        try {
            for (String line:Files.readAllLines(file,StandardCharsets.UTF_8)) {
                String[] p=line.split("\t",5);
                if (p.length!=5 || !p[1].matches("[A-Za-z0-9_]{3,16}")) continue;
                try {
                    out.add(new Review(Long.parseLong(p[0]),p[1],p[2].equals("1"),Math.max(0,Long.parseLong(p[3])),clean(p[4],REVIEW)));
                } catch (NumberFormatException ignored) {}
            }
        } catch (IOException e) { return out; }
        Collections.reverse(out);
        return out;
    }

    // Writes or replaces the author's review. Only owners of the game may review it.
    boolean review(Path root,String game,boolean positive,String text) throws IOException {
        String body=clean(text.replace('\t',' '),REVIEW);
        if (body.isEmpty() || !owns() || !game.matches("[a-z0-9_]+")) return false;
        Path file=reviewFile(root,game);
        var lines=new ArrayList<String>();
        if (Files.isRegularFile(file))
            for (String line:Files.readAllLines(file,StandardCharsets.UTF_8)) {
                String[] p=line.split("\t",3);
                if (p.length<3 || !p[1].equalsIgnoreCase(name())) lines.add(line);
            }
        lines.add(System.currentTimeMillis()/1000+"\t"+name()+"\t"+(positive?"1":"0")+"\t"+play()+"\t"+body);
        Path tmp=Files.createTempFile(root,"steamine-",".tmp");
        try {
            Files.write(tmp,lines,StandardCharsets.UTF_8);
            Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING);
        } finally { Files.deleteIfExists(tmp); }
        return true;
    }

    // ---------------------------------------------------------------- comments

    private static Path commentFile(Path root,String owner) {
        return root.resolve("comments-"+owner.toLowerCase(Locale.ROOT)+".txt");
    }

    // Newest first.
    static List<Comment> comments(Path root,String owner) {
        var out=new ArrayList<Comment>();
        if (root==null || !owner.matches("[A-Za-z0-9_]{3,16}")) return out;
        Path file=commentFile(root,owner);
        if (!Files.isRegularFile(file)) return out;
        try {
            for (String line:Files.readAllLines(file,StandardCharsets.UTF_8)) {
                String[] parts=line.split("\t",3);
                if (parts.length!=3 || !parts[1].matches("[A-Za-z0-9_]{3,16}")) continue;
                try { out.add(new Comment(Long.parseLong(parts[0]),parts[1],clean(parts[2],COMMENT))); }
                catch (NumberFormatException ignored) {}
            }
        } catch (IOException e) { return out; }
        Collections.reverse(out);
        return out;
    }

    static boolean comment(Path root,String owner,String author,String text) throws IOException {
        String body=clean(text.replace('\t',' '),COMMENT);
        if (body.isEmpty() || !owner.matches("[A-Za-z0-9_]{3,16}") || !author.matches("[A-Za-z0-9_]{3,16}")) return false;
        if (Files.notExists(userFile(root,owner))) return false;
        Path file=commentFile(root,owner);
        var lines=new ArrayList<String>();
        if (Files.isRegularFile(file)) lines.addAll(Files.readAllLines(file,StandardCharsets.UTF_8));
        lines.add(System.currentTimeMillis()/1000+"\t"+author+"\t"+body);
        while (lines.size()>COMMENTS_KEPT) lines.remove(0);
        Path tmp=Files.createTempFile(root,"steamine-",".tmp");
        try {
            Files.write(tmp,lines,StandardCharsets.UTF_8);
            Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING);
        } finally { Files.deleteIfExists(tmp); }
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
}
