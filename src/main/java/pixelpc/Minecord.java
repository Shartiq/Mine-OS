package pixelpc;

import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.ChatVisiblity;

public final class Minecord {
    public static final int LIMIT = 160, HISTORY = 32;
    private static final Map<ServerPlayer,AtmSession> terminals=new HashMap<>();
    private static final Map<ServerPlayer, Session> sessions = new HashMap<>();
    private static java.nio.file.Path profileDir;
    private static final Map<UUID,MineProfile> profiles=new HashMap<>();
    // Routing follows the last account opened in Minecord. Old messages keep their original author.
    private static final Map<UUID,UUID> current=new HashMap<>(), owners=new HashMap<>();
    private static MineIdStore identities;
    private static Rooms rooms=new Rooms();
    private static java.nio.file.Path directoryFile;
    private static final System.Logger LOG=System.getLogger("Minecord");
    private static final LinkedHashMap<String,ArrayDeque<Message>> history=new LinkedHashMap<>(32,0.75F,true);

    // Empty text subscribes to the room. Closing the desktop ends the session.
    public record Request(boolean close, String text) implements CustomPacketPayload {
        public static final Type<Request> TYPE = new Type<>(Identifier.fromNamespaceAndPath("pixelpc","room"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Request> CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, Request::close, ByteBufCodecs.stringUtf8(LIMIT), Request::text, Request::new);
        public Type<Request> type() { return TYPE; }
    }

    public record Message(UUID sender, String name, int station, String text) implements CustomPacketPayload {
        public static final Type<Message> TYPE = new Type<>(Identifier.fromNamespaceAndPath("pixelpc","message"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Message> CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, Message::sender, ByteBufCodecs.stringUtf8(32), Message::name,
            ByteBufCodecs.VAR_INT, Message::station, ByteBufCodecs.stringUtf8(LIMIT), Message::text, Message::new);
        public Type<Message> type() { return TYPE; }
    }

    private record Broadcast(Session pc,BlockPos speaker) {
        boolean valid(ServerPlayer p) {
            return p.level()==pc.level && p.isAlive() && !p.isRemoved() && p.mayBuild()
                && p.getChatVisibility()==ChatVisiblity.FULL
                && pc.level.hasChunkAt(pc.pos) && pc.level.hasChunkAt(speaker)
                && Hardware.usable(pc.level,pc.pos)
                && pc.level.getBlockState(speaker).getBlock() instanceof AccessoryBlock.Speaker;
        }
    }
    private static final Map<ServerPlayer,Broadcast> broadcasts=new HashMap<>();

    private static void output(ServerPlayer p,Session s,boolean enable) {
        broadcasts.remove(p);
        if (enable && s.phone==null) {
            for (var pos:BlockPos.withinManhattan(s.pos,3,2,3)) {
                if (pos.distSqr(s.pos)>9 || !s.level.hasChunkAt(pos)) continue;
                if (s.level.getBlockState(pos).getBlock() instanceof AccessoryBlock.Speaker) {
                    broadcasts.put(p,new Broadcast(s,pos.immutable()));
                    break;
                }
            }
        }
        reply(p,"speakers",broadcasts.containsKey(p)?"on":enable?"missing":"off","");
    }

    private static void music(ServerPlayer p,MusicFrame frame) {
        var stream=broadcasts.get(p);
        if (stream==null || frame.pcm().length!=MusicFrame.SIZE || !stream.pc.allow(true) || !stream.valid(p)) return;
        // Both identity and position are chosen by the server.
        var packet=new MusicFrame(p.getUUID(),stream.speaker,frame.pcm());
        for (var viewer:p.level().players()) {
            if (stream.speaker.closerToCenterThan(viewer.position(),MusicRange.RADIUS)
                    && ServerPlayNetworking.canSend(viewer,MusicFrame.TYPE)) ServerPlayNetworking.send(viewer,packet);
        }
    }

    private static final class Session {
        final ServerLevel level;
        final BlockPos pos;
        PhoneItem.Held phone;
        boolean joined,present,video,watching,pip;
        long nextFrame;
        boolean cameraReady() {
            return joined && present && (watching || pip && video) && !voice.isEmpty() && (phone!=null || Hardware.hasWebcam(level.getBlockState(pos)));
        }
        final Map<UUID,MineProfile> known=new HashMap<>();
        String room="", voice="";
        int frames, commands;
        long window=-1;
        UUID peer;

        boolean allow(boolean audio) {
            long second=level.getGameTime()/20;
            if (second!=window) { frames=commands=0; window=second; }
            return audio ? ++frames<=25 : ++commands<=24;
        }
        int trackRequests;
        long lastTrack=-1;
        int trackStarts;
        long nextPost, nextProfile;

        final UUID token=UUID.randomUUID();
        final UUID local,device;
        boolean guest;
        Drive disk;
        boolean readingDisk;
        PcSpecs hardware;
        DriveBay machine;
        String diskAddress;
        int load;
        TowerCooling.Load components=TowerCooling.Load.IDLE;
        long testUntil;
        long sampledAt=-100;
        Medium.Disk mounted;
        Drive mediaWriter;
        Drive cloud;
        boolean cloudWriter;
        boolean hasMedia() { return mounted!=null && mounted.equals(DriveBay.find(level,pos)); }
        long diskWindow=-1;
        int diskWrites;
        UUID account;
        String login="";
        boolean pending,libraryPending,bankPending;

        Session(ServerPlayer user, BlockPos pos, UUID account,UUID device) {
            this.device=device;
            this.local=account;
            level = user.level();
            this.pos = pos.immutable();
        }

        boolean active(ServerPlayer user) {
            if (phone!=null) return user.level()==level && user.isAlive() && !user.isRemoved()
                && !user.isSpectator() && phone.active(user);
            if (user.level()!=level || !user.isAlive() || user.isRemoved() || !user.mayBuild()
                    || !user.isWithinBlockInteractionRange(pos,1.0)) return false;
            var state = level.getBlockState(pos);
            return Hardware.usable(level,pos) && (!ComputerBlock.laptop(state) && (machine==null || machine.address()==null)
                || level.getBlockEntity(pos)==machine);
        }
    }

    private static ServerSettings settings;
    private static void notifyCredit(java.util.UUID id,GameLibrary wallet) {
        sessions.forEach((other,remote)->{
            if (id.equals(remote.account) && remote.active(other)) {
                reply(other,"bankBalance",remote.token.toString(),wallet.encode());
                reply(other,"bankChanged",remote.token.toString(),"");
            }
        });
    }

    private static int giveEmers(net.minecraft.commands.CommandSourceStack source,String name,String input) {
        long amount=MineBank.grantAmount(input);
        if (amount==0 || identities==null) {
            source.sendFailure(net.minecraft.network.chat.Component.literal(
                amount==0?"Use a positive amount such as 500 or 12.50.":"MineBank unavailable."));
            return 0;
        }
        var server=source.getServer();
        identities.grantEmers(name,amount).whenComplete((grant,error)->server.execute(()->{
            if (error!=null) {
                LOG.log(System.Logger.Level.WARNING,"MineBank grant failed",error);
                source.sendFailure(net.minecraft.network.chat.Component.literal("MineBank write failed."));
            } else if (grant==null) {
                source.sendFailure(net.minecraft.network.chat.Component.literal("Unknown MineID: "+name));
            } else if (grant.wallet()==null) {
                source.sendFailure(net.minecraft.network.chat.Component.literal("MineBank balance limit exceeded."));
            } else {
                notifyCredit(grant.id(),grant.wallet());
                String message="Granted "+java.math.BigDecimal.valueOf(amount,2)+" EMR to "+grant.name();
                source.sendSuccess(()->net.minecraft.network.chat.Component.literal(message),true);
            }
        }));
        return 1;
    }

    private static int applySettings(net.minecraft.commands.CommandSourceStack source,String key,boolean value) {
        try {
            if (key==null) settings.load();
            else settings.set(key,value);
        } catch (java.io.IOException | IllegalArgumentException bad) {
            LOG.log(System.Logger.Level.WARNING,"Mine-OS settings unchanged",bad);
            source.sendFailure(net.minecraft.network.chat.Component.literal("Check mine-os.properties and the server log. Settings unchanged."));
            return 0;
        }
        if (!settings.allows("speakers")) {
            for (var p:java.util.List.copyOf(broadcasts.keySet())) {
                broadcasts.remove(p);
                reply(p,"speakers","off","");
            }
        }
        sessions.forEach((p,s)->{
            if (!settings.allows("voice") || !settings.allows("camera")) stopVideo(p,s);
            if (!settings.allows("voice") && !s.voice.isEmpty()) {
                s.voice="";
                reply(p,"voice","","");
            }
        });
        source.sendSuccess(()->net.minecraft.network.chat.Component.literal(settings.status()),true);
        return 1;
    }

    static void register() {
        net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback.EVENT.register((dispatcher,context,selection)->{
            var root=net.minecraft.commands.Commands.literal("mineos")
                .requires(net.minecraft.commands.Commands.hasPermission(net.minecraft.commands.Commands.LEVEL_ADMINS))
                .executes(ctx->{
                    ctx.getSource().sendSuccess(()->net.minecraft.network.chat.Component.literal(settings.status()),false);
                    return 1;
                }).then(net.minecraft.commands.Commands.literal("reload").executes(ctx->applySettings(ctx.getSource(),null,false)));
            for (String key:ServerSettings.KEYS) {
                root.then(net.minecraft.commands.Commands.literal(key).then(net.minecraft.commands.Commands.argument("enabled",
                    com.mojang.brigadier.arguments.BoolArgumentType.bool()).executes(ctx->applySettings(ctx.getSource(),key,
                        com.mojang.brigadier.arguments.BoolArgumentType.getBool(ctx,"enabled")))));
            }
            root.then(net.minecraft.commands.Commands.literal("give")
                .then(net.minecraft.commands.Commands.argument("mineid",com.mojang.brigadier.arguments.StringArgumentType.word())
                    .then(net.minecraft.commands.Commands.argument("amount",com.mojang.brigadier.arguments.StringArgumentType.word())
                        .executes(ctx->giveEmers(ctx.getSource(),ctx.getArgument("mineid",String.class),
                            ctx.getArgument("amount",String.class))))));
            dispatcher.register(root);
        });
        PayloadTypeRegistry.clientboundPlay().register(DiskPacket.TYPE,DiskPacket.CLIENTBOUND);
        PayloadTypeRegistry.serverboundPlay().register(DiskPacket.TYPE,DiskPacket.SERVERBOUND);
        ServerPlayNetworking.registerGlobalReceiver(DiskPacket.TYPE,(packet,ctx)->diskWrite(ctx.player(),packet));
        PayloadTypeRegistry.serverboundPlay().register(MineIdRequest.TYPE,MineIdRequest.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(MineIdRequest.TYPE,(packet,ctx)->login(ctx.player(),packet));
        PayloadTypeRegistry.serverboundPlay().register(Request.TYPE, Request.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Message.TYPE, Message.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Request.TYPE, (packet, ctx) -> receive(ctx.player(),packet));
        PayloadTypeRegistry.serverboundPlay().register(Control.TYPE,Control.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Control.TYPE,Control.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(MusicFrame.TYPE,MusicFrame.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(MusicFrame.TYPE,MusicFrame.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(MusicFrame.TYPE,(packet,ctx)->music(ctx.player(),packet));
        PayloadTypeRegistry.serverboundPlay().register(VideoFrame.TYPE,VideoFrame.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(VideoFrame.TYPE,VideoFrame.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(VideoFrame.TYPE,(packet,ctx)->video(ctx.player(),packet));
        PayloadTypeRegistry.serverboundPlay().register(Voice.TYPE,Voice.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(Voice.TYPE,Voice.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Control.TYPE,(packet,ctx) -> control(ctx.player(),packet));
        ServerPlayNetworking.registerGlobalReceiver(Voice.TYPE,(packet,ctx) -> voice(ctx.player(),packet));
        ServerPlayConnectionEvents.JOIN.register((handler,sender,server)->announce(current.getOrDefault(handler.player.getUUID(),handler.player.getUUID())));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> { LiveTv.disconnect(handler.player); close(handler.player); broadcasts.remove(handler.player); });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            LiveTv.tick();
            if (server.getTickCount()%5==0) Workshop.pulse();
            if (identities!=null && server.getTickCount()%10==0)
                identities.pokerTick().exceptionally(error->{
                    LOG.log(System.Logger.Level.WARNING,"Poker table update failed",error);
                    return null;
                });
            if (identities!=null && server.getTickCount()%1200==0)
                identities.advanceMarket().exceptionally(error->{
                    LOG.log(System.Logger.Level.WARNING,"Bimine market update failed",error);
                    return null;
                });
            for (var entry:sessions.entrySet()) {
                var s=entry.getValue();
                if (s.video && (!chat(entry.getKey(),s) || !s.cameraReady())) stopVideo(entry.getKey(),s);
            }
            if (server.getTickCount()%20==0) {
                updateLaptops();
                terminals.values().removeIf(atm->!atm.active());
                for (var p:java.util.List.copyOf(broadcasts.keySet()))
                    if (!broadcasts.get(p).valid(p)) {
                        broadcasts.remove(p);
                        reply(p,"speakers","lost","");
                    }
                for (var player:java.util.List.copyOf(sessions.keySet())) {
                    var session=sessions.get(player);
                    if (!session.active(player)) close(player);
                    else if (session.mounted!=null && !session.hasMedia()) detach(player,session);
                }
            }
        });
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            settings=new ServerSettings(server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT));
            try { settings.load(); }
            catch (java.io.IOException | IllegalArgumentException ex) {
                LOG.log(System.Logger.Level.ERROR,"Check mine-os.properties. Optional services disabled until /mineos reload.",ex);
            }
            profileDir=server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).resolve("minecord-profiles");
            identities=new MineIdStore(profileDir.resolveSibling("mineid"));
            var path=server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).resolve("minecord-rooms.txt");
            try {
                rooms=Rooms.load(path);
                directoryFile=path;
            } catch (java.io.IOException | IllegalArgumentException e) {
                LOG.log(System.Logger.Level.WARNING,"Could not load Minecord communities. Preserving the original file.",e);
            }
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            if (identities!=null) identities.close();
            identities=null;
            profiles.clear();
            current.clear();
            owners.clear();
            profileDir=null;
            directoryFile=null;
            rooms=new Rooms();
            LiveTv.clear();
            sessions.clear();
            terminals.clear();
            broadcasts.clear();
            history.clear();
        });
    }

    static void openAtm(ServerPlayer user,BlockPos pos) {
        if (!ServerPlayNetworking.canSend(user,Control.TYPE)) return;
        close(user);
        var atm=new AtmSession(user,pos);
        terminals.put(user,atm);
        atm.open();
    }

    static void open(ServerPlayer user, BlockPos pos,boolean coldBoot) {
        open(user,pos,coldBoot,null);
    }

    static void openPhone(ServerPlayer user,PhoneItem.Held phone) {
        if (phone.active(user) && ServerPlayNetworking.canSend(user,Control.TYPE))
            open(user,user.blockPosition(),true,null,phone);
    }

    private static void open(ServerPlayer user, BlockPos pos,boolean coldBoot,UUID locked) {
        open(user,pos,coldBoot,locked,null);
    }

    private static void open(ServerPlayer user, BlockPos pos,boolean coldBoot,UUID locked,PhoneItem.Held phone) {
        if (phone!=null && !phone.active(user)) { close(user); return; }
        close(user);
        try {
            var bay=phone==null?DriveBay.resolve(user.level(),pos):null;
            String address=phone!=null?"phone/"+user.getUUID()+"/"+phone.serial():bay!=null && bay.address()!=null?bay.address():user.level().dimension()+"/"+pos.asLong();
            var login=Workstation.resolve(profileDir,user.getUUID(),address);
            var session=new Session(user,pos,login.account(),login.device());
            sessions.put(user,session);
            session.phone=phone;
            session.hardware=phone==null?DriveBay.specs(user.level(),pos):phone.model().specs;
            session.machine=bay;
            boolean tower=bay!=null && bay.getBlockState().getBlock() instanceof Hardware.Tower;
            if (tower && bay.cooling.post) {
                coldBoot=true;
                bay.cooling.post=false;
            }
            session.diskAddress=address;
            if (phone!=null) reply(user,"phoneOpen",session.token.toString(),
                phone.model().name()+" "+phone.hand().name()+" "+phone.serial()+" "+login.device());
            else ServerPlayNetworking.send(user,new OpenComputer(pos.immutable(),coldBoot,login.device(),session.token,session.hardware.pack()));
            if (tower) {
                if (coldBoot) reply(user,"postBoard",session.token.toString(),Integer.toString(bay.rig.boardTier()));
                bay.cooling.updateWear(session.level.getGameTime());
                reply(user,"rgb",session.token.toString(),Integer.toString(bay.rgb()));
                reply(user,"sensors",session.token.toString(),bay.cooling.wire(bay.rig.fanMask(),0,bay.rig.dryCooler()));
                session.level.scheduleTick(bay.getBlockPos(),bay.getBlockState().getBlock(),20);
            }
            if (bay!=null && bay.model()!=null)
                reply(user,"temperature",session.token.toString(),Integer.toString(bay.heat.degrees()));
            var server=session.level.getServer();
            identities.saved(user.getUUID(),login.device(),locked).thenAccept(list->server.execute(()->{
                if (sessions.get(user)!=session || session.account!=null) return;
                for (var saved:list) reply(user,"idSaved",session.token.toString(),
                    saved.name()+"|"+saved.avatar()+"|"+(saved.remembered()?"saved":"locked"));
            }));
        } catch (java.io.IOException | IllegalArgumentException e) {
            LOG.log(System.Logger.Level.WARNING,"Could not open workstation",e);
            user.sendSystemMessage(net.minecraft.network.chat.Component.translatable("gui.pixelpc.error"),true);
        }
    }

    private static void login(ServerPlayer player,MineIdRequest request) {
        var atm=terminals.get(player);
        if (atm!=null && atm.token.equals(request.session())) {
            if (request.action().equals("close")) terminals.remove(player);
            else atm.login(request,identities,()->terminals.get(player)==atm);
            return;
        }
        var s=sessions.get(player);
        if (s==null || !s.token.equals(request.session())) return;
        if (request.action().equals("close")) { close(player); return; }
        if (!s.active(player)) return;
        String action=request.action();
        boolean managing=s.account!=null;
        if (managing && (action.equals("switch") || action.equals("lock"))) {
            open(player,s.pos,false,action.equals("lock")?s.account:null,s.phone);
            return;
        }
        String channel=managing?"idProfile":"mineid";
        if (s.pending || !s.allow(false)) { reply(player,channel,s.token.toString(),"wait"); return; }
        if (!managing && (action.equals("local") || action.equals("guest"))) {
            if (!settings.allows(action)) { reply(player,channel,s.token.toString(),"disabled"); return; }
            s.guest=action.equals("guest");
            unlock(player,s,s.guest?UUID.randomUUID():s.local,s.guest?"-":"");
            return;
        }
        if (managing && (s.guest || s.login.isEmpty())) return;
        var server=s.level.getServer();
        s.pending=true;
        String label=s.phone!=null?s.phone.model().title:"PC-"+station(s.pos)+"  "+s.pos.toShortString();
        identities.request(player.getUUID(),s.account,s.device,label,action,request.name(),request.pin(),request.value())
            .whenComplete((result,error)->server.execute(()->{
                if (sessions.get(player)!=s || !s.active(player)) return;
                s.pending=false;
                if (error!=null || result.account()==null) {
                    reply(player,channel,s.token.toString(),error==null?result.status():"storage");
                    return;
                }
                if (managing && action.equals("revoke")) {
                    for (var entry:java.util.List.copyOf(sessions.entrySet())) {
                        var remote=entry.getValue();
                        if (remote!=s && result.account().equals(remote.account)
                                && remote.device.toString().equals(request.value()))
                            open(entry.getKey(),remote.pos,false,null,remote.phone);
                    }
                }
                if (!managing) unlock(player,s,result.account(),result.name());
                s.login=result.name();
                var data=new StringBuilder("ok|").append(result.name()).append('|').append(result.avatar());
                result.devices().forEach((key,title)->data.append('|').append(key).append(':').append(title));
                reply(player,"idProfile",s.token.toString(),data.toString());
            }));
    }

    private static void unlock(ServerPlayer player,Session s,UUID account,String name) {
        s.account=account;
        s.login=name;
        reply(player,"mineid",s.token.toString(),"ok|"+account+"|"+name);
        if (!s.guest && !name.isEmpty()) {
            library(player,s,false);
            bank(player,s,"sync");
        }
        if (!s.guest && ServerPlayNetworking.canSend(player,DiskPacket.TYPE)) {
            diskOpen(player,s);
            mount(player,s);
        }
    }

    private static void library(ServerPlayer player,Session s,boolean claim) {
        if (s.libraryPending || s.guest || s.login.isEmpty()) return;
        s.libraryPending=true;
        var server=s.level.getServer();
        identities.library(s.account,claim).whenComplete((state,error)->server.execute(()->{
            if (sessions.get(player)!=s || !s.active(player)) return;
            s.libraryPending=false;
            if (error!=null) LOG.log(System.Logger.Level.WARNING,"Cannot access MineID library",error);
            reply(player,"library",s.token.toString(),error==null?state.encode():"error");
        }));
    }

    private static void bank(ServerPlayer player,Session s,String request) {
        boolean exchange=request.startsWith("bi:");
        if (s.bankPending || s.login.isEmpty() || request.length()>256) {
            if (exchange) reply(player,"bimine",s.token.toString(),"busy");
            return;
        }
        s.bankPending=true;
        var server=s.level.getServer();
        identities.banking(player.getUUID(),s.account,request).whenComplete((result,error)->server.execute(()->{
            if (error==null && result.recipient()!=null) {
                notifyCredit(result.recipient(),result.credited());
            }
            if (sessions.get(player)!=s || !s.active(player)) return;
            s.bankPending=false;
            if (error!=null) LOG.log(System.Logger.Level.WARNING,"MineBank unavailable",error);
            if (exchange) {
                if (error==null && result.message().startsWith("ok ")) {
                    reply(player,"bankBalance",s.token.toString(),result.wallet().encode());
                    reply(player,"bankRefresh",s.token.toString(),"");
                }
                reply(player,"bimine",s.token.toString(),error==null?result.message():"error");
                return;
            }
            if (error==null) {
                reply(player,"bankBalance",s.token.toString(),result.wallet().encode());
                if (ServerPlayNetworking.canSend(player,DiskPacket.TYPE)) cloudOpen(player,s,result.plan());
            }
            reply(player,"bank",s.token.toString(),error==null?result.message():"error");
        }));
    }

    // MineID and the paid plan both come from the authenticated bank session.
    private static void cloudOpen(ServerPlayer player,Session s,CloudPlan plan) {
        if (s.guest || s.login.isEmpty() || s.account==null) return;
        try {
            var existing=sessions.values().stream()
                .filter(o->o.cloud!=null && s.account.equals(o.account)).findFirst();
            Drive cloud=existing.isPresent()?existing.get().cloud:Drive.cloud(profileDir.getParent(),s.account,plan);
            cloud.load();
            if (cloud.failed()) throw new java.io.IOException("Unreadable MineCloud");
            if (cloud.plan().capacity<plan.capacity) {
                cloud.upgrade(plan);
                sessions.forEach((viewer,o)->{
                    if (o.cloud==cloud && o.active(viewer))
                        ServerPlayNetworking.send(viewer,new DiskPacket(o.token,"plan"+plan.ordinal()));
                });
            }
            if (s.cloud!=null) return;
            boolean writer=sessions.values().stream().noneMatch(o->o.cloud==cloud && o.cloudWriter);
            String action=(writer?"cloud":"rcloud")+cloud.plan().ordinal();
            ServerPlayNetworking.send(player,new DiskPacket(s.token,action,cloud.snapshot()));
            s.cloud=cloud;
            s.cloudWriter=writer;
        } catch (java.io.IOException bad) {
            ServerPlayNetworking.send(player,new DiskPacket(s.token,"cerror"));
        }
    }

    private static void diskOpen(ServerPlayer player,Session s) {
        var existing=sessions.values().stream().filter(other->other.disk!=null && other.diskAddress.equals(s.diskAddress)).findFirst();
        try {
            Drive disk;
            if (existing.isPresent()) disk=existing.get().disk;
            else {
                String address=s.diskAddress;
                var id=UUID.nameUUIDFromBytes(address.getBytes(java.nio.charset.StandardCharsets.UTF_8));
                disk=Drive.server(profileDir.resolveSibling("mine-os-files").resolve(id+".vfs"));
                disk.load();
                if (!disk.failed()) s.disk=disk;
            }
            if (disk.failed()) {
                ServerPlayNetworking.send(player,new DiskPacket(s.token,"error"));
                return;
            }
            ServerPlayNetworking.send(player,new DiskPacket(s.token,s.disk==null?"readonly":"open",disk.snapshot()));
            s.readingDisk=existing.isPresent();
        } catch (java.io.IOException ex) {
            s.disk=null;
            ServerPlayNetworking.send(player,new DiskPacket(s.token,"error"));
        }
    }

    private static void detach(ServerPlayer player,Session session) {
        session.mounted=null;
        session.mediaWriter=null;
        ServerPlayNetworking.send(player,new DiskPacket(session.token,"removed"));
    }

    private static void mount(ServerPlayer player,Session s) {
        if (s.phone!=null) return;
        var disk=DriveBay.find(s.level,s.pos);
        if (disk==null) return;
        var owner=sessions.values().stream().filter(other->other.mediaWriter!=null
            && disk.equals(other.mounted) && other.hasMedia()).findFirst();
        try {
            var volume=owner.isPresent()?owner.get().mediaWriter:Drive.mounted(profileDir.getParent(),disk);
            volume.load();
            if (volume.failed()) throw new java.io.IOException("Unreadable drive");
            String action=(owner.isPresent()?"r":"")+disk.model().name();
            ServerPlayNetworking.send(player,new DiskPacket(s.token,action,volume.snapshot()));
            s.mounted=disk;
            if (owner.isEmpty()) s.mediaWriter=volume;
        } catch (java.io.IOException ex) {
            ServerPlayNetworking.send(player,new DiskPacket(s.token,"merror"));
        }
    }

    private static void diskWrite(ServerPlayer player,DiskPacket packet) {
        var s=sessions.get(player);
        if (s==null || s.guest || s.account==null || !s.token.equals(packet.session()) || !s.active(player)) return;
        boolean media=packet.action().equals("mwrite");
        boolean cloud=packet.action().equals("cwrite");
        if (cloud && !s.cloudWriter || !cloud && !media && !packet.action().equals("write")) return;
        var target=cloud?s.cloud:media?s.mediaWriter:s.disk;
        if (target==null) return;
        if (media && !s.hasMedia()) { detach(player,s); return; }
        long window=s.level.getGameTime()/20;
        if (s.diskWindow!=window) { s.diskWindow=window; s.diskWrites=0; }
        if (++s.diskWrites>24 || !target.apply(packet.data())) {
            if (cloud) { s.cloudWriter=false; s.cloud=null; }
            else if (media) { s.mediaWriter=null; s.mounted=null; }
            else s.disk=null;
            ServerPlayNetworking.send(player,new DiskPacket(s.token,cloud?"cerror":media?"merror":"error"));
            return;
        }
        ServerPlayNetworking.send(player,new DiskPacket(s.token,cloud?"cok":media?"mok":"ok"));
        sessions.forEach((viewer,other)->{
            if (other==s || other.guest || other.account==null) return;
            boolean subscribed=cloud?other.cloud==target && s.account.equals(other.account)
                :media?s.mounted.equals(other.mounted) && other.mediaWriter==null && other.hasMedia()
                :other.readingDisk && other.diskAddress.equals(s.diskAddress);
            if (subscribed && other.active(viewer))
                ServerPlayNetworking.send(viewer,new DiskPacket(other.token,cloud?"cchange":media?"mchange":"change",packet.data()));
        });
    }

    // Device of the player's open workstation, for other services. Null without a usable
    // signed-in (non-guest) desktop.
    // MineID signed in on the player's open workstation, for Steamine payments.
    static String trackAuthor(ServerPlayer player,boolean chunk) {
        var s=sessions.get(player);
        if (s==null) return null;
        long now=s.level.getGameTime();
        if (now/20!=s.lastTrack/20) s.trackStarts=0;
        if (!chunk && ++s.trackStarts>8) return null;
        if (now!=s.lastTrack) s.trackRequests=0;
        if (++s.trackRequests>3) return null;
        s.lastTrack=now;
        return s.login;
    }

    static UUID desktopAccount(ServerPlayer player) {
        var s=sessions.get(player);
        return s!=null && !s.guest && s.account!=null && !s.login.isEmpty() && s.active(player)?s.account:null;
    }

    // Steamine charges or pays a MineID wallet; open MineBank windows of that account refresh.
    static java.util.concurrent.CompletableFuture<MineBank.Funding> fund(UUID account,long amount,long revision) {
        return identities.fund(account,amount,revision);
    }

    static java.util.concurrent.CompletableFuture<Bimine.Funding> coinFund(UUID id,int coin,long amount,long seq,long key) {
        return identities.coinFund(id,coin,amount,seq,key);
    }

    static java.util.concurrent.CompletableFuture<Long> steamine(UUID account,long delta) {
        if (identities==null) return java.util.concurrent.CompletableFuture.failedFuture(new IllegalStateException("No MineID"));
        return identities.steamine(account,delta);
    }

    static void bankChanged(UUID account,GameLibrary wallet) {
        sessions.forEach((player,s)->{
            if (account.equals(s.account) && s.active(player)) reply(player,"bankBalance",s.token.toString(),wallet.encode());
        });
    }

    public static UUID desktopDevice(ServerPlayer player) {
        var s=sessions.get(player);
        return s!=null && !s.guest && s.account!=null && s.active(player)?s.device:null;
    }

    public static int station(BlockPos pos) {
        return Math.floorMod(pos.hashCode(),9000)+1000;
    }

    public static String clean(String input) {
        return input.replaceAll("[\\p{Cc}\\p{Cf}§\\p{Zl}\\p{Zp}]", "").strip();
    }

    private static boolean towerSession(ServerPlayer p,Session s) {
        return s!=null && s.machine!=null && s.machine.getBlockState().getBlock() instanceof Hardware.Tower
            && s.active(p) && DriveBay.resolve(s.level,s.pos)==s.machine;
    }

    // A tower owns its clock. Multiple screens contribute peak loads, never duplicate heat.
    static boolean updateTower(DriveBay bay) {
        var level=bay.getLevel();
        long now=level.getGameTime();
        var load=TowerCooling.Load.IDLE;
        int seconds=0;
        var viewers=new java.util.ArrayList<ServerPlayer>();
        for (var entry:sessions.entrySet()) {
            var s=entry.getValue();
            if (s.machine!=bay || !towerSession(entry.getKey(),s)) continue;
            viewers.add(entry.getKey());
            if (now-s.sampledAt<=45) load=load.max(s.components);
            if (s.testUntil>now) seconds=Math.max(seconds,(int)Math.ceilDiv(s.testUntil-now,20));
        }
        var cooling=bay.cooling;
        int mask=bay.rig.fanMask();
        var activeLoad=seconds>0?TowerCooling.Load.FULL:load;
        if (bay.rig.demand(activeLoad.cpu(),activeLoad.gpu())>bay.rig.watts()) {
            for (var player:viewers) Workshop.report(player,"P07",bay.rig);
            ComputerBlock.setPower(level,bay.getBlockPos(),false);
            return false;
        }
        cooling.sample(bay.specs(),mask,seconds>0?TowerCooling.Load.FULL:load,now,bay.rig.coverage(),bay.rig.chassis(),bay.rig.reversed(),bay.rig.cables());
        bay.syncFans();
        bay.setChanged();
        if (cooling.locked()) ComputerBlock.setPower(level,bay.getBlockPos(),false);
        for (var player:viewers) {
            if (cooling.locked()) player.sendSystemMessage(net.minecraft.network.chat.Component.translatable("gui.pixelpc.bios.trip"),false);
            else reply(player,"sensors",sessions.get(player).token.toString(),cooling.wire(mask,seconds,bay.rig.dryCooler()));
        }
        return !cooling.locked() && (!viewers.isEmpty() || cooling.peak()>40);
    }

    // One thermal step per physical laptop, regardless of the number of viewers.
    private static void updateLaptops() {
        var loads=new HashMap<DriveBay,Integer>();
        sessions.forEach((player,s)->{
            if (s.machine==null || s.machine.model()==null || !s.active(player)) return;
            int load=s.level.getGameTime()-s.sampledAt<=45?s.load:0;
            loads.merge(s.machine,load,Math::max);
        });
        if (loads.isEmpty()) return;
        loads.forEach((bay,load)->{
            var level=bay.getLevel();
            bay.heat.sample(bay.model(),load,level.getGameTime());
            bay.setChanged();
            if (bay.heat.locked())
                ComputerBlock.setPower(level,bay.getBlockPos(),false);
        });
        sessions.forEach((player,s)->{
            if (s.machine==null || !loads.containsKey(s.machine)) return;
            if (s.machine.heat.locked()) {
                player.sendSystemMessage(net.minecraft.network.chat.Component.translatable("gui.pixelpc.minebook.trip"),false);
            } else reply(player,"temperature",s.token.toString(),Integer.toString(s.machine.heat.degrees()));
        });
    }

    private static void preview(Session s,int view) {
        if (s.phone!=null || !s.level.hasChunkAt(s.pos)) return;
        var state=s.level.getBlockState(s.pos);
        if (Hardware.monitor(state) && Hardware.usable(state) && state.getValue(Hardware.VIEW)!=view)
            s.level.setBlock(s.pos,state.setValue(Hardware.VIEW,view),2);
    }

    private static void close(ServerPlayer user) {
        terminals.remove(user);
        var s=sessions.remove(user);
        if (s==null) return;
        SteamineServer.leave(user);
        stopVideo(user,s);
        if (s.present) announce(s.account);
        if (sessions.values().stream().noneMatch(other -> other.level==s.level && other.pos.equals(s.pos))) preview(s,0);
        if (!s.voice.isEmpty()) roster();
    }

    private static boolean chat(ServerPlayer user,Session s) {
        return s!=null && !s.guest && s.account!=null && s.active(user) && user.getChatVisibility()==ChatVisiblity.FULL
            && ServerPlayNetworking.canSend(user,Control.TYPE);
    }

    private static void reply(ServerPlayer p,String action,String target,String value) {
        ServerPlayNetworking.send(p,new Control(action,target,value));
    }

    private static void directory(ServerPlayer p) {
        StringBuilder out=new StringBuilder();
        for (var g:rooms.all()) {
            out.append(g.id()).append('|').append(g.name()).append('|').append(sessions.get(p).account.equals(g.owner())?1:0);
            for (var c:g.channels()) out.append('|').append(c.id()).append(c.voice()?':':'#').append(c.name());
            out.append(';');
        }
        reply(p,"directory","",out.toString());
    }

    private static void roster() {
        sessions.forEach((p,s) -> {
            if (!s.voice.isEmpty() && chat(p,s)) {
                var names=sessions.entrySet().stream().filter(e->e.getValue().voice.equals(s.voice))
                    .map(e->profile(e.getValue().account).display(e.getKey().getGameProfile().name())).limit(32).toList();
                reply(p,"roster",s.voice,String.join(", ",names));
            }
        });
    }

    private static MineProfile profile(UUID id) {
        return profiles.computeIfAbsent(id,key->{
            try { return MineProfile.load(profileDir,key); }
            catch (java.io.IOException | IllegalArgumentException e) {
                LOG.log(System.Logger.Level.WARNING,"Cannot load Minecord profile "+key,e);
                return MineProfile.DEFAULT;
            }
        });
    }

    private static void sendProfile(ServerPlayer viewer,UUID id) {
        var session=sessions.get(viewer);
        if (session==null) return;
        UUID owner=owners.getOrDefault(id,id);
        var player=viewer.level().getServer().getPlayerList().getPlayer(owner);
        var source=sessions.get(player);
        if (!session.known.containsKey(id)) reply(viewer,"owner",id.toString(),owner.toString());
        boolean active=source!=null && id.equals(source.account) && source.present;
        var value=profile(id).forViewer(session.account.equals(id) || active);
        if (!value.equals(session.known.put(id,value))) reply(viewer,"profile",id.toString(),value.encode());
    }

    private static void contact(ServerPlayer viewer,UUID owner) {
        UUID id=current.getOrDefault(owner,owner);
        reply(viewer,"account",owner.toString(),id.toString());
        sendProfile(viewer,id);
    }

    private static void announce(UUID id) {
        sessions.forEach((viewer,target)->{
            if (target.joined && chat(viewer,target)) sendProfile(viewer,id);
        });
    }

    private static void updateProfile(ServerPlayer player,Session session,String data) {
        long now=session.level.getGameTime();
        if (now<session.nextProfile || data.length()>MineProfile.MAX_WIRE) {
            reply(player,"profileError","","");
            return;
        }
        session.nextProfile=now+20;
        UUID id=session.account;
        try {
            var value=MineProfile.decode(data);
            value.save(profileDir,id);
            profiles.put(id,value);
        } catch (java.io.IOException | IllegalArgumentException e) {
            reply(player,"profileError","","");
            return;
        }
        announce(id);
        if (!session.voice.isEmpty()) roster();
        reply(player,"profileSaved","","");
    }

    private static void select(ServerPlayer p,Session s,String key,UUID peer,String display) {
        s.room=key;
        s.peer=peer;
        var lines=history.get(key);
        reply(p,"selected",display,Integer.toString(lines==null?0:lines.size()));
        if (lines!=null) {
            lines.stream().map(Message::sender).distinct().forEach(id->sendProfile(p,id));
            for (var line:lines) ServerPlayNetworking.send(p,line);
        }
    }

    static boolean supportsGame(ServerPlayer user,String id) {
        var s=sessions.get(user);
        if (s==null || s.guest || s.account==null || !s.active(user)) return false;
        var needs=Edition.software(id);
        return needs.supports(s.hardware) && (s.phone!=null || needs.supports(DriveBay.specs(s.level,s.pos)));
    }

    private static void installSystem(ServerPlayer user,Session s,String name) {
        if (s.phone!=null) return;
        var target=Edition.parse(name);
        var bay=DriveBay.resolve(s.level,s.pos);
        var current=DriveBay.specs(s.level,s.pos);
        if (target==null || !target.needs.supports(current) || !current.equals(s.hardware) || bay!=s.machine) {
            reply(user,"osError",s.token.toString(),"changed");
            return;
        }
        for (var entry:sessions.entrySet()) {
            var other=entry.getValue();
            if (other==s || other.phone!=null || other.level!=s.level || !other.active(entry.getKey())) continue;
            if (other.pos.equals(s.pos) || bay!=null && DriveBay.resolve(other.level,other.pos)==bay) {
                reply(user,"osError",s.token.toString(),"busy");
                return;
            }
        }
        // Pre-drive saves may have no block entity until the first upgrade.
        if (bay==null) {
            BlockPos location=s.pos;
            if (!(s.level.getBlockState(location).getBlock() instanceof ComputerBlock)
                    || s.level.getBlockEntity(location)!=null) {
                reply(user,"osError",s.token.toString(),"changed");
                return;
            }
            bay=new DriveBay(location,s.level.getBlockState(location));
            s.level.setBlockEntity(bay);
        }
        if (!bay.installSystem(target)) { reply(user,"osError",s.token.toString(),"changed"); return; }
        open(user,s.pos,true);
    }

    private static void control(ServerPlayer p,Control cmd) {
        if (cmd.action().equals("tvReport")) { TvReports.request(p,cmd.target()); return; }
        if (cmd.action().equals("tvRemote")) { TvRemote.command(p,cmd); return; }
        if (cmd.action().equals("tvLeave")) { LiveTv.leave(p,cmd.target()); return; }
        if (cmd.action().equals("tvStop")) { LiveTv.stop(p); return; }
        if (cmd.action().equals("atmSell")) {
            var atm=terminals.get(p);
            if (atm!=null) atm.sell(cmd,identities,settings.allows("purchases"));
            return;
        }
        var s=sessions.get(p);
        if (cmd.action().equals("pcLoad") || cmd.action().equals("cooling")) {
            if (s==null || !s.token.toString().equals(cmd.target()) || !s.allow(false) || !towerSession(p,s)) return;
            long now=s.level.getGameTime();
            if (cmd.action().equals("pcLoad")) {
                if (now-s.sampledAt<10) return;
                try { s.components=TowerCooling.Load.read(cmd.value()); }
                catch (IllegalArgumentException ignored) { return; }
                s.sampledAt=now;
            } else {
                String value=cmd.value();
                if (value.matches("rgb[0-9]{1,2}")) {
                    s.machine.setRgb(Integer.parseInt(value.substring(3)));
                    for (var peer:sessions.entrySet()) if (peer.getValue().machine==s.machine)
                        reply(peer.getKey(),"rgb",peer.getValue().token.toString(),Integer.toString(s.machine.rgb()));
                    return;
                }
                if (value.equals("test")) s.testUntil=now+1200;
                else if (value.equals("stop")) {
                    for (var other:sessions.values()) if (other.machine==s.machine) other.testUntil=0;
                } else {
                    if (value.matches("[cf](0|25|50|75|100)"))
                        s.machine.cooling.configure(value.startsWith("c"),Integer.parseInt(value.substring(1)));
                    else if (!s.machine.cooling.tune(value)) return;
                    s.machine.syncFans();
                    s.machine.setChanged();
                }
            }
            return;
        }
        if (cmd.action().equals("load")) {
            if (s==null || s.machine==null || s.machine.model()==null || !s.token.toString().equals(cmd.target())
                    || !s.active(p) || s.level.getGameTime()-s.sampledAt<10 || cmd.value().length()>3) return;
            try { s.load=Math.clamp(Integer.parseInt(cmd.value()),0,200); }
            catch (NumberFormatException ignored) { return; }
            s.sampledAt=s.level.getGameTime();
            return;
        }
        if (s==null || s.guest || s.account==null || !s.active(p) || !s.allow(false)) return;
        String id=cmd.target();
        if (cmd.action().equals("installOS")) {
            if (s.token.toString().equals(id)) installSystem(p,s,cmd.value());
            return;
        }
        if (cmd.action().equals("mineDisk")) {
            if (s.login.isEmpty() || s.cloud==null || !id.equals(s.token.toString()) || cmd.value().length()>144) return;
            int split=cmd.value().indexOf(' ');
            if (split<=0 || split>10 || !cmd.value().substring(0,split).matches("[0-9]+")) return;
            String serial=cmd.value().substring(0,split+1);
            var account=s.account;
            var server=s.level.getServer();
            identities.mineDisk(p.getUUID(),account,cmd.value().substring(split+1)).whenComplete((result,error)->
                server.execute(()->{
                    if (sessions.get(p)==s && account.equals(s.account) && s.active(p))
                        reply(p,"mineDisk",id,serial+(error==null?result:"error"));
                }));
            return;
        }
        if (cmd.action().equals("dime")) {
            var account=s.account;
            if (s.login.isEmpty() || !account.toString().equals(id) || cmd.value().length()>(cmd.value().startsWith("wheel ")?4050:48)) return;
            var server=s.level.getServer();
            identities.dime(account,cmd.value()).whenComplete((result,error)->server.execute(()->{
                if (error==null && result.debit()!=null) {
                    bankChanged(account,result.debit());
                    sessions.forEach((other,remote)->{
                        if (account.equals(remote.account) && remote.active(other))
                            reply(other,"bankRefresh",remote.token.toString(),"");
                    });
                }
                if (sessions.get(p)==s && account.equals(s.account) && s.active(p))
                    reply(p,"dime",id,error==null?result.message():cmd.value().startsWith("m ")?"m io":cmd.value().startsWith("h ")?"h error":"io");
            }));
            return;
        }
        if (cmd.action().equals("mailNews")) {
            if (s.login.isEmpty() || cmd.value().length()>20 ||
                    !java.util.Set.of("list","read","mute","resume").contains(id)) return;
            var server=s.level.getServer();
            var account=s.account;
            identities.mailNews(account,id,cmd.value()).whenComplete((result,error)->server.execute(()->{
                if (sessions.get(p)==s && account.equals(s.account) && s.active(p))
                    reply(p,"mailNews",account.toString(),error==null?result:"error");
            }));
            return;
        }
        if (cmd.action().equals("mailProfile")) {
            if (s.login.isEmpty() || cmd.value().length()>6300) return;
            boolean save=id.equals("save");
            if (!save && !id.equals("load")) return;
            var server=s.level.getServer();
            var account=s.account;
            var base=profile(account);
            var initial=new MineProfile(base.display(s.login),"",base.color(),MineProfile.ONLINE,"",base.avatar(),"");
            identities.mailAppearance(account,initial,save?cmd.value():null).whenComplete((result,error)->server.execute(()->{
                if (sessions.get(p)==s && account.equals(s.account) && s.active(p))
                    reply(p,"mailProfile",account.toString(),error==null?id+"\n"+result.encode():"error");
            }));
            return;
        }
        if (cmd.action().equals("mail")) {
            if (s.login.isEmpty()) { reply(p,"mail",s.account.toString(),"|0|login|"); return; }
            if (cmd.value().length()>32 || !java.util.Set.of("status","create","inbox","send","verify").contains(id)) return;
            var server=s.level.getServer();
            var account=s.account;
            identities.mail(account,id,cmd.value()).whenComplete((result,error)->server.execute(()->{
                if (sessions.get(p)==s && account.equals(s.account) && s.active(p))
                    reply(p,"mail",account.toString(),error==null?result:"|0|io|");
            }));
            return;
        }
        if (cmd.action().equals("bank")) {
            if (s.token.toString().equals(id)) bank(p,s,cmd.value());
            return;
        }
        if (cmd.action().equals("library")) {
            if (s.token.toString().equals(id) && (cmd.value().equals("mine") || cmd.value().equals("sync")))
                library(p,s,cmd.value().equals("mine"));
            return;
        }
        if (cmd.action().equals("speakers")) {
            if (id.equals("on") && !settings.allows("speakers")) {
                output(p,s,false);
                reply(p,"restricted","speakers","");
                return;
            }
            output(p,s,id.equals("on"));
            return;
        }
        if (cmd.action().equals("camera") && id.equals("off")) {
            stopVideo(p,s);
            return;
        }
        if (cmd.action().equals("pip") && id.equals("off")) {
            s.pip=false;
            if (!s.watching) stopVideo(p,s);
            return;
        }
        if (cmd.action().equals("view")) {
            if (!id.matches("[0-35-7]")) return;
            s.pip=!id.equals("1") && cmd.value().equals("pip") && (s.watching || s.pip)
                && s.joined && s.present && !s.voice.isEmpty();
            s.watching=id.equals("1");
            if (!s.watching && !s.pip) stopVideo(p,s);
            preview(s,Integer.parseInt(id));
            return;
        }
        if (!s.joined || !chat(p,s)) return;
        if (cmd.action().equals("tvStart")) {
            if (s.video && s.watching && s.cameraReady() && s.voice.equals(cmd.value())
                    && settings.allows("camera") && settings.allows("voice"))
                LiveTv.start(p,s.phone==null?s.pos:p.blockPosition(),id);
            return;
        }
        if (cmd.action().equals("camera")) {
            if (!id.equals("on") || !s.voice.equals(cmd.value())) return;
            if (!settings.allows("camera")) { reply(p,"camera","off",""); reply(p,"restricted","camera",""); return; }
            if (!s.watching || !s.cameraReady()) { reply(p,"camera","missing",""); return; }
            if (!s.video && sessions.values().stream().filter(t->t.video && s.voice.equals(t.voice)).count()>=4) {
                reply(p,"camera","full","");
                return;
            }
            s.video=true;
            reply(p,"camera","on",s.voice);
            return;
        }
        if (cmd.action().equals("presence")) {
            boolean present=id.equals("on");
            if (present!=s.present) {
                s.present=present;
                if (!present) s.pip=false;
                if (!present && !s.voice.isEmpty()) {
                    stopVideo(p,s);
                    s.voice="";
                    roster();
                }
                announce(s.account);
            }
            return;
        }
        if (cmd.action().equals("profile")) {
            updateProfile(p,s,cmd.value());
            return;
        }
        if (cmd.action().equals("post")) {
            String target=s.peer==null ? s.room : "@"+s.peer;
            if (target.equals(id) && cmd.value().length()<=LIMIT) post(p,s,cmd.value());
            return;
        }
        if (cmd.value().length()>32) return;
        switch(cmd.action()) {
            case "select" -> {
                var channel=rooms.find(id);
                if (channel!=null && !channel.voice()) select(p,s,id,null,id);
            }
            case "direct" -> {
                UUID peer;
                try { peer=UUID.fromString(id); } catch (IllegalArgumentException e) { return; }
                UUID owner=owners.getOrDefault(peer,peer);
                if (p.level().getServer().getPlayerList().getPlayer(owner)==null
                        || !current.getOrDefault(owner,owner).equals(peer) && !history.containsKey(Rooms.direct(s.account,peer))) {
                    reply(p,"error","","offline");
                    return;
                }
                select(p,s,Rooms.direct(s.account,peer),peer,"@"+peer);
            }
            case "guild","text","audio" -> {
                String name=cmd.value().strip();
                boolean ok=cmd.action().equals("guild") ? rooms.create(s.account,name)!=null
                    : rooms.add(s.account,id,name,cmd.action().equals("audio"))!=null;
                if (!ok) { reply(p,"error","","invalid"); return; }
                if (directoryFile!=null) {
                    try { rooms.save(directoryFile); }
                    catch (java.io.IOException e) { LOG.log(System.Logger.Level.WARNING,"Could not save communities",e); }
                }
                sessions.forEach((user,session)->{ if(session.joined && chat(user,session)) directory(user); });
                reply(p,"created",cmd.action(),name);
            }
            case "voice" -> {
                if (!id.isEmpty() && !settings.allows("voice")) {
                    reply(p,"voice","","");
                    reply(p,"restricted","voice","");
                    return;
                }
                var channel=rooms.find(id);
                if (!id.isEmpty() && (channel==null || !channel.voice())) return;
                stopVideo(p,s);
                s.pip=false;
                s.voice=id;
                reply(p,"voice",id,"");
                roster();
            }
        }
    }

    private static void stopVideo(ServerPlayer p,Session s) {
        LiveTv.stop(p);
        if (!s.video) return;
        s.video=false;
        if (sessions.containsKey(p)) reply(p,"camera","off",s.voice);
        sessions.forEach((viewer,target)->{
            if (viewer!=p && s.voice.equals(target.voice) && chat(viewer,target))
                reply(viewer,"cameraStop",p.getUUID().toString(),s.voice);
        });
    }

    private static void video(ServerPlayer p,VideoFrame frame) {
        var s=sessions.get(p);
        if (s==null || !s.video || frame.pixels().length!=VideoFrame.SIZE
                || !s.voice.equals(frame.channel()) || s.level.getGameTime()<s.nextFrame) return;
        if (!chat(p,s) || !s.cameraReady()) { stopVideo(p,s); return; }
        var camera=s.phone!=null?s.phone.model().camera:CallHardware.camera(s.level.getBlockState(s.pos));
        s.nextFrame=s.level.getGameTime()+(camera==null?2:camera.interval);
        var verified=new VideoFrame(p.getUUID(),s.voice,camera==null?frame.pixels():camera.frame(frame.pixels()));
        LiveTv.frame(p,verified);
        sessions.forEach((viewer,target)->{
            if (viewer!=p && target.present && (target.watching || target.pip) && s.voice.equals(target.voice) && chat(viewer,target)
                    && ServerPlayNetworking.canSend(viewer,VideoFrame.TYPE)) ServerPlayNetworking.send(viewer,verified);
        });
    }

    private static void voice(ServerPlayer p,Voice packet) {
        var s=sessions.get(p);
        if (!chat(p,s) || !s.present || s.voice.isEmpty() || !s.voice.equals(packet.channel())
                || packet.pcm().length!=Voice.SIZE || !s.allow(true)) return;
        var pcm=CallHardware.transmit(s.phone!=null?CallHardware.Mic.BUILTIN:CallHardware.microphone(s.level,s.pos),packet.pcm());
        if (pcm==null) return;
        Voice frame=new Voice(p.getUUID(),s.voice,pcm);
        sessions.forEach((viewer,target)->{
            if (viewer!=p && target.present && s.voice.equals(target.voice) && chat(viewer,target)
                    && ServerPlayNetworking.canSend(viewer,Voice.TYPE)) ServerPlayNetworking.send(viewer,frame);
        });
    }

    private static void receive(ServerPlayer user, Request packet) {
        var s=sessions.get(user);
        if (s==null) return;
        if (packet.close() || !s.active(user)) { close(user); return; }
        if (!chat(user,s) || !s.allow(false) || !ServerPlayNetworking.canSend(user, Message.TYPE)) return;
        if (packet.text().isEmpty()) {
            if (!s.joined) {
                s.joined=s.present=true;
                directory(user);
                UUID owner=user.getUUID();
                current.put(owner,s.account);
                owners.put(s.account,owner);
                if (!owner.equals(s.account) && profile(s.account)==MineProfile.DEFAULT)
                    profiles.put(s.account,new MineProfile(s.login.isEmpty()?"PC-"+station(s.pos):s.login,"",Math.floorMod(s.account.hashCode(),MineProfile.COLORS)));
                for (var online:user.level().getServer().getPlayerList().getPlayers())
                    contact(user,online.getUUID());
                for (UUID peer:owners.keySet()) {
                    if (history.containsKey(Rooms.direct(s.account,peer))) {
                        sendProfile(user,peer);
                        reply(user,"past",peer.toString(),"");
                    }
                }
                sessions.forEach((viewer,target)->{
                    if (viewer!=user && target.joined && chat(viewer,target)) contact(viewer,owner);
                });
                var first=rooms.all().iterator().next().channels().getFirst();
                select(user,s,first.id(),null,first.id());
            }
            return;
        }
    }

    private static void post(ServerPlayer user,Session s,String input) {
        long now=s.level.getGameTime();
        if (!s.joined || s.room.isEmpty() || now<s.nextPost) return;
        String text=clean(input);
        if (text.isEmpty() || text.length()>LIMIT) return;
        s.nextPost=now+10;
        var line=new Message(s.account,user.getGameProfile().name(),station(s.pos),text);
        var lines=history.computeIfAbsent(s.room,k->new ArrayDeque<>());
        if (history.size()>512) history.pollFirstEntry();
        if (lines.size()==HISTORY) lines.removeFirst();
        lines.addLast(line);
        sessions.forEach((viewer,target)->{
            if (!target.joined || !chat(viewer,target)) return;
            if (s.room.equals(target.room)) ServerPlayNetworking.send(viewer,line);
            else if (target.account.equals(s.peer)) reply(viewer,"unread",s.account.toString(),"");
        });
    }
}
