package pixelpc.client;

import java.util.ArrayList;
import net.minecraft.client.gui.GuiGraphicsExtractor;

public class AppSessionTest {
    private static final class Fake implements DesktopApp {
        int opened,closed,visibleTicks,backgroundTicks,disposed;
        boolean focused;
        public String title() { return "test"; }
        public void icon(GuiGraphicsExtractor g) {}
        public void render(GuiGraphicsExtractor g,int x,int y) {}
        public int preview() { return 3; }
        public void open() { opened++; }
        public void focus(boolean show) { assert focused!=show; focused=show; }
        public void tick(boolean visible) {
            assert visible==focused;
            if (visible) visibleTicks++; else backgroundTicks++;
        }
        public void close() { assert !focused; closed++; }
        public void dispose() { disposed++; }
    }

    public static void main(String[] args) throws Exception {
        var catalog=new ArrayList<DesktopApp>();
        for (int i=0;i<13;i++) catalog.add(new Fake());
        var previews=new ArrayList<Integer>();
        var session=new AppSession(catalog,previews::add);
        var tabs=session.tabs;
        var first=(Fake)catalog.getFirst();
        assert session.rows()==6 && session.pages()==3;
        session.launch(0);
        session.launch(0);
        session.tick();
        session.open(null);
        assert previews.getLast()==0 && !first.focused;
        session.tick();
        assert first.visibleTicks==1 && first.backgroundTicks==1;
        session.launch(0);
        assert first.opened==1 && previews.getLast()==3;
        session.turn(-1);
        assert session.rows()==1 && session.at(0)==catalog.getLast();
        session.launch(1);
        assert tabs.selected==first;
        session.turn(1);
        for (int i=0;i<catalog.size();i++) {
            if (i>0 && i%6==0) session.turn(1);
            session.launch(i%6);
            assert tabs.selected==catalog.get(i);
            assert tabs.end()==i+1 && tabs.left(tabs.end())<=247;
            assert tabs.hit(247)==-1 && tabs.hit(57)==-1;
            for (int j=tabs.first();j<tabs.end();j++) {
                assert tabs.hit(tabs.left(j))==j;
                assert tabs.hit(tabs.left(j+1)-0.1)==j;
            }
        }
        session.open(tabs.cycle(1));
        assert tabs.first()==0 && first.focused && tabs.overflow();
        session.close(catalog.get(3));
        assert first.focused;
        session.close(first);
        assert ((Fake)catalog.getLast()).focused;
        assert session.hit(150,80)==catalog.getLast();
        session.minimize();
        assert tabs.selected==catalog.get(11) && tabs.contains(catalog.getLast());
        session.open(catalog.get(2));
        assert session.hit(150,80)==catalog.get(2) && tabs.at(0)==catalog.get(1);
        var frame=session.frame(tabs.selected);
        var stack=java.util.List.copyOf(session.windows);
        session.toggleDesktop();
        assert session.hit(150,80)==null && tabs.selected==null;
        session.toggleDesktop();
        assert session.windows.equals(stack) && tabs.selected==catalog.get(2);
        assert !session.windows.contains(catalog.getLast());
        session.toggleDesktop();
        session.close(catalog.get(4));
        session.toggleDesktop();
        assert !session.windows.contains(catalog.get(4)) && tabs.selected==catalog.get(2);
        session.open(null);
        assert session.windows.isEmpty() && session.hit(150,80)==null && tabs.selected==null;
        session.open(catalog.get(2));
        assert session.frame(tabs.selected)==frame && session.windows.size()==1;
        session.close(tabs.selected);
        assert tabs.selected==null && tabs.size()>0;
        for (int i=0;i<tabs.size();i++) session.open(tabs.at(i));
        while (tabs.size()>6) session.close(tabs.selected);
        assert !tabs.overflow() && tabs.first()==0;
        session.dispose();
        for (var app:catalog) {
            var fake=(Fake)app;
            assert fake.opened==1 && fake.closed==1 && fake.disposed==1;
        }
        var store=new pixelpc.client.apps.steamine.App(null);
        var apps=new ArrayList<DesktopApp>(catalog.subList(0,6));
        apps.add(store);
        var desktop=new AppSession(apps,n->{});
        desktop.turn(1);
        assert desktop.rows()==1 && desktop.at(0)==store;
        desktop.launch(0);
        var bar=desktop.tabs;
        assert bar.size()==1 && bar.selected==store;
        desktop.open(null);
        assert bar.selected==null && bar.contains(store);
        desktop.open(bar.at(bar.hit(bar.left(0)+14)));
        assert bar.selected==store && bar.size()==1;
        desktop.close(store);
        assert bar.size()==0;
        var root=java.nio.file.Files.createTempDirectory("store-session");
        try {
            var client=new pixelpc.client.apps.steamine.App(root,java.util.UUID.randomUUID());
            var mine=new Fake();
            var shell=new AppSession(java.util.List.of(mine,client),n->{});
            shell.linkMine(client,mine,()->null);
            assert shell.rows()==1 && shell.at(0)==client;
            shell.open(mine);
            assert shell.tabs.size()==0 && !shell.launchable().contains(mine);
            shell.launch(0);
            client.click(62,166);
            client.type("tester");
            client.click(192,108);
            client.type("112233");
            client.click(192,140);
            client.type("112233");
            client.click(222,170);
            for (int i=0;i<2000 && !client.signedIn();i++) {
                shell.tick();
                Thread.sleep(5);
            }
            assert client.signedIn();
            client.click(330,185);
            client.click(250,135);
            assert shell.rows()==1;
            client.click(150,136);
            for(int i=0;i<99;i++) shell.tick();
            assert shell.rows()==1;
            shell.tick();
            assert shell.rows()==2 && shell.at(0)==mine;
            client.click(150,136);
            assert shell.tabs.selected==mine && shell.launchable().contains(mine) && shell.windows.contains(mine);
            shell.open(client);
            client.click(350,32);
            client.click(340,114);
            assert shell.rows()==1 && !shell.tabs.contains(mine);
            assert mine.closed==1 && !shell.windows.contains(mine) && !shell.launchable().contains(mine);
        } finally {
            try(var files=java.nio.file.Files.list(root)) {
                for(var file:files.toList()) java.nio.file.Files.delete(file);
            }
            java.nio.file.Files.delete(root);
        }
        System.out.println("App lifecycle, 13 apps, overflow tabs and paging passed");
    }
}
