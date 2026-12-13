package pixelpc.client;

import java.util.List;
import java.util.function.IntConsumer;

final class AppSession {
    private static final int PAGE_SIZE=6;
    private final List<DesktopApp> catalog;
    private final IntConsumer preview;
    final AppTabs<DesktopApp> tabs=new AppTabs<>();
    private int page;
    private DesktopApp gated;
    private pixelpc.client.apps.steamine.App steam;
    private final List<DesktopApp> visible=new java.util.ArrayList<>();

    private void refresh() {
        visible.clear();
        for (var app:catalog) if (app!=gated || steam.canPlay()) visible.add(app);
        if (gated!=null && !steam.canPlay()) close(gated);
        page=Math.min(page,pages()-1);
    }

    AppSession(List<DesktopApp> catalog,IntConsumer preview) {
        this.catalog=catalog;
        this.preview=preview;
        for (var entry:catalog) {
            if (!(entry instanceof pixelpc.client.apps.steamine.App store)) continue;
            for (var game:catalog) {
                if (game instanceof pixelpc.client.apps.mine.App mine) {
                    linkMine(store,mine,mine::stats);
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

    void open(DesktopApp app) {
        if (app!=null && app==gated && !steam.canPlay()) return;
        if (app==tabs.selected) return;
        if (tabs.selected!=null) tabs.selected.focus(false);
        if (tabs.select(app)) app.open();
        focus();
    }

    private void focus() {
        var app=tabs.selected;
        if (app!=null) app.focus(true);
        preview.accept(app==null?0:app.preview());
    }

    void close(DesktopApp app) {
        if (!tabs.contains(app)) return;
        boolean active=tabs.selected==app;
        if (active) app.focus(false);
        app.close();
        tabs.close(app);
        if (active) focus();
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
