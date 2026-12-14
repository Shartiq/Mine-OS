package pixelpc.client;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;

final class ShortcutGrid {
    static final int ROWS=6, COUNT=42;
    private final Path path;
    private final Map<String,Integer> saved=new HashMap<>();
    private final Map<Integer,String> occupied=new HashMap<>();
    private List<String> keys=List.of();
    int page;
    String held;
    private double startX,startY;
    boolean dragging,failed;

    ShortcutGrid(Path path) {
        this.path=path;
        if (path==null || Files.notExists(path)) return;
        try (var in=Files.newInputStream(path)) {
            var props=new Properties();
            props.load(in);
            for (String key:props.stringPropertyNames()) {
                int slot=Integer.parseInt(props.getProperty(key));
                if (slot>=0 && slot<COUNT*32) saved.put(key,slot);
            }
        } catch (IOException | IllegalArgumentException e) { failed=true; }
    }
    void arrange(List<String> items) {
        if (items.equals(keys)) return;
        keys=List.copyOf(items);
        occupied.clear();
        int pages=Math.max(1,Math.ceilDiv(keys.size(),COUNT));
        List<String> missing=new ArrayList<>();
        for (String key:keys) {
            int slot=saved.getOrDefault(key,-1);
            if (slot<0 || slot>=COUNT*pages || occupied.putIfAbsent(slot,key)!=null) missing.add(key);
        }
        int next=0;
        for (String key:missing) {
            while (occupied.containsKey(next)) next++;
            occupied.put(next++,key);
        }
        page=Math.min(page,pages-1);
        cancel();
    }
    int pages() { return Math.max(1,Math.ceilDiv(keys.size(),COUNT)); }
    void turn(int step) { cancel(); page=Math.floorMod(page+step,pages()); }
    static int x(int slot) { return 3+60*(slot%COUNT/ROWS); }
    static int y(int slot) { return 9+32*(slot%ROWS); }
    int hit(double x,double y) {
        if (x<3 || x>=423 || y<9 || y>=201) return -1;
        return page*COUNT+(int)((x-3)/60)*ROWS+(int)((y-9)/32);
    }
    String at(int slot) { return occupied.get(slot); }
    void press(double x,double y) {
        held=at(hit(x,y));
        startX=x;
        startY=y;
        dragging=false;
    }
    void move(double x,double y) {
        if (held!=null && Math.hypot(x-startX,y-startY)>=4) dragging=true;
    }
    void cancel() { held=null; dragging=false; }
    String release(double x,double y) {
        if (held==null) return null;
        move(x,y);
        int from=hit(startX,startY),to=hit(x,y);
        String click=!dragging && from==to?held:null;
        if (dragging && to>=0 && from!=to) {
            String other=occupied.put(to,held);
            if (other==null) occupied.remove(from); else occupied.put(from,other);
            occupied.forEach((slot,key)->saved.put(key,slot));
            save();
        }
        cancel();
        return click;
    }
    private void save() {
        if (path==null) return;
        var props=new Properties();
        saved.forEach((key,slot)->props.setProperty(key,slot.toString()));
        try {
            Files.createDirectories(path.getParent());
            Path tmp=Files.createTempFile(path.getParent(),"layout-",".tmp");
            try {
                try (var out=Files.newOutputStream(tmp)) { props.store(out,"Mine-OS shortcuts"); }
                Files.move(tmp,path,StandardCopyOption.REPLACE_EXISTING);
                failed=false;
            } finally { Files.deleteIfExists(tmp); }
        } catch (IOException e) { failed=true; }
    }
}
