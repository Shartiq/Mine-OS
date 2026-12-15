package pixelpc;

import java.util.*;
import java.util.concurrent.*;
import java.io.IOException;
import net.fabricmc.fabric.api.event.lifecycle.v1.*;
import net.fabricmc.fabric.api.networking.v1.*;
import net.minecraft.world.level.storage.LevelResource;

// Catalogue and disk access are confined to a single worker per world.
final class TrackServer {
    private final ExecutorService io=Executors.newSingleThreadExecutor(Thread.ofPlatform().daemon().name("Minetify releases").factory());
    private final Map<UUID,Transfer> transfers=new HashMap<>();
    private TrackStore store;
    TrackServer(TrackStore store) { this.store=store; }

    private static TrackServer current;
    private static final class Transfer {
        UUID account;
        TrackStore.Song song;
        byte[] bytes;
        int pos;
        long expires;
    }
    static void register() {
        PayloadTypeRegistry.serverboundPlay().register(TrackPacket.TYPE,TrackPacket.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(TrackPacket.TYPE,TrackPacket.CODEC);
        ServerLifecycleEvents.SERVER_STARTED.register(server->{
            var hub=current=new TrackServer(null);
            var root=server.getWorldPath(LevelResource.ROOT).resolve("minetify-releases");
            hub.io.execute(()->{
                try { hub.store=new TrackStore(root); }
                catch (IOException e) { System.getLogger("Minetify").log(System.Logger.Level.ERROR,"Catalogue unavailable",e); }
            });
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server->{
            if (current!=null) current.io.shutdown();
            current=null;
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler,server)->{
            var hub=current;
            UUID id=handler.player.getUUID();
            if (hub!=null) hub.io.execute(()->hub.transfers.remove(id));
        });
        ServerPlayNetworking.registerGlobalReceiver(TrackPacket.TYPE,(packet,ctx)->{
            var hub=current;
            var player=ctx.player();
            UUID account=Minecord.desktopAccount(player);
            String author=Minecord.trackAuthor(player,packet.action().equals("part") || packet.action().equals("more"));
            if (hub==null || !ServerPlayNetworking.canSend(player,TrackPacket.TYPE)) return;
            if (account==null || author==null) {
                ServerPlayNetworking.send(player,new TrackPacket("error","",0));
                return;
            }
            UUID id=player.getUUID();
            var server=ctx.server();
            hub.io.execute(()->{
                var replies=new ArrayList<TrackPacket>();
                try { hub.handle(id,account,author,packet,replies); }
                catch (IOException | RuntimeException ex) {
                    hub.transfers.remove(id);
                    replies.clear();
                    replies.add(new TrackPacket("error","",0));
                }
                server.execute(()->{
                    if (current==hub && account.equals(Minecord.desktopAccount(player)))
                        for (var reply:replies) ServerPlayNetworking.send(player,reply);
                });
            });
        });
    }
    void handle(UUID id,UUID owner,String name,TrackPacket p,List<TrackPacket> out) throws IOException {
        long now=System.nanoTime();
        transfers.values().removeIf(t->now>t.expires);
        switch (p.action()) {
            case "list","remove" -> {
                transfers.remove(id);
                if (p.action().equals("remove")) store.remove(UUID.fromString(p.key()),owner);
                out.add(new TrackPacket("clear","",0));
                for (var song:store.list()) out.add(new TrackPacket("row",song.id()+"|"+song.author()+"|"+song.title(),
                    song.owner().equals(owner)?1:0));
                out.add(new TrackPacket("end","",0));
                return;
            }
            case "put","get" -> {
                transfers.remove(id);
                if (transfers.size()>=8) throw new IOException();
                var t=new Transfer();
                t.account=owner;
                if (p.action().equals("put")) {
                    t.song=new TrackStore.Song(UUID.randomUUID(),owner,name,p.key().strip(),p.offset());
                    if (!store.allowed(t.song)) throw new IOException();
                    t.bytes=new byte[p.offset()];
                } else t.bytes=store.load(UUID.fromString(p.key()));
                transfers.put(id,t);
            }
            case "part","more" -> {}
            default -> throw new IOException();
        }
        var t=transfers.get(id);
        if (t==null || !owner.equals(t.account)) throw new IOException();
        t.expires=now+30_000_000_000L;
        if (t.song!=null) {
            if (!p.action().equals("put")) {
                if (!p.action().equals("part") || p.offset()!=t.pos || p.data().length!=Math.min(TrackStore.CHUNK,t.bytes.length-t.pos))
                    throw new IOException();
                System.arraycopy(p.data(),0,t.bytes,t.pos,p.data().length);
                t.pos+=p.data().length;
            }
            if (t.pos==t.bytes.length) {
                transfers.remove(id);
                store.publish(t.song,t.bytes);
                out.add(new TrackPacket("saved","",0));
            } else out.add(new TrackPacket("next","",t.pos));
        } else {
            if (p.offset()!=t.pos || !(p.action().equals("get") || p.action().equals("more"))) throw new IOException();
            int end=Math.min(t.bytes.length,t.pos+TrackStore.CHUNK);
            out.add(new TrackPacket("audio",Integer.toString(t.bytes.length),t.pos,Arrays.copyOfRange(t.bytes,t.pos,end)));
            t.pos=end;
            if (end==t.bytes.length) transfers.remove(id);
        }
    }
}
