package pixelpc.client;

import java.util.ArrayList;

// Stable order, one tab per app. A null selection shows the desktop.
final class AppTabs<T> {
    private final ArrayList<T> items=new ArrayList<>();
    T selected;

    boolean contains(T app) { return items.contains(app); }
    int size() { return items.size(); }
    T at(int index) { return items.get(index); }

    boolean select(T app) {
        selected=app;
        return app!=null && !contains(app) && items.add(app);
    }

    void close(T app) {
        int index=items.indexOf(app);
        if (index<0) return;
        items.remove(index);
        if (selected==app) selected=items.isEmpty()?null:items.get(Math.min(index,size()-1));
    }

    T cycle(int step) {
        if (items.isEmpty()) return null;
        if (selected==null) return step>0?items.getFirst():items.getLast();
        return items.get(Math.floorMod(items.indexOf(selected)+step,size()));
    }

    // Reserve extra space for the active title when all six apps are open.
    int width(T app) {
        int extra=selected==null?0:30;
        return Math.min(88,(281-extra)/size()+(selected==app?extra:0));
    }

    int left(int index) {
        int x=9;
        for (int i=0;i<index;i++) x+=width(at(i));
        return x;
    }

    int hit(double x) {
        if (x<9) return -1;
        for (int i=0;i<size();i++) if (x<left(i+1)) return i;
        return -1;
    }
}
