package pixelpc.cinema;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;

// The script of a dedicated server without a screen. It builds the cinema, and two games act as the
// host with the browser and as the guest ("host" and "viewer" of CinemaParty). Files called mark-...
// keep the three programs in step. The server process ends in the middle and cinema.ps1 starts it again.
public final class CinemaDedicated implements DedicatedServerModInitializer {
    private record Step(String name,Runnable action,BooleanSupplier done,int limit) {}
    private final List<Step> steps=new ArrayList<>();
    private Path out;
    private MinecraftServer server;
    private int index=-1,ticks,failures;
    private long cpu,since;

    @Override public void onInitializeServer() {
        String folder=System.getProperty("pixelpc.cinemaOut");
        if (folder==null) return;
        out=Path.of(folder);
        if (Boolean.getBoolean("pixelpc.cinemaAgain")) again(); else first();
        ServerTickEvents.END_SERVER_TICK.register(this::tick);
    }

    // ---------------------------------------------------------------- helpers

    private void step(String name,Runnable action,BooleanSupplier done,int limit) { steps.add(new Step(name,action,done,limit)); }
    private void step(String name,int wait,Runnable action) { step(name,action,()->ticks>=wait,wait+20); }
    private void await(String mark,int limit) { step("wait for "+mark,()->{},()->Files.exists(out.resolve("mark-"+mark)),limit); }
    private void log(String text) {
        System.out.println("[cinema dedicated] "+text);
        try { Files.writeString(out.resolve("dedicated.txt"),text+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND); }
        catch (IOException e) { throw new IllegalStateException(e); }
    }
    private void check(boolean ok,String what) { log((ok?"PASS ":"FAIL ")+what); if (!ok) failures++; }
    private void mark(String name) {
        log("mark "+name);
        try { Files.createFile(out.resolve("mark-"+name)); } catch (IOException e) { throw new IllegalStateException(e); }
    }
    private void command(String... lines) {
        for (var line:lines) server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(),line);
    }
    private boolean loaded() { return server.overworld().hasChunkAt(CinemaRoom.PROJECTOR); }
    // Asking an unloaded chunk for a block would load it.
    private ProjectorEntity projector() { return loaded() && server.overworld().getBlockEntity(CinemaRoom.PROJECTOR) instanceof ProjectorEntity p?p:null; }
    private CinemaServer.Show show() { var p=projector(); return p==null?null:CinemaServer.show(p); }
    // The picture really passes through the server to somebody.
    private boolean flows() { var s=show(); return s!=null && s.kbps>300 && s.viewers.values().stream().anyMatch(CinemaServer.Viewer::watching); }
    private String rate() { var s=show(); return s==null?"no show":s.kbps+" kbit/s from the host, "+s.viewers.size()+" viewers"; }
    private static long used() { return ProcessHandle.current().info().totalCpuDuration().map(java.time.Duration::toNanos).orElse(0L); }
    private void load(boolean begin,String what) {
        long now=System.nanoTime(),c=used();
        if (!begin) log(String.format(Locale.ROOT,"%s: server tick %.2f ms, %.2f processor cores, heap %d MB, %s",what,server.getAverageTickTimeNanos()/1e6,(c-cpu)/(double)(now-since),
            (Runtime.getRuntime().totalMemory()-Runtime.getRuntime().freeMemory())>>20,rate()));
        cpu=c; since=now;
    }
    private void access(CinemaState.Access access) {
        var p=projector();
        p.state().access=access;
        p.setChanged();
        p.getLevel().sendBlockUpdated(p.getBlockPos(),p.getBlockState(),p.getBlockState(),2);
    }
    private void tick(MinecraftServer server) {
        this.server=server;
        if (index>=steps.size()) return;
        if (index>=0) {
            var s=steps.get(index);
            boolean done;
            ticks++;
            try { done=s.done.getAsBoolean(); }
            catch (RuntimeException e) { log("FAIL "+s.name+": "+e); failures++; done=true; }
            if (!done && ticks<s.limit) return;
            if (!done) { log("FAIL "+s.name+" took too long"); failures++; }
        }
        ticks=0;
        if (++index>=steps.size()) return;
        try { steps.get(index).action.run(); }
        catch (RuntimeException e) { log("FAIL "+steps.get(index).name+": "+e); e.printStackTrace(); failures++; }
    }
    private void close() { log(failures==0?"DONE":"DONE with "+failures+" failures"); server.halt(false); }

    // ---------------------------------------------------------------- before the restart

    private void first() {
        step("chunks",60,()->command("forceload add -16 -16 47 47"));
        step("build",40,()->command(CinemaRoom.LINES));
        step("setup",5,()->{ CinemaServer.autoSetup(projector(),server.overworld()); });
        step("ready",1,()->{
            var s=projector().state();
            check(server.isDedicatedServer(),"this is a dedicated server");
            check(s.screen!=null && s.screen.width()==16 && s.screen.height()==9,"the server finds one screen "+(s.screen==null?"none":s.screen.width()+"x"+s.screen.height()));
            check(s.speakers.size()==8,"the server finds the speakers: "+s.speakers.size());
            check(Files.exists(FabricLoader.getInstance().getConfigDir().resolve("mine-os-cinema-server.properties")),"the server writes its file of limits");
            mark("world");
        });
        await("host-in",3600);
        step("seats",60,()->{
            command("forceload remove all","gamemode creative @a","tp Host 10 -60 12 180 -8");
            // The person who set the room up owns the projector.
            var s=projector().state();
            s.owner=server.getPlayerList().getPlayerByName("Host").getUUID();
            s.ownerName="Host";
            access(CinemaState.Access.OWNER);
            load(true,"");
        });
        step("before",60,()->{});
        step("seated",1,()->{ load(false,"without a show"); mark("seated"); });
        await("live",1600);
        step("call viewer",1,()->mark("second-viewer"));
        await("viewer-in",1200);
        step("seat viewer",60,()->command("gamemode creative Viewer","tp Viewer 14 -60 12 180 -8"));
        step("flow",()->{},this::flows,400);
        step("flow check",100,()->{ check(flows(),"picture and sound pass through the server: "+rate()); load(true,""); });
        step("load",1,()->load(false,"with a show and one guest"));
        await("viewer-measured",900);
        step("viewer far",1,()->{ command("tp Viewer 12 -60 160 180 0"); mark("far"); });
        await("viewer-gone",300);
        step("viewer near",1,()->{ command("tp Viewer 14 -60 12 180 -8"); mark("near"); });
        await("viewer-back",400);
        step("owner mark",1,()->mark("owner-only"));
        await("tried",300);
        step("refused",1,()->check(projector().state().volume!=11,"a player without rights changes nothing, volume "+projector().state().volume));
        step("everyone",10,()->access(CinemaState.Access.EVERYONE));
        step("everyone mark",1,()->mark("everyone"));
        await("shared",400);
        step("volume",1,()->check(projector().state().volume==11,"a player with rights changes the volume, now "+projector().state().volume));
        step("leave now",1,()->mark("host-leave"));
        await("host-left",300);
        step("over",()->{},()->projector().state().stream==0,100);
        step("over check",1,()->{ check(projector().state().stream==0 && CinemaServer.showCount()==0,"the show ends when the host leaves"); mark("host-return"); });
        step("resumed",()->{},this::flows,900);
        step("resumed check",1,()->check(flows(),"the show goes on after the host reconnects: "+rate()));
        step("kill",120,()->command("gamerule minecraft:immediate_respawn true","kill Host"));
        step("after death",1,()->check(flows(),"the show goes on after the host died and came back: "+rate()));
        step("nether",60,()->command("execute in minecraft:the_nether run tp Host 0.5 200 0.5"));
        step("nether mark",1,()->mark("in-nether"));
        step("stopped from afar",()->{},()->projector().state().stream==0,200);
        step("stopped check",1,()->check(projector().state().stream==0,"the host stops the show from another world"));
        step("home",20,()->command("execute in minecraft:overworld run tp Host 10 -60 12 180 -8"));
        step("home mark",1,()->mark("home"));
        await("private-back",900);
        step("private",40,()->{});
        step("private check",1,()->{ check(projector().state().stream==0,"a private page stays private after a reconnect"); mark("private-checked"); });
        step("live again",()->{},this::flows,400);
        step("all far",()->command("tp @a 600 -60 600"),()->!loaded(),600);
        step("unloaded",20,()->check(!loaded(),"the chunks of the cinema are unloaded while nobody is near"));
        step("all back",20,()->command("tp @a 12 -60 15 180 -8"));
        step("picture again",()->{},this::flows,400);
        step("chunk check",1,()->check(flows() && show().hostName.equals("Host"),"the show survives unloaded chunks: "+rate()));
        step("codecs",1,()->check(Files.notExists(FabricLoader.getInstance().getGameDir().resolve("mine-os-media")),"the server never loads a video module"));
        step("restart",20,()->mark("restart"));
        step("stop",1,()->{ if (failures>0) log(failures+" failures before the restart"); server.halt(false); });
    }

    // ---------------------------------------------------------------- after the restart

    private void again() {
        step("chunks",60,()->command("forceload add 0 0 31 31"));
        step("kept",1,()->{
            var p=projector();
            var s=p.state();
            check(s.screen!=null && s.speakers.size()==8 && s.volume==11 && p.on() && "Host".equals(s.ownerName),
                "after a restart the screen, "+s.speakers.size()+" speakers, the owner and the settings are still there");
            check(s.stream==0 && CinemaServer.showCount()==0,"the old show is over after a restart");
            command("forceload remove all");
            mark("again");
        });
        step("host again",()->{},this::flows,1800);
        step("host again check",1,()->check(flows(),"the show goes on after a restart of the server: "+rate()));
        await("viewer-again",1200);
        step("end",60,()->mark("end"));
        step("others",()->{},()->server.getPlayerCount()==0,300);
        step("close",1,this::close);
    }
}
