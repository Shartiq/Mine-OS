package pixelpc.client.cinema;

import io.netty.buffer.ByteBuf;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientBlockEntityEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import pixelpc.cinema.Channel;
import pixelpc.cinema.CinemaMedia;
import pixelpc.cinema.CinemaMessage;
import pixelpc.cinema.CinemaServer;
import pixelpc.cinema.CinemaState;
import pixelpc.cinema.ProjectorEntity;
import pixelpc.cinema.ScreenArea;
import pixelpc.cinema.SpeakerBlock;

// Everything about cinemas on this computer: known projectors, the shows of others, the own show,
// the sound of the speakers and the messages of the server.
public final class CinemaClient {
    static final CinemaClient INSTANCE=new CinemaClient();
    // Last answers of the server for an open control panel.
    record Guest(UUID id,String name,boolean picture,int delay,boolean mayRun) {}
    record Status(boolean live,boolean mayRun,boolean mayManage,int kbps,int seconds,int count,List<Guest> viewers) {}
    record Found(List<ScreenArea> screens,List<BlockPos> speakers) {}
    record Offer(BlockPos pos,int show,String from,String url,int second,long until) {}

    private final CinemaPrefs prefs=CinemaPrefs.INSTANCE;
    final SpeakerSystem speakers=new SpeakerSystem();
    private final Acoustics acoustics=new Acoustics();
    private final Map<BlockPos,Screening> screens=new LinkedHashMap<>();
    private final Map<Integer,Viewer> viewers=new HashMap<>();
    private HostShow host;
    private CinemaState hostSettings=new CinemaState();
    private String hostServer="";
    private int hostRange=48;
    private long hostIdle;
    private ClientLevel world;
    private int ticks;
    private final CinemaSounds effects=new CinemaSounds();

    Status status;
    Found found;
    Offer offer;
    BlockPos panel;

    private CinemaClient() {}
    CinemaPrefs prefs() { return prefs; }
    Collection<Screening> screens() { return screens.values(); }
    Screening screen(BlockPos pos) { return screens.get(pos); }
    Viewer viewer(int stream) { return viewers.get(stream); }
    Collection<Viewer> viewers() { return viewers.values(); }
    HostShow host() { return host; }
    HostShow hostAt(BlockPos pos) { return host!=null && host.pos.equals(pos)?host:null; }

    public static void register() { INSTANCE.start(); }
    private void start() {
        ClientBlockEntityEvents.BLOCK_ENTITY_LOAD.register((entity,level)->{
            if (!(entity instanceof ProjectorEntity p)) return;
            enter(level);
            var old=screens.get(p.getBlockPos());
            if (old!=null) old.projector=p; else screens.put(p.getBlockPos().immutable(),new Screening(p));
        });
        ClientBlockEntityEvents.BLOCK_ENTITY_UNLOAD.register((entity,level)->{
            if (!(entity instanceof ProjectorEntity p) || level!=world) return;
            var old=screens.get(p.getBlockPos());
            if (old!=null && old.projector==p) { screens.remove(p.getBlockPos()); old.close(); effects.forget(p.getBlockPos()); }
        });
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler,mc)->mc.execute(()->{ if (world!=null) disconnected(); }));
        ClientLifecycleEvents.CLIENT_STOPPING.register(mc->{ closeHost(); disconnected(); });
        ClientPlayNetworking.registerGlobalReceiver(CinemaMedia.TYPE,(m,ctx)->{
            var v=viewers.get(m.stream());
            if (v!=null) v.receive(m);
        });
        ClientPlayNetworking.registerGlobalReceiver(CinemaMessage.TYPE,(m,ctx)->{
            try { message(ctx.client(),m); }
            catch (IndexOutOfBoundsException | IllegalArgumentException damaged) { /* Different version of the mod. */ }
        });
        CinemaRenderer.register(this);
    }

    private void enter(ClientLevel level) {
        if (world==level) return;
        clearWorld();
        world=level;
    }
    private void clearWorld() {
        for (var s:screens.values()) s.close();
        screens.clear();
        for (var v:viewers.values()) v.close();
        viewers.clear();
        acoustics.clear();
        effects.clear();
        status=null;
        found=null;
        offer=null;
        panel=null;
    }
    private void disconnected() {
        clearWorld();
        world=null;
        if (host!=null && host.opened()) host.suspend(); else closeHost();
    }
    void closeHost() {
        if (host==null) return;
        if (host.stream()!=0 && ClientPlayNetworking.canSend(CinemaMessage.TYPE)) send(CinemaMessage.STOP,host.pos,b->{});
        host.close();
        host=null;
    }

    static void send(byte op,BlockPos pos,Consumer<ByteBuf> body) {
        if (ClientPlayNetworking.canSend(CinemaMessage.TYPE)) ClientPlayNetworking.send(CinemaMessage.of(op,pos,body));
    }
    static void set(BlockPos pos,byte key,Consumer<ByteBuf> value) { send(CinemaMessage.SET,pos,b->{ b.writeByte(key); value.accept(b); }); }

    private static String server(Minecraft mc) {
        var data=mc.getCurrentServer();
        if (data!=null) return data.ip;
        return mc.getSingleplayerServer()!=null?"local/"+mc.getSingleplayerServer().getWorldData().getLevelName():"";
    }

    // ---------------------------------------------------------------- own show

    static boolean browserInstalled() { return FabricLoader.getInstance().isModLoaded("rinku"); }

    // Opens the page of this player for a projector. Returns an error key, or null.
    String openPage(BlockPos pos,String url,int second) {
        if (!browserInstalled() && !HostShow.bare) return "noRinku";
        if (host!=null && !host.pos.equals(pos)) {
            if (host.stream()!=0) return "hosting";
            closeHost();
        }
        if (host==null) host=new HostShow(pos.immutable(),speakers);
        hostServer=server(Minecraft.getInstance());
        var screen=screens.get(pos);
        if (screen!=null) hostSettings=screen.state();
        hostIdle=Clock.now();
        // The address of a handover comes from another player and gets no access to the home network.
        boolean own=offer==null || !offer.url.equals(url);
        String error=host.open(url,own,hostSettings,second);
        if (error!=null && !host.opened()) { host.close(); host=null; }
        return error;
    }
    void goLive(BlockPos pos,int takeover) {
        var h=hostAt(pos);
        if (h==null || !h.opened()) return;
        // Nobody goes on the air without having read what others will see.
        if (!prefs.consent) {
            h.refused();
            notice("consent");
            return;
        }
        prepare();
        h.starting();
        send(CinemaMessage.START,pos,b->b.writeInt(takeover));
    }
    // The capture ends on this computer first and does not wait for the server.
    void stopLive(BlockPos pos) {
        var h=hostAt(pos);
        if (h!=null) h.ended();
        send(CinemaMessage.STOP,pos,b->{});
    }
    // Lets players with rights click and type in the page of this player.
    void share(BlockPos pos,boolean on) { var h=hostAt(pos); if (h!=null) h.share(on); }
    private static void notice(String key) {
        var mc=Minecraft.getInstance();
        if (mc.screen instanceof ProjectorScreen s) s.notice(key);
        else if (mc.player!=null) mc.player.sendSystemMessage(ProjectorScreen.tr(key));
    }

    // An action on the page: directly for the own page, over the server when the control is shared.
    void input(BlockPos pos,Consumer<ByteBuf> action) {
        var h=hostAt(pos);
        if (h!=null && h.opened()) {
            var m=CinemaMessage.of(CinemaMessage.INPUT,pos,action);
            h.apply(m.body(),true);
        } else send(CinemaMessage.INPUT,pos,action);
    }

    static Path folder() { return FabricLoader.getInstance().getGameDir().resolve("mine-os-media"); }
    static void prepare() { MediaRuntime.prepare(folder()); }

    // ---------------------------------------------------------------- messages

    private void message(Minecraft mc,CinemaMessage m) {
        var b=m.body();
        switch (m.op()) {
            case CinemaMessage.OPEN -> { if (screens.containsKey(m.pos())) mc.setScreen(new ProjectorScreen(m.pos())); }
            case CinemaMessage.STARTED -> {
                int id=b.readInt(),height=b.readUnsignedShort(),fps=b.readUnsignedByte(),kbps=b.readInt();
                hostRange=b.readUnsignedByte();
                var h=hostAt(m.pos());
                if (h!=null && h.phase()==HostShow.Phase.STARTING) h.started(id,height,fps,kbps); else send(CinemaMessage.STOP,m.pos(),x->{});
            }
            case CinemaMessage.ENDED -> {
                int id=b.readInt();
                String reason=CinemaMessage.text(b);
                var v=viewers.remove(id);
                if (v!=null) v.close();
                var s=screens.get(m.pos());
                if (s!=null) { s.ended=reason; s.endedAt=Clock.now(); }
                if (host!=null && host.stream()==id) {
                    host.ended();
                    // The next person continues, so this page is not needed any more.
                    if (reason.equals("handover") || reason.equals("removed")) closeHost();
                }
            }
            case CinemaMessage.JOIN -> {
                int id=b.readInt(),range=b.readUnsignedByte();
                // The message may arrive before the first tick in a new world.
                if (mc.level!=null) enter(mc.level);
                if (viewers.size()>=16 && !viewers.containsKey(id)) return;
                prepare();
                var old=viewers.put(id,new Viewer(id,m.pos(),range,speakers));
                if (old!=null) old.close();
            }
            case CinemaMessage.LEAVE -> { var v=viewers.remove(b.readInt()); if (v!=null) v.close(); }
            case CinemaMessage.KEY -> { if (host!=null && host.stream()==b.readInt()) host.askKey(); }
            case CinemaMessage.REMOTE -> {
                b.readLong();
                b.readLong();
                var h=hostAt(m.pos());
                if (h!=null && h.live()) h.apply(b,false);
            }
            case CinemaMessage.FEEDBACK -> {
                int id=b.readInt();
                int all=b.readUnsignedByte(),watching=b.readUnsignedByte(),congested=b.readUnsignedByte(),skips=b.readUnsignedByte();
                if (host!=null && host.stream()==id) host.feedback(all,watching,congested,skips);
            }
            case CinemaMessage.STATUS -> {
                boolean live=b.readBoolean(),run=b.readBoolean(),manage=b.readBoolean();
                int kbps=b.readInt(),seconds=b.readInt(),count=b.readUnsignedByte();
                var list=new ArrayList<Guest>();
                for (int i=b.readUnsignedByte();i>0;i--)
                    list.add(new Guest(new UUID(b.readLong(),b.readLong()),CinemaMessage.text(b),b.readBoolean(),b.readUnsignedShort(),b.readBoolean()));
                if (m.pos().equals(panel)) status=new Status(live,run,manage,kbps,seconds,count,list);
            }
            case CinemaMessage.FOUND -> {
                var areas=new ArrayList<ScreenArea>();
                for (int i=b.readUnsignedByte();i>0;i--) areas.add(new ScreenArea(BlockPos.of(b.readLong()),net.minecraft.core.Direction.from2DDataValue(b.readByte()),b.readUnsignedByte(),b.readUnsignedByte()));
                var list=new ArrayList<BlockPos>();
                for (int i=b.readUnsignedByte();i>0;i--) { list.add(BlockPos.of(b.readLong())); b.readByte(); }
                if (m.pos().equals(panel)) found=new Found(areas,list);
            }
            case CinemaMessage.DENIED -> {
                String key=CinemaMessage.text(b);
                var h=hostAt(m.pos());
                if (h!=null) h.refused();
                notice(key);
            }
            case CinemaMessage.TAKE -> {
                offer=new Offer(m.pos(),b.readInt(),CinemaMessage.text(b),CinemaMessage.text(b),b.readInt(),Clock.now()+30_000);
                if (!Address.web(offer.url) || Address.home(offer.url)) { offer=null; return; }
                if (!(mc.screen instanceof ProjectorScreen)) mc.setScreen(new ProjectorScreen(m.pos()));
            }
            default -> {}
        }
    }

    // ---------------------------------------------------------------- tick

    private void tick(Minecraft mc) {
        ticks++;
        if (host!=null && host.phase()==HostShow.Phase.SUSPENDED) {
            if (host.expired()) closeHost();
            else if (mc.level!=null && mc.player!=null && screens.containsKey(host.pos) && server(mc).equals(hostServer) && ticks%20==0) {
                // Back on the same server: a show that was on the air goes on by itself.
                if (host.awake()) goLive(host.pos,0);
            }
        }
        if (mc.level==null || mc.player==null) {
            // Leaving a world clears the waiting tasks of the game, the one from DISCONNECT too.
            if (mc.level==null && world!=null) disconnected();
            listen(mc,null);
            return;
        }
        if (mc.level!=world) enter(mc.level);
        var eye=mc.gameRenderer.getMainCamera().position();
        if (offer!=null && Clock.now()>offer.until) offer=null;
        boolean window=mc.screen instanceof ProjectorScreen;
        if (host!=null) {
            var s=screens.get(host.pos);
            if (s!=null) hostSettings=s.state();
            if (host.unanswered()) { host.refused(); notice("noAnswer"); }
            boolean open=window && host.pos.equals(((ProjectorScreen)mc.screen).pos);
            host.tick(hostSettings,open || s!=null && s.seen(),prefs);
            // A forgotten private page is closed after a while.
            if (host.live() || open || host.playing || host.phase()!=HostShow.Phase.PRIVATE) hostIdle=Clock.now();
            else if (Clock.now()-hostIdle>300_000) closeHost();
        }
        // Pictures cost most, so only the nearest shows get them. All of them can be heard.
        var near=viewers.values().stream().sorted(Comparator.comparingDouble(v->v.pos.distToCenterSqr(eye))).toList();
        int shown=0;
        for (var v:near) {
            var s=screens.get(v.pos);
            boolean wanted=s!=null && s.seen() && shown<prefs.maxShows;
            if (wanted) shown++;
            v.crowded=s!=null && s.seen() && !wanted;
            v.tick(prefs,wanted);
        }
        for (var s:screens.values()) {
            // Walls hide a screen even when it lies in the direction of view.
            if (ticks%8==0 && s.area()!=null) {
                var a=s.area();
                s.visible=a.center().closerThan(eye,prefs.distance+a.width()) && a.inFront(eye)
                    && Acoustics.visible(mc.level,eye,a.center(),a.point(.5,.5),a.point(a.width()-.5,.5),a.point(.5,a.height()-.5),a.point(a.width()-.5,a.height()-.5));
            }
            effects.tick(mc,s);
            if (window && s.pos.equals(((ProjectorScreen)mc.screen).pos)) s.see();
        }
        if (MediaRuntime.state()==MediaRuntime.State.FAILED && !viewers.isEmpty() && ticks%100==0) prepare();
        listen(mc,eye);
    }

    // Moves the ear, the speakers and their volume. The audio thread smooths the values.
    private void listen(Minecraft mc,Vec3 eye) {
        speakers.output(mc.options.soundDevice().get(),prefs.hrtf==0?mc.options.directionalAudio().get()?1:0:prefs.hrtf);
        if (eye==null) return;
        var camera=mc.gameRenderer.getMainCamera();
        var f=camera.forwardVector();
        var u=camera.upVector();
        speakers.listener(new SpeakerSystem.Listener(eye.x,eye.y,eye.z,f.x(),f.y(),f.z(),u.x(),u.y(),u.z(),acoustics.reverb(),acoustics.decay()));
        float own=prefs.muted?0:prefs.volume/100f*mc.options.getFinalSoundSourceVolume(SoundSource.RECORDS);
        var all=new ArrayList<SpeakerSystem.Speaker>();
        for (var v:viewers.values()) {
            var s=screens.get(v.pos);
            if (s!=null) v.sound.scene=scene(mc.level,s.state(),own,v.soundRange,all);
        }
        if (host!=null && host.local!=null) host.local.scene=scene(mc.level,hostSettings,screens.containsKey(host.pos)?own:0,hostRange,all);
        if (!all.isEmpty()) acoustics.tick(mc.level,eye,all);
    }
    private SpeakerSystem.Scene scene(ClientLevel level,CinemaState s,float own,int range,List<SpeakerSystem.Speaker> all) {
        var list=new ArrayList<SpeakerSystem.Speaker>();
        for (var x:s.speakers) {
            var at=SpeakerBlock.source(x.pos(),level.getBlockState(x.pos()));
            long id=x.pos().asLong();
            list.add(new SpeakerSystem.Speaker(id,at.x,at.y,at.z,x.channel(),x.volume()/100f,acoustics.wall(id)));
        }
        if (list.isEmpty() && s.screen!=null) {
            // Without speakers the sound comes from the two halves of the screen.
            for (int i=0;i<2;i++) {
                var at=s.screen.point(s.screen.width()*(i==0?.15:.85),s.screen.height()*.4);
                long id=s.screen.corner().asLong()*2+i+1;
                list.add(new SpeakerSystem.Speaker(id,at.x+s.screen.facing().getStepX()*.3,at.y,at.z+s.screen.facing().getStepZ()*.3,i==0?Channel.LEFT:Channel.RIGHT,.8f,acoustics.wall(id)));
            }
        }
        all.addAll(list);
        return new SpeakerSystem.Scene(list,own*s.volume/100f,s.bass/100f,s.surround/100f,s.surroundMix,range);
    }
}
