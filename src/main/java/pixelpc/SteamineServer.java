package pixelpc;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import pixelpc.steamine.Service;
import pixelpc.steamine.Wire;

// Network binding of the Steamine service. Requests are accepted only from players with an
// open workstation; the workstation decides the device used for game installations.
final class SteamineServer {
    private static Service service;
    private static ExecutorService slow;
    private static final Map<UUID,long[]> rate=new HashMap<>();
    private static final int PER_SECOND=30;

    private SteamineServer() {}

    static void register() {
        PayloadTypeRegistry.serverboundPlay().register(SteaminePacket.TYPE,SteaminePacket.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(SteaminePacket.TYPE,SteaminePacket.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(SteaminePacket.TYPE,(packet,ctx)->receive(ctx.player(),packet));
        ServerLifecycleEvents.SERVER_STARTED.register(server->{
            slow=Executors.newSingleThreadExecutor(r->{
                var t=new Thread(r,"Steamine accounts");
                t.setDaemon(true);
                return t;
            });
            service=new Service(server.getWorldPath(LevelResource.ROOT).resolve("steamine"),slow,server::execute);
            // Store credit follows the signed-in MineID. Only confirmed deposits debit MineBank.
            service.bank(new Service.Wallet() {
                public java.util.concurrent.CompletableFuture<Bimine.Funding> coinFund(
                        UUID id,int coin,long amount,long revision,long key) {
                    return Minecord.coinFund(id,coin,amount,revision,key);
                }
                public UUID account(UUID player) {
                    ServerPlayer p=server.getPlayerList().getPlayer(player);
                    return p==null?null:Minecord.desktopAccount(p);
                }
                public java.util.concurrent.CompletableFuture<Long> pay(UUID account,long delta) {
                    return Minecord.steamine(account,delta);
                }
                public java.util.concurrent.CompletableFuture<Service.Funding> fund(UUID account,long amount,long revision) {
                    return Minecord.fund(account,amount,revision).thenApply(result->{
                        if (result.status().equals("funded")) server.execute(()->Minecord.bankChanged(account,result.bank()));
                        return new Service.Funding(result.bank().balance(),result.credit(),result.revision(),result.status());
                    });
                }
            });
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server->{
            if (slow!=null) slow.shutdown();
            slow=null;
            service=null;
            rate.clear();
        });
        ServerPlayConnectionEvents.DISCONNECT.register((handler,server)->leave(handler.player));
    }

    // Called when the player disconnects or closes the workstation.
    static void leave(ServerPlayer player) {
        if (service!=null) service.leave(player.getUUID());
        rate.remove(player.getUUID());
    }

    private static boolean allow(ServerPlayer player) {
        long second=System.currentTimeMillis()/1000;
        long[] r=rate.computeIfAbsent(player.getUUID(),k->new long[2]);
        if (r[0]!=second) { r[0]=second; r[1]=0; }
        return ++r[1]<=PER_SECOND;
    }

    private static void receive(ServerPlayer player,SteaminePacket packet) {
        if (service==null || !allow(player)) return;
        UUID device=Minecord.desktopDevice(player);
        if (device==null) return;
        UUID id=player.getUUID();
        service.handle(new Service.Client() {
            public UUID player() { return id; }
            public UUID device() { return device; }
            public boolean supports(String id) { return Minecord.supportsGame(player,id); }
            public void send(String op,Wire.Msg msg) {
                String data=msg.encode();
                if (data.length()<=SteaminePacket.MAX && ServerPlayNetworking.canSend(player,SteaminePacket.TYPE))
                    ServerPlayNetworking.send(player,new SteaminePacket(op,data));
            }
        },packet.op(),Wire.Msg.decode(packet.data()));
    }
}
