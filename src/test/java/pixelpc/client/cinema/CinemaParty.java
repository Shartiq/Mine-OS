package pixelpc.client.cinema;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.GameType;
import pixelpc.cinema.CinemaServer;
import pixelpc.cinema.CinemaState;
import pixelpc.cinema.ProjectorEntity;

// Three games on one computer: "server" owns the world and watches, "host" runs the browser and is
// connected over the network, "viewer" joins late, walks away and tries to take over the control.
// All three share the clock of the computer, so the time code in the picture gives the real delay.
final class CinemaParty {
    private static final int PORT=Integer.getInteger("pixelpc.cinemaPort",25799);
    private final CinemaWorldTest t;
    private final CinemaScripts room;
    private final CinemaClient client=CinemaClient.INSTANCE;
    private static final Minecraft mc=Minecraft.getInstance();
    private final List<Long> delays=Collections.synchronizedList(new ArrayList<>());
    private volatile long firstPicture;
    private long joined;

    CinemaParty(CinemaWorldTest t,CinemaScripts room) { this.t=t; this.room=room; }

    // ---------------------------------------------------------------- helpers

    private void watchPictures() {
        Viewer.watcher=(v,p)->{
            long now=System.currentTimeMillis();
            long code=CinemaWorldTest.timecode((x,y)->p.y.get(y*p.width+x)&255,p.width);
            // A picture left over from before does not count as the first one.
            if (firstPicture==0 && code>0 && now-code<2000) firstPicture=now;
            if (code>0 && now-code>=0 && now-code<20_000) delays.add(now-code);
        };
    }
    private Viewer show() { var s=room.screen(); return s==null?null:client.viewer(s.state().stream); }
    private boolean watching() { return show()!=null && room.screen().notice==Screening.Notice.NONE; }
    static String spread(List<Long> list) {
        if (list.isEmpty()) return "none";
        var s=new ArrayList<>(list);
        Collections.sort(s);
        return String.format(Locale.ROOT,"median %d ms, 5%%..95%% %d..%d ms, %d pictures",s.get(s.size()/2),s.get(s.size()/20),s.get(s.size()*19/20),s.size());
    }
    private void measure(String name,int ticks) {
        t.step(name+" start",1,()->{ delays.clear(); CinemaScripts.load(); CinemaWorldTest.measure(true); });
        t.step(name,ticks,()->{});
        t.step(name+" result",1,()->{
            CinemaWorldTest.measure(false);
            var v=show();
            if (v==null) { t.check(false,name+": no show"); return; }
            t.check(delays.size()>ticks/2,name+": page to screen "+spread(delays));
            t.log(name+": "+v.width+"x"+v.height+", "+v.fps+" fps, "+v.kbps+" kbit/s, reserve "+v.delay()+" ms, decoder "+v.decoder()+", pictures alive "+v.alive()
                +", sound gaps "+v.sound.underruns+", game "+CinemaWorldTest.speed()+", "+CinemaScripts.load());
        });
    }
    void join(String name) {
        t.step("offline connect "+name,()->{ firstPicture=0;
            ConnectScreen.startConnecting(new TitleScreen(),mc,ServerAddress.parseString("127.0.0.1:"+PORT),new ServerData("cinema","127.0.0.1:"+PORT,ServerData.Type.OTHER),true,null);
        },()->mc.player!=null && mc.level!=null && mc.screen==null,600);
        t.step("offline joined "+name,1,()->{ joined=System.currentTimeMillis(); t.log("in the world"); });
    }
    private void leave() {
        t.step("offline leave",()->mc.disconnectFromWorld(Component.literal("test")),()->mc.level==null,200);
    }
    void onServer(Runnable action) { mc.getSingleplayerServer().execute(action); }
    // Only for the thread of the server, others get null from the level.
    private ProjectorEntity projector() { return (ProjectorEntity)mc.getSingleplayerServer().overworld().getBlockEntity(CinemaWorldTest.PROJECTOR); }
    static void changed(ProjectorEntity p) {
        p.setChanged();
        p.getLevel().sendBlockUpdated(p.getBlockPos(),p.getBlockState(),p.getBlockState(),2);
    }
    String tick() { return String.format(Locale.ROOT,"server tick %.2f ms",mc.getSingleplayerServer().getAverageTickTimeNanos()/1e6); }
    void publish(String mark) {
        t.step("publish",20,()->onServer(()->{
            var server=mc.getSingleplayerServer();
            server.setUsesAuthentication(false);
            t.check(server.publishServer(GameType.CREATIVE,false,PORT),"world is open on port "+PORT);
        }));
        t.step("published",1,()->t.mark(mark));
    }

    // ---------------------------------------------------------------- world and first viewer

    void server() {
        watchPictures();
        room.build();
        publish("world");
        t.await("host-in",1200);
        t.step("seats",60,()->{
            t.command("gamemode creative @a","tp Host 10 -60 12 180 -8");
            // The person who set the room up owns the projector. It is given to the host here.
            onServer(()->{ var p=projector(); p.state().owner=mc.getSingleplayerServer().getPlayerList().getPlayerByName("Host").getUUID(); p.state().ownerName="Host"; changed(p); });
        });
        t.step("before",1,()->t.log("without a show: "+tick()));
        t.step("seated",1,()->t.mark("seated"));
        t.await("live",600);
        t.step("first picture",()->{},this::watching,300);
        t.step("settle",60,()->{});
        measure("server client",160);
        t.step("with show",1,()->t.log("with a show and "+mc.getSingleplayerServer().getPlayerCount()+" players: "+tick()));
        t.step("shot",5,()->t.shot("party-server"));
        t.step("call viewer",1,()->t.mark("second-viewer"));
        t.await("viewer-in",1200);
        t.step("seat viewer",1,()->t.command("gamemode creative Viewer","tp Viewer 14 -60 12 180 -8"));
        t.await("viewer-measured",900);
        t.step("two viewers",1,()->t.log("with a show and two viewers: "+tick()));
        t.step("viewer far",1,()->{ t.command("tp Viewer 12 -60 160 180 0"); t.mark("far"); });
        t.await("viewer-gone",300);
        t.step("viewer near",1,()->{ t.command("tp Viewer 14 -60 12 180 -8"); t.mark("near"); });
        t.await("viewer-back",400);
        // Rights: the projector belongs to the host, then everyone may use it.
        t.step("owner",10,()->onServer(()->{ var p=projector(); p.state().access=CinemaState.Access.OWNER; changed(p); }));
        t.step("owner mark",1,()->t.mark("owner-only"));
        t.await("tried",300);
        t.step("refused",1,()->t.check(room.screen().state().volume!=11,"a player without rights changes nothing, volume "+room.screen().state().volume));
        t.step("everyone",10,()->onServer(()->{ projector().state().access=CinemaState.Access.EVERYONE; changed(projector()); }));
        t.step("everyone mark",1,()->t.mark("everyone"));
        t.await("shared",400);
        t.step("volume",1,()->t.check(room.screen().state().volume==11,"a player with rights changes the volume, now "+room.screen().state().volume));
        // The host leaves, the audience is told, the host returns.
        t.step("leave now",1,()->t.mark("host-leave"));
        t.await("host-left",300);
        t.step("told",()->{},()->show()==null && room.screen().state().stream==0,100);
        t.step("told notice",5,()->{ t.check(room.screen().ended.equals("hostLeft"),"the audience knows why it stopped: "+room.screen().ended); t.shot("party-left"); });
        t.step("come back",1,()->t.mark("host-return"));
        t.step("resumed",()->{},this::watching,900);
        t.step("resumed check",1,()->t.check(watching(),"the show goes on after the host reconnects"));
        // Death and other worlds replace the player on the server. The show does not notice.
        t.step("kill",60,()->t.command("gamerule minecraft:immediate_respawn true","kill Host"));
        t.step("after death",1,()->{ delays.clear(); });
        t.step("after death wait",60,()->{});
        t.step("after death check",1,()->t.check(watching() && delays.size()>25,"the show goes on after the host died and came back, "+delays.size()+" pictures in 3 s"));
        t.step("nether",60,()->t.command("execute in minecraft:the_nether run tp Host 0.5 200 0.5"));
        t.step("nether mark",1,()->t.mark("in-nether"));
        t.step("stopped from afar",()->{},()->show()==null && room.screen().state().stream==0,200);
        t.step("stopped check",1,()->t.check(room.screen().state().stream==0,"the host stops the show from another world"));
        t.step("home",20,()->t.command("execute in minecraft:overworld run tp Host 10 -60 12 180 -8"));
        t.step("home mark",1,()->t.mark("home"));
        t.await("private-back",900);
        t.step("private check",40,()->{});
        t.step("private check 2",1,()->{ t.check(room.screen().state().stream==0 && show()==null,"a private page stays private after a reconnect"); t.mark("private-checked"); });
        t.step("live again",()->{},this::watching,400);
        // Chunks of the projector are unloaded while everybody is away.
        t.step("all far",100,()->t.command("tp @a 600 -60 600"));
        t.step("unloaded",()->{},()->room.screen()==null,200);
        t.step("all back",1,()->t.command("tp @a 12 -60 15 180 -8"));
        t.step("picture again",()->{},this::watching,300);
        t.step("chunk check",1,()->t.check(watching() && room.screen().state().hostName.equals("Host"),"the show survives unloaded chunks, host "+room.screen().state().hostName));
        // Restart of the world.
        t.step("restart mark",20,()->t.mark("restart"));
        t.step("offline stop",()->mc.disconnectFromWorld(Component.literal("restart")),()->mc.level==null && mc.getSingleplayerServer()==null,400);
        t.step("offline start",()->mc.createWorldOpenFlows().openWorld(t.world,()->{}),()->mc.level!=null && mc.player!=null && mc.screen==null,600);
        t.step("loaded",()->{},()->room.screen()!=null && room.screen().area()!=null,200);
        t.step("kept",1,()->{
            var s=room.screen().state();
            t.check(s.screen!=null && s.speakers.size()==8 && s.volume==11 && room.screen().projector.on(),"after a restart the screen, "+s.speakers.size()+" speakers and the settings are still there");
            t.check(s.stream==0,"the old show is over after a restart");
        });
        publish("again");
        t.step("host again",()->{},this::watching,900);
        t.step("host again check",20,()->t.check(watching(),"the show goes on after a restart of the server"));
        t.step("end",20,()->t.mark("end"));
        t.step("wait others",100,()->{});
    }

    // ---------------------------------------------------------------- the player with the browser

    void host() {
        t.await("world",2400);
        t.step("offline chromium",()->{},()->de.keksuccino.rinku.Rinku.isInitialized(),1200);
        join("host");
        t.step("in",1,()->t.mark("host-in"));
        t.await("seated",600);
        t.step("projector",()->{},()->room.screen()!=null && room.screen().area()!=null,200);
        t.step("module",CinemaClient::prepare,MediaRuntime::ready,1200);
        t.step("power",70,()->CinemaClient.set(CinemaWorldTest.PROJECTOR,CinemaServer.POWER,b->b.writeBoolean(true)));
        room.open("clock");
        t.step("is live",1,()->t.mark("live"));
        t.step("host stats",200,()->{});
        t.step("host log",1,this::stats);
        t.await("viewer-measured",3000);
        t.step("host log 2",1,this::stats);
        t.await("tried",3000);
        t.step("no click",10,()->t.check(!room.host().title.equals("Clicked"),"a click without rights does not reach the browser: "+room.host().title));
        t.await("used",3000);
        t.step("not shared",20,()->{});
        t.step("not shared check",1,()->{
            t.check(!room.host().title.equals("Clicked"),"without an invitation nobody clicks in the page of the host");
            client.share(CinemaWorldTest.PROJECTOR,true);
        });
        t.step("sharing",20,()->{});
        t.step("sharing mark",1,()->t.mark("sharing"));
        t.await("shared",3000);
        t.step("title",()->{},()->room.host().title.equals("Clicked"),100);
        t.step("shared click",1,()->{
            t.check(room.host().title.equals("Clicked"),"a guest with rights clicks in the browser of the host: "+room.host().title);
            t.check(room.host().url.equals(t.page("clock")),"the guest cannot open addresses of this computer: "+room.host().url);
        });
        t.await("host-leave",1200);
        leave();
        t.step("offline left",1,()->{ t.check(client.host()!=null && client.host().phase()==HostShow.Phase.SUSPENDED,"the page waits for the way back"); t.mark("host-left"); });
        t.await("host-return",400);
        join("again");
        t.step("resumed",()->{},()->room.host()!=null && room.host().live(),400);
        t.step("resumed check",1,()->t.check(room.host()!=null && room.host().live(),"the show resumed without a click"));
        t.await("in-nether",1200);
        t.step("far stop",1,()->{
            client.stopLive(CinemaWorldTest.PROJECTOR);
            t.check(room.host()!=null && !room.host().live() && room.host().stream()==0,"nothing leaves this computer right after Stop");
        });
        t.await("home",400);
        t.step("back home",()->{},()->room.screen()!=null,200);
        leave();
        join("private");
        t.step("private back",40,()->{});
        t.step("private back mark",1,()->{
            t.check(room.host()!=null && room.host().phase()==HostShow.Phase.PRIVATE,"the page is still open and private: "+(room.host()==null?"gone":room.host().phase()));
            t.mark("private-back");
        });
        t.await("private-checked",300);
        t.step("on air",1,()->client.goLive(CinemaWorldTest.PROJECTOR,0));
        t.await("restart",2400);
        t.step("offline kicked",()->{},()->mc.level==null,600);
        t.await("again",2400);
        join("after restart");
        t.step("resumed 2",()->{},()->room.host()!=null && room.host().live(),600);
        t.step("resumed 2 check",1,()->t.check(room.host()!=null && room.host().live(),"the show resumed after the restart"));
        t.await("end",1200);
    }
    private void stats() {
        var h=room.host();
        t.log("sends "+h.surface.width()+"x"+h.surface.height()+", "+h.sentFps+" fps, "+h.sentKbps+" kbit/s with "+h.encoder+", "
            +String.format(Locale.ROOT,"%.1f ms per picture",h.frameMillis)+", viewers "+h.viewers+", watching "+h.watching+", congested "+h.congested+", "+CinemaScripts.load());
        t.check(h.sentFps>=20,"the host sends at least 20 pictures a second: "+h.sentFps);
    }

    // ---------------------------------------------------------------- the late guest

    private void click() {
        client.input(CinemaWorldTest.PROJECTOR,Input.button(true,0,.5,.9));
        client.input(CinemaWorldTest.PROJECTOR,Input.button(false,0,.5,.9));
    }
    void viewer() {
        watchPictures();
        t.await("second-viewer",3600);
        join("viewer");
        t.step("in",1,()->t.mark("viewer-in"));
        t.step("first picture",()->{},this::watching,1200);
        t.step("late",1,()->t.check(firstPicture>0,"a late guest sees the picture "+(firstPicture-joined)+" ms after joining"));
        t.step("settle",60,()->{});
        measure("late viewer",160);
        t.step("viewer shot",5,()->t.shot("party-viewer"));
        // The picture stops after four seconds. The rate is known a second later, plus what was on its way.
        t.step("turn",160,()->mc.player.setYRot(0));
        t.step("turned",20,()->{ var v=show(); t.check(v!=null && v.kbps<400,"looking away stops the picture but not the sound: "+(v==null?-1:v.kbps)+" kbit/s"); firstPicture=0; joined=System.currentTimeMillis(); mc.player.setYRot(180); });
        t.step("turn back",()->{},()->firstPicture>0,100);
        t.step("turned back",1,()->{ t.log("picture is back after "+(firstPicture-joined)+" ms"); t.mark("viewer-measured"); });
        t.await("far",300);
        t.step("gone",()->{},()->client.viewers().isEmpty(),200);
        t.step("gone check",1,()->{ t.check(client.viewers().isEmpty(),"far away nothing is received"); t.mark("viewer-gone"); });
        t.await("near",300);
        t.step("back",()->{},this::watching,300);
        t.step("back check",1,()->{ t.check(watching(),"the picture returns near the screen"); t.mark("viewer-back"); });
        t.await("owner-only",400);
        t.step("try",40,()->{
            CinemaClient.set(CinemaWorldTest.PROJECTOR,CinemaServer.VOLUME,b->b.writeByte(11));
            click();
        });
        t.step("tried",1,()->t.mark("tried"));
        t.await("everyone",300);
        t.step("use",20,()->{
            CinemaClient.set(CinemaWorldTest.PROJECTOR,CinemaServer.VOLUME,b->b.writeByte(11));
            // Addresses on the computer of the host may only be opened by the host.
            client.input(CinemaWorldTest.PROJECTOR,Input.open("http://127.0.0.1:1/guest"));
            click();
        });
        t.step("used",1,()->t.mark("used"));
        t.await("sharing",300);
        t.step("shared click",20,()->{
            client.input(CinemaWorldTest.PROJECTOR,Input.open("http://127.0.0.1:1/guest"));
            click();
        });
        t.step("shared",1,()->t.mark("shared"));
        // A dedicated server has no player of its own, so this guest looks at the screen after its restart.
        if (Boolean.getBoolean("pixelpc.cinemaDedicated")) {
            t.await("restart",3600);
            t.step("offline kicked",()->{},()->mc.level==null,600);
            t.await("again",2400);
            join("after restart");
            t.step("again",()->{},this::watching,900);
            t.step("again check",1,()->t.check(watching() && firstPicture>0,"the guest sees the show again after the restart"));
            measure("after restart",100);
            t.step("again mark",1,()->t.mark("viewer-again"));
        }
        t.await("end",3600);
    }
}
