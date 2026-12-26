package pixelpc.client;

import java.util.List;
import java.util.function.IntConsumer;

final class AppSession {
    private static final int PAGE_SIZE=6;
    private final List<DesktopApp> catalog;
    private final IntConsumer preview;
    final AppTabs<DesktopApp> tabs=new AppTabs<>();
    private int page;
    private pixelpc.PcSpecs specs;
    private DesktopApp pending;
    private java.util.function.BiConsumer<DesktopApp,String> denied=(app,missing)->{};
    void onDenied(java.util.function.BiConsumer<DesktopApp,String> listener) { denied=listener; }
    static pixelpc.Edition.Needs requirements(DesktopApp app) {
        var pkg=app.getClass().getPackageName();
        String id=app instanceof pixelpc.client.apps.steamine.SteamineGame game
                ?game.steamineId():pkg.substring(pkg.lastIndexOf('.')+1);
        return pixelpc.Edition.software(id);
    }
    private pixelpc.PcSpecs.Load load;
    boolean throttled;
    int cpuBoost,gpuBoost;
    private boolean delay;
    private int remaining;
    void hardware(pixelpc.PcSpecs specs) {
        this.specs=specs;
        if (steam!=null) steam.hardware(specs);
        for (var app:catalog) if (app instanceof pixelpc.client.apps.snake.App snake) snake.graphics(specs.gpu());
    }
    static int accelerate(int ticks,int boost) {
        return ticks==0?0:Math.max(1,Math.round(ticks*100f/(100+boost)));
    }
    boolean game(DesktopApp app) { return app==gated || games.containsKey(app); }
    int demand(DesktopApp app) {
        if (game(app)) return 6;
        if (app instanceof pixelpc.client.apps.mineium.App) return 8;
        if (app==steam) return 4;
        if (app instanceof pixelpc.client.apps.minebank.App || app instanceof pixelpc.client.apps.minecord.App
                || app instanceof pixelpc.client.apps.minetify.App) return 2;
        return 1;
    }
    int memory() {
        int used=specs==null?2:specs.system().memory;
        for (int i=0;i<tabs.size();i++) used+=demand(tabs.at(i));
        return used;
    }
    DesktopApp loading() { return pending; }
    int progress() { return pending==null?100:100-remaining*100/load.ticks(); }
    String limit() { return load.limit(); }
    boolean cancelLaunch() {
        if (pending==null) return false;
        pending=null;
        remaining=0;
        return true;
    }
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

    private DesktopApp gated;
    // Other games sold through Steamine, hidden until owned and installed on this PC.
    private final java.util.Map<DesktopApp,String> games=new java.util.IdentityHashMap<>();
    private pixelpc.client.apps.steamine.App steam;
    private final List<DesktopApp> visible=new java.util.ArrayList<>();

    List<DesktopApp> launchable() { return List.copyOf(visible); }

    private void refresh() {
        visible.clear();
        for (var app:catalog) if (allowed(app)) visible.add(app);
        if (gated!=null && !steam.canPlay()) close(gated);
        for (var entry:games.entrySet()) if (!steam.canPlay(entry.getValue())) close(entry.getKey());
        page=Math.min(page,pages()-1);
    }

    private java.util.function.Predicate<DesktopApp> installed=app->true;
    void installations(java.util.function.Predicate<DesktopApp> filter) {
        installed=filter;
        refresh();
    }
    List<DesktopApp> available() { return catalog.stream().filter(this::licensed).toList(); }
    private boolean allowed(DesktopApp app) { return installed.test(app) && licensed(app); }
    private boolean licensed(DesktopApp app) {
        if (app==gated) return steam.canPlay();
        String game=games.get(app);
        return game==null || steam.canPlay(game);
    }

    void linkGame(pixelpc.client.apps.steamine.App store,DesktopApp app,pixelpc.client.apps.steamine.SteamineGame game) {
        steam=store;
        games.put(app,game.steamineId());
        store.onAccessChanged(this::refresh);
        store.bindGame(game.steamineId(),()->open(app),game::record);
    }

    AppSession(List<DesktopApp> catalog,IntConsumer preview) {
        this(catalog,preview,new WindowLayout(null));
    }
    AppSession(List<DesktopApp> catalog,IntConsumer preview,WindowLayout layout) {
        this.layout=layout;
        this.catalog=catalog;
        this.preview=preview;
        for (var entry:catalog) {
            if (!(entry instanceof pixelpc.client.apps.steamine.App store)) continue;
            for (var game:catalog) {
                if (game instanceof pixelpc.client.apps.mine.App mine) {
                    linkMine(store,mine,mine::stats);
                } else if (game instanceof pixelpc.client.apps.steamine.SteamineGame sold) {
                    linkGame(store,game,sold);
                }
            }
        }
        refresh();
    }

    void linkMine(pixelpc.client.apps.steamine.App store,DesktopApp mine,
                  java.util.function.Supplier<pixelpc.client.apps.mine.MineStats> stats) {
        gated=mine;
        steam=store;
        store.onAccessChanged(this::refresh);
        store.bindMine(()->open(mine),stats,()->tabs.contains(mine));
        refresh();
    }

    int pages() { return Math.max(1,Math.ceilDiv(visible.size(),PAGE_SIZE)); }
    String pageLabel() { return (page+1)+"/"+pages(); }
    void turn(int step) { page=Math.floorMod(page+step,pages()); }
    int rows() { return Math.min(PAGE_SIZE,visible.size()-page*PAGE_SIZE); }
    DesktopApp at(int row) { return visible.get(page*PAGE_SIZE+row); }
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
        if (app!=null && !allowed(app)) return;
        if (app!=null && specs!=null && !requirements(app).supports(specs)) {
            denied.accept(app,requirements(app).summary(specs));
            return;
        }
        if (app!=null && app==pending) return;
        cancelLaunch();
        if (specs!=null && app!=null && !tabs.contains(app)) {
            pending=app;
            load=specs.launch(game(app),memory(),demand(app));
            if (!throttled && (cpuBoost>0 || gpuBoost>0)) {
                load=new pixelpc.PcSpecs.Load(accelerate(load.cpu(),cpuBoost),load.disk(),
                    accelerate(load.gpu(),gpuBoost),load.swap());
            }
            remaining=load.ticks();
            return;
        }
        activate(app);
    }

    private void activate(DesktopApp app) {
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
        if (pending==app) cancelLaunch();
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
        if (pending!=null && (!throttled || (delay=!delay)) && --remaining<=0) {
            var app=pending;
            pending=null;
            if (allowed(app)) activate(app);
        }
        for (int i=0;i<tabs.size();i++) {
            var app=tabs.at(i);
            app.tick(app==tabs.selected);
        }
    }

    void dispose() {
        cancelLaunch();
        if (tabs.selected!=null) tabs.selected.focus(false);
        for (int i=0;i<tabs.size();i++) tabs.at(i).close();
        for (var app:catalog) app.dispose();
    }
}
