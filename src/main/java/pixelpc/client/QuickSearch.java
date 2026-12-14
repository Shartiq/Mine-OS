package pixelpc.client;

import java.util.*;
import pixelpc.Drive;

final class QuickSearch {
    static final int ROWS=6;
    record Item(String name, String path, DesktopApp app, Drive.Entry entry) {}
    private final List<Item> index=new ArrayList<>();
    List<Item> results=List.of();
    String query="";
    int selected,first;

    void rebuild(List<DesktopApp> apps,Drive disk) {
        index.clear();
        for (var app:apps) index.add(new Item(app.title(),"",app,null));
        if (disk!=null) indexFolder(disk,0,"/");
        filter(query);
    }
    private void indexFolder(Drive disk,int parent,String path) {
        for (var entry:disk.list(parent)) {
            index.add(new Item(entry.name(),path,null,entry));
            if (entry.folder()) indexFolder(disk,entry.id(),path+entry.name()+"/");
        }
    }
    private static String normalize(String text) {
        return text.toLowerCase(Locale.ROOT).replace('ё','е');
    }
    void filter(String value) {
        query=value;
        String needle=normalize(value.strip());
        var matches=new ArrayList<Item>();
        var rest=new ArrayList<Item>();
        for (var item:index) {
            String name=normalize(item.name);
            if (name.startsWith(needle)) matches.add(item);
            else if (name.contains(needle)) rest.add(item);
        }
        matches.addAll(rest);
        results=matches;
        first=selected=0;
    }
    void type(String input) {
        var out=new StringBuilder(query);
        input.codePoints().filter(ch->!Character.isISOControl(ch) && ch!='§')
            .limit(48-query.codePointCount(0,query.length())).forEach(out::appendCodePoint);
        filter(out.toString());
    }
    void backspace() {
        if (!query.isEmpty()) filter(query.substring(0,query.offsetByCodePoints(query.length(),-1)));
    }
    void move(int delta) {
        if (results.isEmpty()) return;
        selected=Math.clamp(selected+delta,0,results.size()-1);
        first=Math.clamp(first,Math.max(0,selected-ROWS+1),selected);
    }
}
