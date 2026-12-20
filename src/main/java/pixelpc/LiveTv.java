package pixelpc;

import java.util.*;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

// Server thread only. No cached frames or automatic subscriptions to a later broadcast.
final class LiveTv {
    private record Screen(ServerLevel level,BlockPos pos) {
        boolean valid() {
            return level.hasChunkAt(pos) && TelevisionBlock.acceptsCamera(level.getBlockState(pos));
        }
        boolean near(ServerPlayer player) {
            return player.level()==level && player.isAlive() && !player.isRemoved() && !player.isSpectator()
                && (player.isWithinBlockInteractionRange(pos,1.0) || TvRemote.aimed(player,pos));
        }
    }
    private static final class Show {
        final Screen screen;
        final UUID id=UUID.randomUUID();
        long last,nextTint;
        Show(Screen screen) { this.screen=screen; last=screen.level.getGameTime(); }
        boolean live() { return screen.valid() && screen.level.getGameTime()-last<60; }
    }
    private static final Map<ServerPlayer,Show> shows=new HashMap<>();
    private static final Map<ServerPlayer,Show> viewers=new HashMap<>();

    private static void send(ServerPlayer p,String action,String target,String value) {
        if (!p.isRemoved() && ServerPlayNetworking.canSend(p,Control.TYPE))
            ServerPlayNetworking.send(p,new Control(action,target,value));
    }
    static void start(ServerPlayer host,BlockPos source,String target) {
        BlockPos pos;
        try { pos=BlockPos.of(Long.parseLong(target)); }
        catch (NumberFormatException bad) { return; }
        var screen=new Screen(host.level(),pos);
        if (source.distSqr(pos)>36 || !screen.valid()) {
            send(host,"tvState","tvMissing","");
            return;
        }
        if (shows.containsKey(host) || shows.values().stream().anyMatch(s->s.screen.equals(screen))) {
            send(host,"tvState","tvBusy","");
            return;
        }
        shows.put(host,new Show(screen));
        send(host,"tvState","on",target);
    }
    static void watch(ServerPlayer player,BlockPos pos) {
        var screen=new Screen(player.level(),pos.immutable());
        if (!screen.valid() || !screen.near(player) || !ServerPlayNetworking.canSend(player,VideoFrame.TYPE)
                || !ServerPlayNetworking.canSend(player,Control.TYPE)) return;
        for (var entry:shows.entrySet()) {
            var show=entry.getValue();
            if (!show.screen.equals(screen) || !show.live()) continue;
            viewers.put(player,show);
            send(player,"tvOpen",show.id.toString(),pos.asLong()+" "+entry.getKey().getUUID());
            return;
        }
        send(player,"tvIdle","",Long.toString(pos.asLong()));
    }
    static void leave(ServerPlayer player,String id) {
        var show=viewers.get(player);
        if (show!=null && show.id.toString().equals(id)) viewers.remove(player);
    }
    static boolean broadcasting(ServerLevel level,BlockPos pos) {
        var screen=new Screen(level,pos);
        return shows.values().stream().anyMatch(show->show.screen.equals(screen));
    }
    static void powerOff(ServerLevel level,BlockPos pos) {
        var screen=new Screen(level,pos);
        for (var host:List.copyOf(shows.keySet())) if (shows.get(host).screen.equals(screen)) stop(host);
    }
    private static void tint(Screen screen,int rgb) {
        String target=Long.toString(screen.pos.asLong()),value=Integer.toString(rgb);
        for (var player:screen.level.players()) {
            if (screen.pos.closerToCenterThan(player.position(),16)) send(player,"tvGlow",target,value);
        }
    }
    static void stop(ServerPlayer host) {
        var show=shows.remove(host);
        if (show==null) return;
        tint(show.screen,TvTint.STATIC);
        send(host,"tvState","off","");
        viewers.entrySet().removeIf(entry->{
            if (entry.getValue()!=show) return false;
            send(entry.getKey(),"tvEnd",show.id.toString(),"");
            return true;
        });
    }
    static void frame(ServerPlayer host,VideoFrame verified) {
        var show=shows.get(host);
        if (show==null) return;
        if (!show.live()) { stop(host); return; }
        show.last=show.screen.level.getGameTime();
        if (show.last>=show.nextTint) {
            show.nextTint=show.last+5;
            tint(show.screen,TvTint.average(verified.pixels()));
        }
        var packet=new VideoFrame(show.id,"!tv",verified.pixels());
        viewers.forEach((viewer,sub)->{
            if (sub==show && show.screen.near(viewer)) ServerPlayNetworking.send(viewer,packet);
        });
    }
    static void tick() {
        for (var host:List.copyOf(shows.keySet())) if (!shows.get(host).live()) stop(host);
        viewers.entrySet().removeIf(entry->{
            if (entry.getValue().screen.near(entry.getKey())) return false;
            send(entry.getKey(),"tvEnd",entry.getValue().id.toString(),"");
            return true;
        });
    }
    static void disconnect(ServerPlayer p) { viewers.remove(p); stop(p); }
    static void clear() { viewers.clear(); shows.clear(); }
}
