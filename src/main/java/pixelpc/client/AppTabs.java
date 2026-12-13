package pixelpc.client;

import java.util.ArrayList;

// Stable order, one tab per app. A null selection shows the desktop.
final class AppTabs<T> {
    private final ArrayList<T> items=new ArrayList<>();
    T selected;
    private int first;

    boolean contains(T app) { return items.contains(app); }
    int size() { return items.size(); }
    T at(int index) { return items.get(index); }

    boolean select(T app) {
        selected=app;
        boolean added=app!=null && !contains(app) && items.add(app);
        revealSelection();
        return added;
    }

    void close(T app) {
        int index=items.indexOf(app);
        if (index<0) return;
        items.remove(index);
        if (selected==app) selected=items.isEmpty()?null:items.get(Math.min(index,size()-1));
        revealSelection();
    }

    T cycle(int step) {
        if (items.isEmpty()) return null;
        if (selected==null) return step>0?items.getFirst():items.getLast();
        return items.get(Math.floorMod(items.indexOf(selected)+step,size()));
    }

    static final int LEFT=61, SLOT=30;
    boolean overflow() { return size()>6; }
    int first() { return first; }
    int end() { return Math.min(size(),first+capacity()); }
    private int capacity() { return overflow()?5:6; }
    private void revealSelection() {
        int index=items.indexOf(selected);
        if (index>=0) first=Math.clamp(first,index-capacity()+1,index);
        first=Math.clamp(first,0,Math.max(0,size()-capacity()));
    }
    int left(int index) { return LEFT+(overflow()?16:0)+(index-first)*SLOT; }

    int hit(double x) {
        if (x<left(first)) return -1;
        for (int i=first;i<end();i++) if (x<left(i+1)) return i;
        return -1;
    }
}
