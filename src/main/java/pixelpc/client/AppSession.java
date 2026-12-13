package pixelpc.client;

import java.util.List;
import java.util.function.IntConsumer;

final class AppSession {
    private static final int PAGE_SIZE=6;
    private final List<DesktopApp> catalog;
    private final IntConsumer preview;
    final AppTabs<DesktopApp> tabs=new AppTabs<>();
    private int page;

    AppSession(List<DesktopApp> catalog,IntConsumer preview) {
        this.catalog=catalog;
        this.preview=preview;
        for (var entry:catalog) {
            if (!(entry instanceof pixelpc.client.apps.steamine.App store)) continue;
            for (var game:catalog) {
                if (game instanceof pixelpc.client.apps.mine.App mine)
                    store.bindMine(()->open(mine),mine::stats,()->tabs.contains(mine));
            }
        }
    }

    int pages() { return Math.max(1,Math.ceilDiv(catalog.size(),PAGE_SIZE)); }
    String pageLabel() { return (page+1)+"/"+pages(); }
    void turn(int step) { page=Math.floorMod(page+step,pages()); }
    int rows() { return Math.min(PAGE_SIZE,catalog.size()-page*PAGE_SIZE); }
    DesktopApp at(int row) { return catalog.get(page*PAGE_SIZE+row); }
    void launch(int row) { if (row>=0 && row<rows()) open(at(row)); }

    void open(DesktopApp app) {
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
