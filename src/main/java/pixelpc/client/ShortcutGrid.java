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
    boolean dragging,failed,selecting;
    int left,top,right,bottom;
    private Set<String> selected=new HashSet<>();
    private Set<String> previous=Set.of();
    int count() { return selected.size(); }
    boolean selected(String key) { return selected.contains(key); }
    boolean group() { return held!=null && count()>1; }
    boolean captured() { return held!=null || selecting; }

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
        selected.clear();
    }
    void selectPage() {
        deselect();
        for (int i=page*COUNT;i<(page+1)*COUNT;i++) if (at(i)!=null) selected.add(at(i));
    }
    void compact() {
        deselect();
        var current=keys;
        keys=List.of();
        saved.clear();
        arrange(current);
        occupied.forEach((slot,key)->saved.put(key,slot));
        save();
    }
    int pages() { return Math.max(1,Math.ceilDiv(keys.size(),COUNT)); }
    void turn(int step) { cancel(); selected.clear(); page=Math.floorMod(page+step,pages()); }
    static int x(int slot) { return 3+60*(slot%COUNT/ROWS); }
    static int y(int slot) { return 9+32*(slot%ROWS); }
    int hit(double x,double y) {
        if (x<3 || x>=423 || y<9 || y>=201) return -1;
        return page*COUNT+(int)((x-3)/60)*ROWS+(int)((y-9)/32);
    }
    String at(int slot) { return occupied.get(slot); }
    void press(double x,double y) {
        cancel();
        held=at(hit(x,y));
        selecting=held==null && x>=0 && x<424 && y>=0 && y<218;
        if (selecting) {
            previous=selected;
            selected=new HashSet<>();
        } else if (!selected.contains(held)) selected.clear();
        startX=x;
        startY=y;
        dragging=false;
    }
    void move(double x,double y) {
        if (!captured()) return;
        if (Math.hypot(x-startX,y-startY)>=4) dragging=true;
        if (!selecting || !dragging) return;
        left=Math.clamp((int)Math.floor(Math.min(x,startX)),0,423);
        top=Math.clamp((int)Math.floor(Math.min(y,startY)),0,217);
        right=Math.clamp((int)Math.ceil(Math.max(x,startX)),left+1,424);
        bottom=Math.clamp((int)Math.ceil(Math.max(y,startY)),top+1,218);
        selected.clear();
        for (int i=page*COUNT;i<(page+1)*COUNT;i++) {
            String key=at(i);
            if (key!=null && x(i)<right && x(i)+58>left && y(i)<bottom && y(i)+31>top)
                selected.add(key);
        }
    }
    void cancel() {
        if (selecting) selected=previous;
        previous=Set.of();
        selecting=dragging=false;
        held=null;
    }
    void deselect() { cancel(); selected.clear(); }

    // Translate the entire group or leave all positions unchanged.
    int destination(int slot,int target) {
        if (target<0 || !group()) return -1;
        int from=hit(startX,startY);
        int row=slot%ROWS+target%ROWS-from%ROWS;
        int col=slot/ROWS+target/ROWS-from/ROWS;
        if (row<0 || row>=ROWS || col<page*COUNT/ROWS || col>=(page+1)*COUNT/ROWS) return -1;
        return col*ROWS+row;
    }
    boolean canPlace(int target) {
        for (var e:occupied.entrySet()) if (selected(e.getValue())) {
            int dest=destination(e.getKey(),target);
            if (dest<0 || at(dest)!=null && !selected(at(dest))) return false;
        }
        return true;
    }
    String release(double x,double y) {
        move(x,y);
        if (selecting) {
            selecting=false;
            cancel();
            return null;
        }
        if (held==null) return null;
        int from=hit(startX,startY),to=hit(x,y);
        String click=!dragging && from==to?held:null;
        if (dragging && to>=0 && from!=to) {
            if (group()) {
                if (!canPlace(to)) { cancel(); return null; }
                var moved=new HashMap<Integer,String>();
                occupied.forEach((slot,key)->{
                    if (selected(key)) moved.put(destination(slot,to),key);
                });
                occupied.values().removeIf(this::selected);
                occupied.putAll(moved);
            } else {
                String other=occupied.put(to,held);
                if (other==null) occupied.remove(from); else occupied.put(from,other);
            }
            occupied.forEach((slot,key)->saved.put(key,slot));
            save();
        }
        if (click!=null) selected.clear();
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
