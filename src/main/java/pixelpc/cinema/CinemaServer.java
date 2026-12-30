package pixelpc.cinema;

import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerBlockEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import static net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;

// Server side of the cinema. It checks rights, remembers settings and passes encoded packets from
// the player who runs a projector to the players nearby. It never decodes picture or sound.
public final class CinemaServer {
    static final int REACH=64, LINK_RANGE=64;
    // Bytes on their way to one viewer. Above the limit the viewer skips to the next key frame,
    // so a slow connection cannot queue video in front of game packets.
    static final int CONGESTED=640*1024, DRAINED=96*1024;

    static final class Viewer {
        ServerPlayer player;
        final AtomicInteger pending=new AtomicInteger();
        final TokenBucket keys=new TokenBucket(.8,3,System.nanoTime());
        boolean video,audio,wantVideo=true,wantAudio=true,needKey=true;
        int lag,fps,skips;
        long bytes;
        Viewer(ServerPlayer player) { this.player=player; }
        boolean watching() { return video && wantVideo; }

        // Speed of the connection, measured while packets wait in line. Written by the network thread.
        private long busy,drained;
        private volatile double speed;
        synchronized void queued(int size) {
            if (pending.getAndAdd(size)==0) { busy=System.nanoTime(); drained=0; }
        }
        synchronized void sent(int size) {
            drained+=size;
            long time=System.nanoTime()-busy;
            boolean empty=pending.addAndGet(-size)<=0;
            if (time<8_000_000L || drained<48*1024 || !empty && time<200_000_000L) return;
            double now=drained*1e9/time;
            speed=speed==0?now:speed*.7+now*.3;
            busy=System.nanoTime();
            drained=0;
        }
        // Video shares the connection with the game. About a third of a second of it may wait.
        int limit() { double v=speed; return v==0?CONGESTED:(int)Math.clamp(v*.3,DRAINED,CONGESTED); }
    }
    static final class Show {
        final int id;
        final ServerLevel level;
        final BlockPos pos;
        ServerPlayer host;
        final String hostName;
        final Map<UUID,Viewer> viewers=new LinkedHashMap<>();
        final TokenBucket budget;
        // Tiny packets cost the server as much as large ones, so their number is limited too.
        final TokenBucket packets,sounds;
        final long began;
        boolean broken,wantKey,paused,shared;
        long keyAsked,bytes,lastBytes,lastRate;
        int kbps,lastVideo=-1;
        Show(int id,ServerLevel level,BlockPos pos,ServerPlayer host,TokenBucket budget,long now) {
            this.id=id; this.level=level; this.pos=pos; this.host=host; this.budget=budget; began=now;
            hostName=host.getGameProfile().name();
            packets=new TokenBucket(500,500,now);
            sounds=new TokenBucket(80,160,now);
        }
        void describe(CinemaState s) {
            s.stream=id;
            s.host=host.getUUID();
            s.hostName=hostName;
            s.paused=paused;
            s.shared=shared;
        }
    }

    private static CinemaConfig config=new CinemaConfig();
    private static final Set<ProjectorEntity> projectors=new HashSet<>();
    private static final Map<Integer,Show> shows=new LinkedHashMap<>();
    // Open control panels receive a status line every second.
    private static final Map<UUID,BlockPos> panels=new HashMap<>();
    private static final Map<UUID,TokenBucket> limits=new HashMap<>();
    // Searching for screens and speakers looks at thousands of blocks.
    private static final Map<UUID,TokenBucket> searches=new HashMap<>();
    // Pending handover of a projector: target player and the key of the show.
    private record Handover(int show,long until) {}
    private static final Map<UUID,Handover> handovers=new HashMap<>();
    private static int ids=1;

    private CinemaServer() {}
    public static CinemaConfig config() { return config; }

    static void register() {
        ServerPlayNetworking.registerGlobalReceiver(CinemaMedia.TYPE,(packet,ctx)->media(ctx.player(),packet));
        ServerPlayNetworking.registerGlobalReceiver(CinemaMessage.TYPE,(packet,ctx)->message(ctx.player(),packet));
        ServerLifecycleEvents.SERVER_STARTING.register(server->
            config=CinemaConfig.load(FabricLoader.getInstance().getConfigDir().resolve("mine-os-cinema-server.properties")));
        ServerLifecycleEvents.SERVER_STOPPED.register(server->clear());
        ServerBlockEntityEvents.BLOCK_ENTITY_LOAD.register((entity,level)->{
            if (!(entity instanceof ProjectorEntity p)) return;
            p.recheck=true;
            projectors.add(p);
            // The show went on while its chunk was unloaded.
            for (var show:shows.values()) if (show.level==level && show.pos.equals(p.getBlockPos())) show.describe(p.state());
        });
        ServerBlockEntityEvents.BLOCK_ENTITY_UNLOAD.register((entity,level)->{ if (entity instanceof ProjectorEntity p) projectors.remove(p); });
        ServerPlayConnectionEvents.DISCONNECT.register((handler,server)->server.execute(()->disconnect(handler.player)));
        // Death and the way back from the End replace the player object.
        ServerPlayerEvents.AFTER_RESPAWN.register((old,player,alive)->{
            for (var show:shows.values()) {
                if (show.host==old) show.host=player;
                var v=show.viewers.get(player.getUUID());
                if (v!=null) v.player=player;
            }
        });
        ServerTickEvents.END_SERVER_TICK.register(CinemaServer::tick);
    }
    private static void clear() {
        projectors.clear();
        shows.clear();
        panels.clear();
        limits.clear();
        searches.clear();
        handovers.clear();
    }

    // ---------------------------------------------------------------- rights

    private static boolean admin(ServerPlayer p) {
        return Commands.hasPermission(Commands.LEVEL_GAMEMASTERS).test(p.createCommandSourceStack());
    }
    static boolean mayRun(ServerPlayer p,ProjectorEntity projector) {
        return !p.isSpectator() && (projector.state().mayRun(p.getUUID()) || projector.state().owner==null || admin(p));
    }
    private static boolean mayManage(ServerPlayer p,ProjectorEntity projector) {
        return !p.isSpectator() && (p.getUUID().equals(projector.state().owner) || projector.state().owner==null || admin(p));
    }
    private static boolean near(ServerPlayer p,ProjectorEntity projector) {
        if (p.level()!=projector.getLevel() || !p.isAlive()) return false;
        var area=projector.state().screen;
        return projector.getBlockPos().closerToCenterThan(p.position(),REACH) || area!=null && area.center().closerThan(p.position(),REACH);
    }
    // A projector placed by a command belongs to the first person who uses it.
    private static void claim(ServerPlayer p,ProjectorEntity projector) {
        if (projector.state().owner!=null) return;
        projector.state().owner=p.getUUID();
        projector.state().ownerName=p.getGameProfile().name();
    }
    private static boolean search(ServerPlayer p) {
        long now=System.nanoTime();
        if (searches.computeIfAbsent(p.getUUID(),k->new TokenBucket(1.5,4,now)).take(1,now)) return true;
        return false;
    }
    private static ProjectorEntity projector(ServerLevel level,BlockPos pos) {
        return level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof ProjectorEntity p?p:null;
    }

    // ---------------------------------------------------------------- messages

    private static void send(ServerPlayer p,CinemaMessage m) {
        if (!p.hasDisconnected() && ServerPlayNetworking.canSend(p,CinemaMessage.TYPE)) ServerPlayNetworking.send(p,m);
    }
    private static void send(ServerPlayer p,byte op,BlockPos pos,Consumer<ByteBuf> body) { send(p,CinemaMessage.of(op,pos,body)); }
    private static void denied(ServerPlayer p,BlockPos pos,String key) { send(p,CinemaMessage.DENIED,pos,b->CinemaMessage.text(b,key)); }

    static void open(ServerPlayer player,ProjectorEntity projector) {
        if (near(player,projector)) send(player,CinemaMessage.of(CinemaMessage.OPEN,projector.getBlockPos()));
    }
    // A click on a screen or a speaker opens the projector that uses it.
    static boolean openFor(ServerPlayer player,BlockPos part) {
        for (var p:projectors) {
            if (p.getLevel()!=player.level()) continue;
            var s=p.state();
            if (s.screen!=null && s.screen.contains(part) || s.speakers.stream().anyMatch(x->x.pos().equals(part))) {
                open(player,p);
                return true;
            }
        }
        return false;
    }
    static ProjectorEntity nearest(ServerPlayer player) {
        return projectors.stream().filter(p->near(player,p))
            .min(Comparator.comparingDouble(p->p.getBlockPos().distToCenterSqr(player.position()))).orElse(null);
    }

    private static boolean allow(ServerPlayer p) {
        long now=System.nanoTime();
        return limits.computeIfAbsent(p.getUUID(),k->new TokenBucket(120,240,now)).take(1,now);
    }

    private static void message(ServerPlayer player,CinemaMessage m) {
        if (!allow(player)) return;
        try {
            var b=m.body();
            if (m.op()==CinemaMessage.STATS) { stats(player,b); return; }
            if (m.op()==CinemaMessage.WATCH) { watch(player,b); return; }
            if (m.op()==CinemaMessage.PANEL) {
                if (b.readBoolean()) panels.put(player.getUUID(),m.pos()); else panels.remove(player.getUUID());
                return;
            }
            // The person who runs a show controls it from anywhere, also dead or in another world.
            var own=shows.values().stream().filter(x->x.host==player && x.pos.equals(m.pos())).findFirst().orElse(null);
            if (own!=null) switch (m.op()) {
                case CinemaMessage.STOP -> { end(own,"stopped"); return; }
                case CinemaMessage.HOLD,CinemaMessage.SHARE -> {
                    boolean on=b.readBoolean();
                    if (m.op()==CinemaMessage.HOLD) own.paused=on; else own.shared=on;
                    var p=projector(own.level,own.pos);
                    if (p!=null) { own.describe(p.state()); p.changed(); }
                    return;
                }
                default -> {}
            }
            var projector=projector(player.level(),m.pos());
            if (projector==null || !near(player,projector)) {
                if (m.op()==CinemaMessage.START || m.op()==CinemaMessage.SET) denied(player,m.pos(),"far");
                return;
            }
            switch (m.op()) {
                case CinemaMessage.STOP -> {
                    var show=show(projector);
                    if (show!=null && mayRun(player,projector)) end(show,"stopped");
                }
                case CinemaMessage.START -> start(player,projector,b.readInt());
                case CinemaMessage.INPUT -> {
                    var show=show(projector);
                    if (show!=null && show.shared && !show.paused && show.host!=player && mayRun(player,projector) && m.data().length<=2300)
                        send(show.host,CinemaMessage.REMOTE,m.pos(),out->{
                            CinemaState.uuid(out,player.getUUID());
                            out.writeBytes(m.data());
                        });
                }
                case CinemaMessage.HANDOVER -> handover(player,projector,CinemaState.uuid(b),CinemaMessage.text(b),b.readInt());
                case CinemaMessage.SCAN -> scan(player,projector);
                case CinemaMessage.SET -> set(player,projector,b.readByte(),b);
                default -> {}
            }
        } catch (IndexOutOfBoundsException | IllegalArgumentException malformed) { /* Not from our client. */ }
    }

    // ---------------------------------------------------------------- settings

    public static final byte POWER=1, QUALITY=2, FIT=3, BRIGHTNESS=4, VOLUME=5, BASS=6, SURROUND=7, BEAM=8, MIX=9, SCREEN=10,
        SPEAKER=11, CHANNEL=12, LEVEL=13, ACCESS=14, INVITE=15, REMOVE=16, ROTATE=17, AUTO=18;

    private static void set(ServerPlayer player,ProjectorEntity p,byte key,ByteBuf b) {
        if (!mayRun(player,p) || (key==ACCESS || key==INVITE || key==REMOVE) && !mayManage(player,p)) {
            denied(player,p.getBlockPos(),"denied");
            return;
        }
        if ((key==AUTO || key==SCREEN) && !search(player)) { denied(player,p.getBlockPos(),"slow"); return; }
        claim(player,p);
        var s=p.state();
        switch (key) {
            case POWER -> {
                boolean on=b.readBoolean();
                if (!on) { var show=show(p); if (show!=null) end(show,"off"); }
                p.power(on);
                lamps(p);
            }
            case QUALITY -> s.quality=CinemaState.Quality.of(b.readByte());
            case FIT -> s.fit=CinemaState.Fit.of(b.readByte());
            case BRIGHTNESS -> s.brightness=Math.clamp(b.readUnsignedByte(),20,150);
            case VOLUME -> s.volume=CinemaState.percent(b.readUnsignedByte(),100);
            case BASS -> s.bass=CinemaState.percent(b.readUnsignedByte(),200);
            case SURROUND -> s.surround=CinemaState.percent(b.readUnsignedByte(),200);
            case BEAM -> s.beam=b.readBoolean();
            case MIX -> s.surroundMix=b.readBoolean();
            case SCREEN -> linkScreen(p,BlockPos.of(b.readLong()));
            case SPEAKER -> {
                var pos=BlockPos.of(b.readLong());
                if (!pos.closerThan(p.getBlockPos(),LINK_RANGE) || !p.getLevel().hasChunkAt(pos)) return;
                if (toggleSpeaker(p,SpeakerBlock.base(p.getLevel(),pos),player).equals("speakerTaken")) denied(player,p.getBlockPos(),"speakerTaken");
            }
            case CHANNEL,LEVEL -> {
                var pos=BlockPos.of(b.readLong());
                int value=b.readUnsignedByte();
                s.speakers.replaceAll(x->!x.pos().equals(pos)?x:key==CHANNEL?new CinemaState.Speaker(pos,Channel.of(value),x.volume())
                    :new CinemaState.Speaker(pos,x.channel(),CinemaState.percent(value,200)));
            }
            case ACCESS -> s.access=CinemaState.Access.of(b.readByte());
            case INVITE -> {
                var name=CinemaMessage.text(b);
                var target=p.getLevel().getServer().getPlayerList().getPlayerByName(name);
                if (target==null) { denied(player,p.getBlockPos(),"noPlayer"); return; }
                if (s.guests.size()<CinemaState.MAX_GUESTS && !target.getUUID().equals(s.owner)) s.guests.put(target.getUUID(),target.getGameProfile().name());
            }
            case REMOVE -> s.guests.remove(CinemaState.uuid(b));
            case ROTATE -> p.rotate();
            case AUTO -> { autoSetup(p,(ServerLevel)p.getLevel()); lamps(p); }
            default -> { return; }
        }
        p.changed();
    }

    static String linkScreen(ProjectorEntity p,BlockPos panel) {
        var level=(ServerLevel)p.getLevel();
        if (!panel.closerThan(p.getBlockPos(),LINK_RANGE) || !level.hasChunkAt(panel)) return "farScreen";
        var area=ScreenBlock.area(level,panel);
        if (area==null) return "noScreen";
        p.state().screen=area;
        p.changed();
        return "screenLinked";
    }
    static String toggleSpeaker(ProjectorEntity p,BlockPos pos,ServerPlayer player) {
        var level=(ServerLevel)p.getLevel();
        var s=p.state();
        if (s.speakers.removeIf(x->x.pos().equals(pos))) {
            lamp(level,pos,false);
            p.changed();
            return "speakerRemoved";
        }
        if (s.speakers.size()>=CinemaState.MAX_SPEAKERS || !pos.closerThan(p.getBlockPos(),LINK_RANGE) || !level.hasChunkAt(pos)) return "farSpeaker";
        var block=level.getBlockState(pos);
        if (!(block.getBlock() instanceof SpeakerBlock speaker)) return "noSpeaker";
        // One speaker follows one projector. Nobody takes it away from a cinema of somebody else.
        for (var other:projectors) if (other!=p && other.getLevel()==level && other.state().speakers.stream().anyMatch(x->x.pos().equals(pos))
            && (player==null || !mayRun(player,other))) return "speakerTaken";
        for (var other:projectors) if (other!=p && other.getLevel()==level && other.state().speakers.removeIf(x->x.pos().equals(pos))) other.changed();
        s.speakers.add(new CinemaState.Speaker(pos.immutable(),Channel.suggest(speaker.kind,s.screen,SpeakerBlock.source(pos,block)),100));
        lamp(level,pos,p.on());
        p.changed();
        return "speakerLinked";
    }

    private static void lamp(ServerLevel level,BlockPos pos,boolean on) {
        if (!level.hasChunkAt(pos)) return;
        var state=level.getBlockState(pos);
        if (state.getBlock() instanceof SpeakerBlock && state.getValue(LIT)!=on) level.setBlockAndUpdate(pos,state.setValue(LIT,on));
    }
    private static void lamps(ProjectorEntity p) {
        for (var s:p.state().speakers) lamp((ServerLevel)p.getLevel(),s.pos(),p.on());
    }

    // ---------------------------------------------------------------- discovery

    // Finds the best screen in front of the lens and every free speaker around it.
    static void autoSetup(ProjectorEntity p,ServerLevel level) {
        var screens=screens(p,level);
        if (p.state().screen==null || !screens.contains(p.state().screen)) if (!screens.isEmpty()) p.state().screen=screens.getFirst();
        for (var pos:speakers(p,level)) {
            if (p.state().speakers.size()>=CinemaState.MAX_SPEAKERS) break;
            boolean taken=projectors.stream().anyMatch(o->o.getLevel()==level && o.state().speakers.stream().anyMatch(x->x.pos().equals(pos)));
            if (!taken) toggleSpeaker(p,pos,null);
        }
    }

    // The world without its unloaded chunks, which a ray would otherwise load or even generate.
    private record Loaded(ServerLevel level) implements BlockGetter {
        @Override public BlockEntity getBlockEntity(BlockPos pos) { return null; }
        @Override public BlockState getBlockState(BlockPos pos) { return level.hasChunkAt(pos)?level.getBlockState(pos):Blocks.AIR.defaultBlockState(); }
        @Override public FluidState getFluidState(BlockPos pos) { return Fluids.EMPTY.defaultFluidState(); }
        @Override public int getHeight() { return level.getHeight(); }
        @Override public int getMinY() { return level.getMinY(); }
    }
    // Rays spread from the lens like the picture does. Larger and more central screens come first.
    static List<ScreenArea> screens(ProjectorEntity p,ServerLevel level) {
        var state=p.getBlockState();
        var from=ProjectorBlock.lens(p.getBlockPos(),state);
        var facing=state.getValue(FACING);
        var right=facing.getClockWise();
        var found=new LinkedHashMap<ScreenArea,Integer>();
        var seen=new HashSet<BlockPos>();
        var loaded=new Loaded(level);
        for (int y=-7;y<=9;y++) for (int x=-12;x<=12;x++) {
            var dir=new Vec3(facing.getStepX()+right.getStepX()*x*.075,y*.075,facing.getStepZ()+right.getStepZ()*x*.075).normalize();
            var hit=loaded.clip(new ClipContext(from,from.add(dir.scale(LINK_RANGE)),ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,CollisionContext.empty()));
            if (hit.getType()!=HitResult.Type.BLOCK) continue;
            var pos=((BlockHitResult)hit).getBlockPos();
            var area=found.keySet().stream().filter(a->a.contains(pos)).findFirst().orElse(null);
            if (area==null && seen.add(pos)) area=ScreenBlock.area(level,pos);
            if (area!=null && area.inFront(from)) found.merge(area,1,Integer::sum);
        }
        return found.entrySet().stream().sorted(Map.Entry.<ScreenArea,Integer>comparingByValue().reversed()).map(Map.Entry::getKey).limit(8).toList();
    }

    static List<BlockPos> speakers(ProjectorEntity p,ServerLevel level) {
        var center=p.getBlockPos();
        var area=p.state().screen;
        int r=24;
        int x0=center.getX()-r,x1=center.getX()+r,z0=center.getZ()-r,z1=center.getZ()+r,y0=center.getY()-10,y1=center.getY()+10;
        if (area!=null) {
            var c=area.center();
            x0=Math.min(x0,(int)c.x-area.width()/2-6); x1=Math.max(x1,(int)c.x+area.width()/2+6);
            z0=Math.min(z0,(int)c.z-area.width()/2-6); z1=Math.max(z1,(int)c.z+area.width()/2+6);
            y0=Math.min(y0,area.corner().getY()-6); y1=Math.max(y1,area.corner().getY()+area.height()+4);
        }
        y0=Math.max(y0,level.getMinY()); y1=Math.min(y1,level.getMaxY());
        var out=new ArrayList<BlockPos>();
        for (int cx=x0>>4;cx<=x1>>4;cx++) for (int cz=z0>>4;cz<=z1>>4;cz++) {
            if (!level.hasChunk(cx,cz)) continue;
            var chunk=level.getChunk(cx,cz);
            for (int sy=y0>>4;sy<=y1>>4;sy++) {
                // Most sections have no speaker in their palette and are skipped at once.
                var section=chunk.getSection(level.getSectionIndexFromSectionY(sy));
                if (section.hasOnlyAir() || !section.maybeHas(s->s.getBlock() instanceof SpeakerBlock)) continue;
                for (int i=0;i<4096;i++) {
                    int bx=i&15,bz=i>>4&15,by=i>>8;
                    if (!(section.getBlockState(bx,by,bz).getBlock() instanceof SpeakerBlock)) continue;
                    var pos=new BlockPos((cx<<4)+bx,(sy<<4)+by,(cz<<4)+bz);
                    if (pos.getX()>=x0 && pos.getX()<=x1 && pos.getZ()>=z0 && pos.getZ()<=z1 && pos.getY()>=y0 && pos.getY()<=y1
                            && SpeakerBlock.base(level,pos).equals(pos) && pos.closerThan(center,LINK_RANGE)) out.add(pos);
                }
            }
        }
        out.sort(Comparator.comparingDouble(pos->pos.distSqr(center)));
        return out.size()>32?out.subList(0,32):out;
    }

    private static void scan(ServerPlayer player,ProjectorEntity p) {
        if (!mayRun(player,p)) return;
        if (!search(player)) return;
        var level=(ServerLevel)p.getLevel();
        var screens=screens(p,level);
        var speakers=speakers(p,level);
        send(player,CinemaMessage.FOUND,p.getBlockPos(),b->{
            b.writeByte(screens.size());
            for (var a:screens) {
                b.writeLong(a.corner().asLong());
                b.writeByte(a.facing().get2DDataValue());
                b.writeByte(a.width());
                b.writeByte(a.height());
            }
            b.writeByte(speakers.size());
            for (var s:speakers) {
                b.writeLong(s.asLong());
                b.writeByte(((SpeakerBlock)level.getBlockState(s).getBlock()).kind.ordinal());
            }
        });
    }

    // Called when a panel appears or disappears.
    static void screenChanged(ServerLevel level,BlockPos pos) {
        for (var p:projectors) {
            if (p.getLevel()!=level) continue;
            var area=p.state().screen;
            if (area==null ? pos.closerThan(p.getBlockPos(),LINK_RANGE)
                : pos.get(area.facing().getAxis())==area.corner().get(area.facing().getAxis()) && area.bounds().inflate(1.5).contains(Vec3.atCenterOf(pos)))
                p.recheck=true;
        }
    }
    static void speakerRemoved(ServerLevel level,BlockPos pos) {
        for (var p:projectors) if (p.getLevel()==level && p.state().speakers.stream().anyMatch(s->s.pos().equals(pos))) p.recheck=true;
    }
    static void removed(ServerLevel level,BlockPos pos) {
        for (var show:List.copyOf(shows.values())) if (show.level==level && show.pos.equals(pos)) end(show,"removed");
        projectors.removeIf(p->p.getLevel()==level && p.getBlockPos().equals(pos));
    }
    // The projector is about to disappear. Its speakers go dark while they are still known.
    static void dark(ProjectorEntity p,ServerLevel level) { for (var s:p.state().speakers) lamp(level,s.pos(),false); }

    // Follows changes of the building: a grown, cut or removed screen, and broken speakers.
    private static void recheck(ProjectorEntity p) {
        p.recheck=false;
        var level=(ServerLevel)p.getLevel();
        var s=p.state();
        boolean changed=false;
        if (s.screen!=null) {
            var old=s.screen;
            ScreenArea next=null;
            boolean loaded=true;
            // Half loaded, a wide screen looks cut. It is measured when all of its chunks are there.
            for (int u=0;u<old.width()+15;u+=16) loaded&=level.hasChunkAt(old.cell(Math.min(u,old.width()-1),0));
            if (!loaded) p.recheck=true;
            else search: for (int v=0;v<old.height();v++) for (int u=0;u<old.width();u++) {
                var cell=old.cell(u,v);
                if (ScreenBlock.panel(level.getBlockState(cell),old.facing())) { next=ScreenBlock.area(level,cell); break search; }
            }
            if (loaded && !old.equals(next)) { s.screen=next; changed=true; }
        } else {
            var screens=screens(p,level);
            if (!screens.isEmpty()) { s.screen=screens.getFirst(); changed=true; }
        }
        changed|=s.speakers.removeIf(x->level.hasChunkAt(x.pos()) && !(level.getBlockState(x.pos()).getBlock() instanceof SpeakerBlock));
        if (changed) p.changed();
        lamps(p);
    }

    // ---------------------------------------------------------------- shows

    static Show show(ProjectorEntity p) {
        var show=shows.get(p.state().stream);
        return show!=null && show.level==p.getLevel() && show.pos.equals(p.getBlockPos())?show:null;
    }

    private static void start(ServerPlayer player,ProjectorEntity p,int takeover) {
        var pos=p.getBlockPos();
        if (!mayRun(player,p)) { denied(player,pos,"denied"); return; }
        if (!config.enabled) { denied(player,pos,"disabled"); return; }
        if (p.state().screen==null) { denied(player,pos,"noScreen"); return; }
        var old=show(p);
        var offer=handovers.get(player.getUUID());
        boolean agreed=old!=null && takeover==old.id && offer!=null && offer.show==old.id && System.nanoTime()<offer.until;
        if (old!=null && old.host!=player && !agreed) { denied(player,pos,"busy"); return; }
        for (var other:shows.values()) if (other!=old && other.host==player) { denied(player,pos,"hosting"); return; }
        if (shows.size()-(old==null?0:1)>=config.maxShows) { denied(player,pos,"limit"); return; }
        // Two projectors in one picture disturb each other. An idle one makes room.
        for (var other:List.copyOf(projectors)) {
            if (other==p || other.getLevel()!=p.getLevel() || !other.on() || !p.state().screen.equals(other.state().screen)) continue;
            if (show(other)!=null) { denied(player,pos,"busy"); return; }
            other.power(false);
            lamps(other);
        }
        if (old!=null) end(old,old.host==player?"restarted":"handover");
        handovers.remove(player.getUUID());
        claim(player,p);
        long now=System.nanoTime();
        // Audio and packet headers get their own share on top of the video limit.
        double bytes=(config.maxKbps*1.35+400)*125;
        var show=new Show(ids++,(ServerLevel)p.getLevel(),pos,player,new TokenBucket(bytes,Math.max(CinemaMedia.MAX_FRAME*1.5,bytes*1.5),now),now);
        shows.put(show.id,show);
        show.describe(p.state());
        if (!p.on()) p.power(true);
        lamps(p);
        p.changed();
        send(player,CinemaMessage.STARTED,pos,b->{
            b.writeInt(show.id);
            b.writeShort(config.maxHeight);
            b.writeByte(config.maxFps);
            b.writeInt(config.maxKbps);
            b.writeByte(config.audioRange);
        });
        audience(show);
    }

    static void end(Show show,String reason) {
        shows.remove(show.id);
        handovers.values().removeIf(x->x.show==show.id);
        var message=CinemaMessage.of(CinemaMessage.ENDED,show.pos,b->{ b.writeInt(show.id); CinemaMessage.text(b,reason); });
        for (var v:show.viewers.values()) send(v.player,message);
        send(show.host,message);
        var p=projector(show.level,show.pos);
        if (p!=null && p.state().stream==show.id) {
            p.state().stream=0;
            p.state().host=null;
            p.state().hostName="";
            p.state().paused=p.state().shared=false;
            p.changed();
        }
    }

    private static void handover(ServerPlayer player,ProjectorEntity p,UUID target,String url,int second) {
        var show=show(p);
        if (show==null || show.host!=player || target==null || !url.matches("https?://.{1,2040}")) return;
        var next=p.getLevel().getServer().getPlayerList().getPlayer(target);
        if (next==null || next==player || !near(next,p)) { denied(player,p.getBlockPos(),"noPlayer"); return; }
        // The person who runs the show agrees by offering it; the next one needs the same rights.
        if (!mayRun(next,p)) { denied(player,p.getBlockPos(),"noRights"); return; }
        handovers.put(target,new Handover(show.id,System.nanoTime()+40_000_000_000L));
        send(next,CinemaMessage.TAKE,p.getBlockPos(),b->{
            b.writeInt(show.id);
            CinemaMessage.text(b,player.getGameProfile().name());
            CinemaMessage.text(b,url);
            b.writeInt(Math.max(0,second));
        });
    }

    private static void disconnect(ServerPlayer player) {
        for (var show:List.copyOf(shows.values())) {
            if (show.host==player) end(show,"hostLeft");
            else show.viewers.remove(player.getUUID());
        }
        panels.remove(player.getUUID());
        limits.remove(player.getUUID());
        searches.remove(player.getUUID());
        handovers.remove(player.getUUID());
        ScreenItem.forget(player.getUUID());
    }

    // ---------------------------------------------------------------- relay

    static void askKey(Show show) {
        long now=System.nanoTime();
        // One key frame serves everyone who waits, so requests are merged.
        if (now-show.keyAsked<400_000_000L) { show.wantKey=true; return; }
        show.keyAsked=now;
        show.wantKey=false;
        send(show.host,CinemaMessage.KEY,show.pos,b->b.writeInt(show.id));
    }

    private static void media(ServerPlayer player,CinemaMedia m) {
        var show=shows.get(m.stream());
        if (show==null || show.host!=player || !m.valid()) return;
        int size=m.data().length+32;
        boolean first=m.part()==0;
        if (m.kind()==CinemaMedia.AUDIO && !show.sounds.take(1,System.nanoTime())) return;
        // During a pause nothing of the page is passed on, whatever the client sends.
        if (show.paused && m.kind()!=CinemaMedia.AUDIO) { show.broken|=m.video(); return; }
        if (!show.packets.take(1,System.nanoTime()) || !show.budget.take(size,System.nanoTime())) {
            if (m.video()) { show.broken=true; askKey(show); }
            return;
        }
        if (m.video()) {
            // A frame with a missing part is useless; wait for the next complete picture.
            if (show.broken) {
                if (m.kind()!=CinemaMedia.KEYFRAME || !first) return;
                show.broken=false;
            }
            show.lastVideo=m.sequence();
        }
        show.bytes+=size;
        for (var v:show.viewers.values()) {
            if (m.kind()==CinemaMedia.AUDIO) {
                // Sound may wait a little longer than pictures, but not without end.
                if (v.audio && v.wantAudio && v.pending.get()<CONGESTED+64*1024) relay(v,m,size);
                continue;
            }
            if (!v.watching()) continue;
            if (m.video()) {
                if (first && v.pending.get()>v.limit()) { if (!v.needKey) v.skips++; v.needKey=true; }
                if (v.needKey) {
                    if (m.kind()!=CinemaMedia.KEYFRAME || !first || v.pending.get()>v.limit()/2) continue;
                    v.needKey=false;
                }
            } else if (v.needKey) continue;
            relay(v,m,size);
        }
    }
    private static void relay(Viewer v,CinemaMedia m,int size) {
        if (v.player.hasDisconnected() || !ServerPlayNetworking.canSend(v.player,CinemaMedia.TYPE)) return;
        v.queued(size);
        v.bytes+=size;
        ServerPlayNetworking.getSender(v.player).sendPacket(m,future->v.sent(size));
    }

    private static void watch(ServerPlayer player,ByteBuf b) {
        var show=shows.get(b.readInt());
        var v=show==null?null:show.viewers.get(player.getUUID());
        if (v==null) return;
        boolean video=b.readBoolean(),audio=b.readBoolean(),key=b.readBoolean();
        if (video && (!v.wantVideo || key) && v.keys.take(1,System.nanoTime())) { v.needKey=true; askKey(show); }
        v.wantVideo=video;
        v.wantAudio=audio;
    }
    private static void stats(ServerPlayer player,ByteBuf b) {
        var show=shows.get(b.readInt());
        var v=show==null?null:show.viewers.get(player.getUUID());
        if (v==null) return;
        v.lag=b.readUnsignedShort();
        v.fps=b.readUnsignedByte();
        v.skips+=b.readUnsignedByte();
    }

    // Who can see and hear the show. Leaving needs a few more blocks than entering.
    private static void audience(Show show) {
        var p=projector(show.level,show.pos);
        if (p==null) {
            // The chunk is unloaded, so nobody is near. The show waits for the audience.
            if (show.level.hasChunkAt(show.pos)) { end(show,"removed"); return; }
            for (var v:show.viewers.values()) send(v.player,CinemaMessage.LEAVE,show.pos,b->b.writeInt(show.id));
            show.viewers.clear();
            return;
        }
        var s=p.state();
        if (!p.on() || s.screen==null) { end(show,p.on()?"noScreen":"off"); return; }
        var sources=new ArrayList<Vec3>();
        for (var speaker:s.speakers) sources.add(Vec3.atCenterOf(speaker.pos()));
        if (sources.isEmpty()) sources.add(s.screen.center());
        var bounds=s.screen.bounds();
        for (var player:show.level.players()) {
            if (player==show.host) continue;
            var v=show.viewers.get(player.getUUID());
            double extra=v==null?0:6;
            var eye=player.getEyePosition();
            boolean video=bounds.distanceToSqr(eye)<(config.videoRange+extra)*(config.videoRange+extra);
            double hear=config.audioRange+extra;
            boolean audio=sources.stream().anyMatch(x->x.distanceToSqr(eye)<hear*hear);
            if (!video && !audio) {
                if (v!=null) {
                    show.viewers.remove(player.getUUID());
                    send(player,CinemaMessage.LEAVE,show.pos,b->b.writeInt(show.id));
                }
                continue;
            }
            if (v==null) {
                if (!ServerPlayNetworking.canSend(player,CinemaMedia.TYPE)) continue;
                v=new Viewer(player);
                show.viewers.put(player.getUUID(),v);
                send(player,CinemaMessage.JOIN,show.pos,b->{ b.writeInt(show.id); b.writeByte(config.audioRange); });
            }
            if (video && !v.video) { v.needKey=true; askKey(show); }
            v.video=video;
            v.audio=audio;
        }
        show.viewers.values().removeIf(v->v.player.hasDisconnected() || v.player.level()!=show.level);
    }

    private static void tick(MinecraftServer server) {
        int now=server.getTickCount();
        for (var p:List.copyOf(projectors)) if (p.recheck && !p.isRemoved() && p.getLevel()!=null) recheck(p);
        if (now%5==0) for (var show:List.copyOf(shows.values())) {
            if (show.host.hasDisconnected()) { end(show,"hostLeft"); continue; }
            audience(show);
            boolean waiting=show.wantKey;
            // A viewer whose connection has drained gets the picture back.
            for (var v:show.viewers.values()) waiting|=v.watching() && v.needKey && v.pending.get()<Math.min(DRAINED,v.limit()/2);
            if (waiting) askKey(show);
        }
        if (now%20!=0) return;
        long time=System.nanoTime();
        for (var show:shows.values()) {
            if (show.lastRate!=0) show.kbps=(int)((show.bytes-show.lastBytes)*8_000_000L/Math.max(1,time-show.lastRate));
            show.lastRate=time;
            show.lastBytes=show.bytes;
            int watching=(int)show.viewers.values().stream().filter(Viewer::watching).count();
            int congested=(int)show.viewers.values().stream().filter(v->v.watching() && (v.needKey || v.pending.get()>v.limit()/2)).count();
            int skips=show.viewers.values().stream().mapToInt(v->{ int n=v.skips; v.skips=0; return n; }).sum();
            var lags=show.viewers.values().stream().filter(Viewer::watching).mapToInt(v->v.lag).sorted().toArray();
            int lag=lags.length==0?0:lags[lags.length/2];
            send(show.host,CinemaMessage.FEEDBACK,show.pos,b->{
                b.writeInt(show.id);
                b.writeByte(Math.min(255,show.viewers.size()));
                b.writeByte(Math.min(255,watching));
                b.writeByte(Math.min(255,congested));
                b.writeByte(Math.min(255,skips));
                b.writeShort(Math.min(65535,lag));
            });
        }
        panels.entrySet().removeIf(e->{
            var player=server.getPlayerList().getPlayer(e.getKey());
            var p=player==null?null:projector(player.level(),e.getValue());
            if (p==null || !near(player,p)) return true;
            var show=show(p);
            send(player,CinemaMessage.STATUS,p.getBlockPos(),b->{
                b.writeBoolean(show!=null);
                b.writeBoolean(mayRun(player,p));
                b.writeBoolean(mayManage(player,p));
                b.writeInt(show==null?0:show.kbps);
                b.writeInt(show==null?0:(int)((time-show.began)/1_000_000_000L));
                var list=show==null || !mayRun(player,p)?List.<Viewer>of():show.viewers.values().stream().limit(24).toList();
                b.writeByte(show==null?0:Math.min(255,show.viewers.size()));
                b.writeByte(list.size());
                for (var v:list) {
                    CinemaState.uuid(b,v.player.getUUID());
                    CinemaMessage.text(b,v.player.getGameProfile().name());
                    b.writeBoolean(v.watching());
                    b.writeShort(Math.min(65535,v.lag));
                    b.writeBoolean(mayRun(v.player,p));
                }
            });
            return false;
        });
    }

    // For tests and the debug overlay of the integrated server.
    static int showCount() { return shows.size(); }
}
