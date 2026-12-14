package pixelpc.client;

import java.util.List;
import java.util.function.IntConsumer;

final class AppSession {
    private static final int PAGE_SIZE=6;
    private final List<DesktopApp> catalog;
    private final IntConsumer preview;
    final AppTabs<DesktopApp> tabs=new AppTabs<>();
    private int page;
    final WindowLayout layout;
    void remember(DesktopApp app) { if (app!=null) layout.remember(app,frame(app)); }
    boolean dock(int key) {
        var app=tabs.selected;
        if (app==null) return false;
        var frame=frame(app);
        switch (key) {
            case 263 -> frame.dock(WindowFrame.LEFT);
            case 262 -> frame.dock(WindowFrame.RIGHT);
            case 265 -> frame.dock(WindowFrame.MAX);
            case 264 -> {
                if (frame.maximized()) frame.toggle();
                else { minimize(); return true; }
            }
            default -> { return false; }
        }
        remember(app);
        return true;
    }
    // Visible windows run back to front, independently of the stable taskbar order.
    final java.util.ArrayList<DesktopApp> windows=new java.util.ArrayList<>();
    private List<DesktopApp> hidden=List.of();
    private final java.util.Map<DesktopApp,WindowFrame> frames=new java.util.IdentityHashMap<>();
    WindowFrame frame(DesktopApp app) { return frames.get(app); }
    DesktopApp hit(double x,double y) {
        for (int i=windows.size()-1;i>=0;i--) {
            DesktopApp app=windows.get(i);
            if (frame(app).box.contains(x,y)) return app;
        }
        return null;
    }

    AppSession(List<DesktopApp> catalog,IntConsumer preview) {
        this(catalog,preview,new WindowLayout(null));
    }
    AppSession(List<DesktopApp> catalog,IntConsumer preview,WindowLayout layout) {
        this.layout=layout;
        this.catalog=catalog;
        this.preview=preview;
    }

    int pages() { return Math.max(1,Math.ceilDiv(catalog.size(),PAGE_SIZE)); }
    String pageLabel() { return (page+1)+"/"+pages(); }
    void turn(int step) { page=Math.floorMod(page+step,pages()); }
    int rows() { return Math.min(PAGE_SIZE,catalog.size()-page*PAGE_SIZE); }
    DesktopApp at(int row) { return catalog.get(page*PAGE_SIZE+row); }
    void launch(int row) { if (row>=0 && row<rows()) open(at(row)); }

    void toggleDesktop() {
        if (!windows.isEmpty()) {
            var previous=List.copyOf(windows);
            open(null);
            hidden=previous;
        } else if (!hidden.isEmpty()) {
            for (var app:hidden) if (tabs.contains(app)) windows.add(app);
            hidden=List.of();
            if (!windows.isEmpty()) open(windows.getLast());
        }
    }

    void open(DesktopApp app) {
        hidden=List.of();
        if (app==tabs.selected) return;
        if (tabs.selected!=null) tabs.selected.focus(false);
        if (app==null) windows.clear();
        else {
            boolean hiddenBefore=!windows.remove(app);
            var frame=frames.computeIfAbsent(app,key->layout.create(key,windows.size()));
            if (hiddenBefore) frame.show(System.nanoTime());
            windows.add(app);
        }
        if (tabs.select(app)) app.open();
        focus();
    }

    private void focus() {
        var app=tabs.selected;
        if (app!=null) app.focus(true);
        preview.accept(app==null?0:app.preview());
    }

    void minimize() {
        if (tabs.selected==null) return;
        windows.remove(tabs.selected);
        tabs.selected.focus(false);
        tabs.select(windows.isEmpty()?null:windows.getLast());
        focus();
    }

    void close(DesktopApp app) {
        if (!tabs.contains(app)) return;
        boolean active=tabs.selected==app;
        if (active) app.focus(false);
        app.close();
        windows.remove(app);
        tabs.close(app);
        if (active) {
            tabs.select(windows.isEmpty()?null:windows.getLast());
            focus();
        }
    }

    void tick() {
        for (int i=0;i<tabs.size();i++) {
            var app=tabs.at(i);
            app.tick(app==tabs.selected);
        }
    }

    void dispose() {
        if (tabs.selected!=null) tabs.selected.focus(false);
        for (int i=0;i<tabs.size();i++) tabs.at(i).close();
        for (var app:catalog) app.dispose();
    }
}
