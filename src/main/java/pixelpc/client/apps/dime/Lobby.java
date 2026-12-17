package pixelpc.client.apps.dime;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.stream.IntStream;

final class Lobby {
    static final String[] TITLES={"Slots","Crash","Plinko","Blackjack","Roulette","Poker"};
    private static final String[] ALIASES={"слоты слоти барабаны","краш ракета график","плинко плінко шарик","блэкджек блекджек карты карти","рулетка колесо","покер техас холдем texas hold’em holdem hold'em"};
    static final int HOME=0, FAV=1, RECENT=2, SETTINGS=3;
    final Set<Integer> favorites=new LinkedHashSet<>();
    final List<Integer> recent=new ArrayList<>();
    int section,game=-1,hero,offset,botLevel=1;
    boolean compact,search,animations=true,sound=true;
    String query="";
    int[] games() {
        IntStream list=switch(section) {
            case FAV -> favorites.stream().mapToInt(Integer::intValue);
            case RECENT -> recent.stream().mapToInt(Integer::intValue);
            default -> IntStream.range(0,TITLES.length);
        };
        String q=query.strip().toLowerCase(Locale.ROOT);
        return list.filter(i->(TITLES[i].toLowerCase(Locale.ROOT)+" "+ALIASES[i]).contains(q)).toArray();
    }
    void go(int page) {
        section=page; game=-1; offset=0; query=""; search=false;
    }
    void view(int i) {
        game=i; search=false;
        recent.remove(Integer.valueOf(i)); recent.addFirst(i);
    }
    void star(int i) { if (!favorites.remove(i)) favorites.add(i); }
    boolean back() {
        if (game>=0) game=-1;
        else if (search || !query.isEmpty()) { search=false; query=""; offset=0; }
        else if (section!=HOME) go(HOME);
        else return false;
        return true;
    }
    void save(Path file) throws IOException {
        var prefs=new Properties();
        prefs.setProperty("botLevel",""+botLevel);
        prefs.setProperty("sound",""+sound);
        prefs.setProperty("animations",""+animations);
        prefs.setProperty("compact",""+compact);
        for (int i:favorites) prefs.setProperty("star."+i,"true");
        Files.createDirectories(file.getParent());
        try (var out=Files.newOutputStream(file)) { prefs.store(out,"Dime Casino"); }
    }
    void load(Path file) throws IOException {
        if (!Files.isRegularFile(file)) return;
        var prefs=new Properties();
        try (var in=Files.newInputStream(file)) { prefs.load(in); }
        botLevel=switch(prefs.getProperty("botLevel","1")) { case "0"->0; case "2"->2; default->1; };
        sound=Boolean.parseBoolean(prefs.getProperty("sound","true"));
        animations=Boolean.parseBoolean(prefs.getProperty("animations","true"));
        compact=Boolean.parseBoolean(prefs.getProperty("compact","false"));
        favorites.clear();
        for (int i=0;i<TITLES.length;i++) if ("true".equals(prefs.getProperty("star."+i))) favorites.add(i);
    }
}
