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

    private static int launchTicks(int cpu) {
        var app=new Fake();
        var session=new AppSession(java.util.List.of(app),n->{});
        var pc=new pixelpc.PcSpecs(3,32,16,pixelpc.Medium.ssd_1024);
        session.hardware(pc);
        var manager=new TaskManager(session,pc,null);
        manager.sensors(pixelpc.TowerCooling.Status.read(cpu+" 76 30 29 100 100 100 100 149796 0 30 70 100 30 70 100 0 0 0 -1"));
        session.open(app);
        int ticks=0;
        while (session.loading()!=null && ticks<2000) { session.tick(); ticks++; }
        assert app.opened==1;
        session.dispose();
        return ticks;
    }
    public static void main(String[] args) throws Exception {
        int normal=launchTicks(84), hot=launchTicks(85);
        assert hot>=normal*2-1 && hot<=normal*2;
        System.out.println("TH-11 app launch below/at throttle: "+normal+"/"+hot+" ticks");
        var one=new Fake();
        var two=new Fake();
        var shellTasks=new AppSession(java.util.List.of(one,two),n->{});
        shellTasks.open(one);
        shellTasks.open(two);
        var manager=new TaskManager(shellTasks,pixelpc.PcSpecs.LEGACY,null);
        manager.show();
        int activeGpu=manager.percent(1);
        assert manager.percent(0)>3 && manager.percent(2)==50;
        shellTasks.minimize();
        manager.show();
        assert manager.percent(1)<activeGpu;
        manager.key(264);
        manager.key(257);
        assert shellTasks.tabs.selected==two && !manager.open;
        manager.show();
        manager.key(261);
        manager.key(256);
        assert two.closed==0 && manager.open;
        manager.key(261);
        manager.key(257);
        assert two.closed==1 && shellTasks.tabs.selected==one && manager.percent(2)==37;
        shellTasks.dispose();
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
        var classic=pixelpc.PcSpecs.retro(null);
        assert classic.bootTicks()==124 && classic.ram()==4;
        assert pixelpc.PcSpecs.unpack(classic.pack()).equals(classic);
        assert !pixelpc.PcSpecs.LEGACY.retro();
        assert classic.installTicks()>pixelpc.PcSpecs.LEGACY.installTicks();
        assert classic.launch(true,2,6).ticks()>pixelpc.PcSpecs.LEGACY.launch(true,2,6).ticks();
        assert classic.launch(false,4,1).swap()>0;
        assert classic.copyTicks(1024)>pixelpc.PcSpecs.retro(pixelpc.Medium.ssd_1024).copyTicks(1024);
        for (var disk:pixelpc.Medium.values()) {
            var retro=pixelpc.PcSpecs.retro(disk);
            assert pixelpc.PcSpecs.unpack(retro.pack()).equals(retro);
            assert retro.bootTicks()>new pixelpc.PcSpecs(0,8,0,disk).bootTicks();
        }
        System.out.println("Retro performance, disk upgrades and profile separation passed");
        assert pixelpc.Edition.parse("garbage")==null;
        assert pixelpc.Edition.software("snake").supports(classic);
        assert !pixelpc.Edition.software("minetify").supports(classic);
        var lite=classic.withSystem(pixelpc.Edition.LITE);
        assert pixelpc.Edition.software("minetify").supports(lite);
        assert !pixelpc.Edition.software("mineium").supports(lite);
        assert lite.bootTicks()<classic.bootTicks();
        for (var os:pixelpc.Edition.values()) {
            for (int cpu=1;cpu<=3;cpu++) for (int ram:new int[]{8,16,64})
            for (int gpu:new int[]{4,8,16}) for (var disk:pixelpc.Medium.values()) {
                var pc=new pixelpc.PcSpecs(cpu,ram,gpu,disk,os);
                assert pixelpc.PcSpecs.unpack(pc.pack()).equals(pc);
                boolean pro=cpu>=2 && ram>=16 && gpu>=8 && disk.type.equals("SSD");
                assert pixelpc.Edition.PRO.needs.supports(pc)==pro;
                assert pc.system()==(os==pixelpc.Edition.PRO && !pro?pixelpc.Edition.STANDARD:os);
                assert pixelpc.Edition.software("blaster").supports(pc)==(os==pixelpc.Edition.STANDARD || os==pixelpc.Edition.PRO);
            }
        }
        System.out.println("PC-05: 432 hardware/OS combinations and software minimums passed");
        var fast=new pixelpc.PcSpecs(3,64,16,pixelpc.Medium.ssd_1024);
        var slow=new pixelpc.PcSpecs(1,8,4,pixelpc.Medium.hdd_128);
        assert pixelpc.PcSpecs.unpack(fast.pack()).equals(fast);
        assert slow.bootTicks()>fast.bootTicks() && slow.installTicks()>fast.installTicks();
        assert slow.launch(true,2,6).limit().equals("GPU");
        assert slow.launch(true,10,6).limit().equals("RAM");
        for (int cpu=1;cpu<=3;cpu++) for (var disk:pixelpc.Medium.values()) {
            var pc=new pixelpc.PcSpecs(cpu,8,4,disk);
            assert pc.equals(pixelpc.PcSpecs.unpack(pc.pack()));
            var gpu=new pixelpc.PcSpecs(cpu,8,16,disk);
            assert gpu.launch(true,2,6).ticks()<pc.launch(true,2,6).ticks();
            assert gpu.launch(false,2,1).equals(pc.launch(false,2,1));
            assert pc.launch(true,8,6).ticks()>pc.launch(true,2,6).ticks();
            if (cpu<3) assert pc.bootTicks()>new pixelpc.PcSpecs(cpu+1,8,4,disk).bootTicks();
        }
        var target=new Fake();
        var timed=new AppSession(java.util.List.of(target),v->{});
        assert AppSession.accelerate(20,25)==16 && AppSession.accelerate(0,30)==0;
        timed.hardware(slow);
        timed.open(target);
        timed.tick();
        assert timed.progress()>0 && timed.cancelLaunch() && target.opened==0;
        timed.cpuBoost=30;
        timed.open(target);
        int ticksBoosted=0;
        while (timed.loading()!=null && ++ticksBoosted<500) timed.tick();
        assert ticksBoosted<slow.launch(false,2,1).ticks() && target.opened==1;
        timed.close(target);
        target.opened=0;
        timed.cpuBoost=0;
        timed.hardware(fast);
        timed.open(target);
        for (int i=1;i<fast.launch(false,2,1).ticks();i++) timed.tick();
        assert target.opened==0;
        timed.tick();
        assert target.opened==1 && timed.memory()==3;
        timed.minimize();
        timed.open(target);
        assert timed.loading()==null && target.focused;
        timed.close(target);
        assert timed.memory()==2;
        System.out.println("PC-03: hardware profiles, memory pressure and cold vs warm launches passed");
        System.out.println("App lifecycle, 13 apps, overflow tabs and paging passed");
    }
}
