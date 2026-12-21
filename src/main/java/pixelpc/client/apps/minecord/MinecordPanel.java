package pixelpc.client.apps.minecord;

import pixelpc.client.VoiceAudio;
import java.util.*;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import pixelpc.*;

final class MinecordPanel {
    private static final int WHITE=0xfff4f6ff, GREY=0xffadb5cc, ACCENT=0xff6975f6, GREEN=0xff60dfb4;
    private final Minecraft mc;
    private final Font font;
    private final pixelpc.client.Soundboard pads=new pixelpc.client.Soundboard();
    private final pixelpc.client.CallControls controls=new pixelpc.client.CallControls();
    private boolean padsOpen, consent, automatic;
    private void stopInput() {
        consent=automatic=false;
        audio.release();
        pads.stop();
    }
    private final VoiceAudio audio=new VoiceAudio();
    // The roster contains display names only. Voice packets identify Minecraft players.
    private final List<UUID> heard=new ArrayList<>();
    private final Map<UUID,Integer> speaking=new LinkedHashMap<>();
    private int speakerIndex;
    private boolean adjusting;
    private void resetSpeakers() {
        padsOpen=false;
        stopInput();
        speaking.clear();
        heard.clear();
        speakerIndex=0;
        adjusting=false;
    }
    private final List<Rooms.Guild> guilds=new ArrayList<>();
    private final List<Minecord.Message> messages=new ArrayList<>();
    private final Set<String> unread=new HashSet<>();
    private final net.minecraft.core.BlockPos monitor;
    private final CameraFeeds feeds;
    private MonitorCamera camera;
    private boolean chromaKey,liveTv;
    private net.minecraft.core.BlockPos tvTarget;
    private CameraRaster.Quality quality=CameraRaster.Quality.STANDARD;
    private final CallHardware.Camera builtIn;
    private final boolean phone;
    private CallHardware.Mic mic=CallHardware.Mic.NONE;
    private int lastFrame;
    private int cameraWait;
    private String guild="", selected="", voice="", roster="", draft="", create="", error="";
    private boolean joined, active, visible, pending, newMessage;
    private int replay;
    Runnable notifyMessage=()->{};
    private int rail, list, scroll, ticks, cooldown, errorUntil;
    private record Entry(String id,String label,boolean voice) {}
    private record Row(String text,int color,Minecord.Message author) {}
    private final Map<UUID,MineProfile> profiles=new HashMap<>();
    private final Map<Integer,Minecord.Message> authors=new HashMap<>();
    private final ProfileTextures textures=new ProfileTextures();
    private final ProfileCard card;
    void dispose() {
        active=visible=backgroundVideo=false;
        camera=null; liveTv=false; tvTarget=null;
        cameraWait=0;
        voice="";
        stopInput();
        audio.close();
        feeds.clear();
        textures.trim(0);
    }
    private static final MineProfile OFFLINE=MineProfile.DEFAULT.forViewer(false);
    private MineProfile profile(UUID id) {
        return profiles.getOrDefault(id,mc.player!=null && accountId.equals(id)?MineProfile.DEFAULT:OFFLINE);
    }
    boolean nextField() {
        if (!card.open()) return false;
        card.next();
        return true;
    }

    private final Map<UUID,UUID> owners=new HashMap<>(), contacts=new HashMap<>();
    private UUID owner(UUID id) { return owners.getOrDefault(id,id); }
    private final Set<UUID> conversations=new HashSet<>();
    private final UUID accountId;
    MinecordPanel(Minecraft mc,net.minecraft.core.BlockPos pos,UUID account,PhoneModel model) {
        phone=model!=null;
        accountId=account;
        this.mc=mc;
        this.font=mc.font;
        monitor=pos.immutable();
        builtIn=phone?model.camera:mc.level==null?null:CallHardware.camera(mc.level.getBlockState(monitor));
        if (builtIn!=null) quality=switch(builtIn) {
            case GO -> CameraRaster.Quality.ECO;
            case ONE -> CameraRaster.Quality.STANDARD;
            case PRO -> CameraRaster.Quality.DETAIL;
        };
        feeds=new CameraFeeds(mc);
        card=new ProfileCard(font,textures,data->command("profile","",data));
    }

    private String tr(String key) { return Component.translatable("gui.pixelpc."+key).getString(); }
    private boolean available() {
        if (mc.getConnection()==null || mc.player==null) return false;
        var a=mc.computeChatAbilities();
        return a.canSendMessages() && a.canReceivePlayerMessages() && ClientPlayNetworking.canSend(Control.TYPE);
    }
    private void command(String action,String target,String value) {
        if (mc.getConnection()!=null && ClientPlayNetworking.canSend(Control.TYPE))
            ClientPlayNetworking.send(new Control(action,target,value));
    }
    boolean unread() {
        return mc.player!=null && profile(accountId).presence()!=MineProfile.DND
            && (newMessage || !unread.isEmpty());
    }
    String text() { return card.open()?card.text():draft; }
    void text(String value) {
        if (card.open()) card.text(value);
        else {
            if (feeds.showing()) feeds.toggle();
            draft=value;
        }
    }
    int limit() { return card.open()?card.limit():create.isEmpty()?Minecord.LIMIT:16; }

    private boolean backgroundVideo;

    void focus(boolean show) {
        visible=show;
        tvTarget=null;
        backgroundVideo=!show && active && !voice.isEmpty() && (camera!=null || feeds.showing());
        if (show) { newMessage=false; return; }
        // Never start a pending capture in the background. A held key is not consent for Auto.
        consent=padsOpen=adjusting=false;
        pads.stop();
        if (!automatic) audio.release();
        if (cameraWait>0) stopCamera();
        if (camera!=null) camera.look.cursor(-1,-1);
        if (!backgroundVideo) feeds.clear();
    }

    boolean profileOpen() { return card.open(); }
    boolean chatRequested() { return !create.isEmpty() || consent || tvTarget!=null; }
    String captureStatus() {
        boolean mic=audio.talking() && !controls.blocked();
        return camera!=null?(mic?"MIC CAM":"CAM"):(mic?"MIC":"");
    }

    boolean pip() { return backgroundVideo && active && !visible && !voice.isEmpty(); }
    void restoreVideo() { if (feeds.any()) feeds.reveal(); }

    CallPreview preview() {
        if (visible || !active || voice.isEmpty()) return null;
        if (pip() && feeds.any()) return CallPreview.VIDEO;
        return automatic && audio.talking()?CallPreview.MIC:null;
    }

    void drawPreview(GuiGraphicsExtractor g,int mx,int my) {
        var box=preview();
        if (box==null || mc.player==null) return;
        int x=box.x(),y=box.y();
        g.nextStratum();
        g.fill(x+2,y+2,x+box.width()+2,y+box.height()+2,0x77030812);
        g.fill(x,y,x+box.width(),y+box.height(),box.hit(mx,my)?ACCENT:0xff384563);
        g.fill(x+1,y+1,x+box.width()-1,y+box.height()-1,0xff121929);
        if (box==CallPreview.VIDEO) feeds.corner(g,mc.player.getUUID(),x+2,y+2);
        int bar=y+box.height()-13;
        int light=controls.blocked()?0xffff7979:automatic?GREEN:GREY;
        g.fill(x+5,bar+3,x+10,bar+8,light);
        String state=controls.deaf()?"Deaf":controls.muted()?"Mute":automatic?"Auto":"PTT";
        g.text(font,liveTv?"TV LIVE":"Minecord",x+13,bar+1,liveTv?0xffff7979:WHITE,false);
        g.text(font,state,x+box.width()-font.width(state)-5,bar+1,light,false);
    }

    void open(boolean show) {
        if (active!=show && joined) command("presence",show?"on":"off","");
        active=show;
        if (!active) {
            backgroundVideo=false;
            stopCamera();
            feeds.clear();
            card.close();
            if (!voice.isEmpty()) command("voice","","");
            voice="";
            resetSpeakers();
            audio.close();
            return;
        }
        newMessage=false;
        if (!joined && available()) {
            joined=true;
            ClientPlayNetworking.send(new Minecord.Request(false,""));
        }
    }

    void tick() {
        ticks++;
        speaking.values().removeIf(until->until<=ticks);
        card.tick();
        feeds.expire(ticks);
        if (cameraWait>0 && --cameraWait==0) { command("camera","off",""); notice("camError"); }
        if (camera!=null) cameraTick();
        if (backgroundVideo && camera==null && !feeds.any()) {
            backgroundVideo=false;
            command("pip","off","");
        }
        textures.trim(64);
        if (cooldown>0) cooldown--;
        if (!active || voice.isEmpty()) return;
        if (controls.blocked() || (!visible && !automatic) || !mc.isWindowActive() || !available()) {
            stopInput();
            return;
        }
        if (!checkMic(false)) return;
        if (automatic && !audio.talking()) automatic=false;
        byte[] tone=pads.tick();
        if (tone!=null) {
            while (audio.poll()!=null) {} // Never replay speech delayed by a pad.
            audio.play(mc.player.getUUID(),tone);
            ClientPlayNetworking.send(new Voice(mc.player.getUUID(),voice,tone));
            return;
        }
        for (byte[] frame;(frame=audio.poll())!=null;)
            ClientPlayNetworking.send(new Voice(mc.player.getUUID(),voice,frame));
    }
    void release() { adjusting=false; if (!automatic) audio.release(); }
    void move(double x) {
        if (adjusting && !heard.isEmpty())
            audio.volume(heard.get(speakerIndex),Math.clamp(Math.round(x-270),0,100));
    }

    private void notice(String key) {
        error=tr(key);
        errorUntil=ticks+65;
    }
    private boolean checkMic(boolean explain) {
        mic=phone?CallHardware.Mic.BUILTIN:CallHardware.microphone(mc.level,monitor);
        if (mic!=CallHardware.Mic.NONE) return true;
        if (automatic || audio.talking() || consent) {
            stopInput();
            explain=true;
        }
        if (explain) notice("micRange");
        return false;
    }

    private boolean cameraAvailable() {
        return (visible || pip() && camera!=null) && active && !voice.isEmpty() && available() && mc.level!=null
            && (phone || Hardware.hasWebcam(mc.level.getBlockState(monitor)))
            && ClientPlayNetworking.canSend(VideoFrame.TYPE);
    }
    private void selectTv() {
        if (liveTv) { command("tvStop","",""); return; }
        if (camera==null) { notice("tvNeedCamera"); return; }
        var origin=phone?mc.player.blockPosition():monitor;
        double best=37;
        for (var pos:net.minecraft.core.BlockPos.betweenClosed(origin.offset(-6,-6,-6),origin.offset(6,6,6))) {
            double distance=origin.distSqr(pos);
            if (distance<best && TelevisionBlock.acceptsCamera(mc.level.getBlockState(pos))) {
                best=distance;
                tvTarget=pos.immutable();
            }
        }
        if (tvTarget==null) notice("tvMissing");
    }

    private void stopCamera() {
        if (camera!=null || cameraWait>0) command("camera","off","");
        cameraWait=0;
        camera=null; liveTv=false; tvTarget=null;
        if (mc.player!=null) feeds.remove(mc.player.getUUID());
    }
    private void toggleCamera() {
        if (camera!=null || cameraWait>0) { stopCamera(); return; }
        if (!cameraAvailable()) { notice("camMissing"); return; }
        cameraWait=80;
        command("camera","on",voice);
    }
    private void cameraTick() {
        if (!cameraAvailable()) { stopCamera(); return; }
        try {
            camera.scan(quality);
            int interval=builtIn==null?quality.interval:builtIn.interval;
            if (ticks-lastFrame<interval || !camera.ready()) return;
            lastFrame=ticks;
            var packet=new VideoFrame(mc.player.getUUID(),voice,camera.capture(chromaKey));
            feeds.add(builtIn==null?packet:new VideoFrame(packet.sender(),voice,builtIn.frame(packet.pixels())),ticks);
            ClientPlayNetworking.send(packet);
        } catch (RuntimeException e) {
            stopCamera();
            notice("camError");
            System.getLogger("Minecord").log(System.Logger.Level.WARNING,"Webcam render failed",e);
        }
    }
    void receive(VideoFrame packet) {
        if ((visible || pip()) && active && !voice.isEmpty() && voice.equals(packet.channel()) && available()
                && packet.pixels().length==VideoFrame.SIZE && !mc.isBlocked(packet.sender()))
            feeds.add(packet,ticks);
    }

    void receive(Voice packet) {
        if (!controls.deaf() && active && !voice.isEmpty() && voice.equals(packet.channel()) && available()
                && !mc.isBlocked(packet.sender()) && packet.pcm().length==Voice.SIZE) {
            if (!heard.contains(packet.sender())) heard.add(packet.sender());
            if (VoiceAudio.rms(packet.pcm())>200) speaking.put(packet.sender(),ticks+8);
            audio.play(packet);
        }
    }

    void receive(Minecord.Message msg) {
        boolean historical=replay>0;
        if (historical) replay--;
        if (!joined || !available() || mc.isBlocked(owner(msg.sender()))) return;
        if (messages.size()==Minecord.HISTORY) messages.removeFirst();
        messages.add(msg);
        newMessage=!visible;
        if (!historical && !visible && !msg.sender().equals(accountId)) notifyMessage.run();
    }

    void receive(Control packet) {
        String id=packet.target(), value=packet.value();
        switch (packet.action()) {
            case "owner", "account" -> {
                try {
                    UUID key=UUID.fromString(id), mapped=UUID.fromString(value);
                    if (packet.action().equals("owner")) owners.put(key,mapped);
                    else contacts.put(key,mapped);
                } catch (IllegalArgumentException ignored) {}
            }
            case "profile" -> {
                try {
                    UUID who=UUID.fromString(id);
                    var updated=MineProfile.decode(value);
                    profiles.put(who,updated);
                    if (who.equals(card.id) && !who.equals(accountId)) card.refresh(updated);
                }
                catch (IllegalArgumentException ignored) {}
            }
            case "profileSaved" -> { if (card.open() && accountId.equals(card.id)) card.close(); }
            case "profileError" -> { if (card.open()) card.error(); }
            case "directory" -> {
                guilds.clear();
                for (String raw:value.split(";")) {
                    String[] parts=raw.split("\\|");
                    if (parts.length<4) continue;
                    var channels=new ArrayList<Rooms.Channel>();
                    for (int i=3;i<parts.length;i++) {
                        int sep=parts[i].indexOf('#');
                        boolean sound=sep<0;
                        if (sound) sep=parts[i].indexOf(':');
                        if (sep>0) channels.add(new Rooms.Channel(parts[i].substring(0,sep),parts[i].substring(sep+1),sound));
                    }
                    guilds.add(new Rooms.Guild(parts[0],parts[1],parts[2].equals("1")?accountId:null,channels));
                }
                if (selected.isEmpty() && !guilds.isEmpty()) guild=guilds.getFirst().id();
            }
            case "past" -> {
                try { conversations.add(UUID.fromString(id)); }
                catch (IllegalArgumentException ignored) {}
            }
            case "selected" -> {
                selected=id;
                try { replay=Math.clamp(Integer.parseInt(value),0,Minecord.HISTORY); }
                catch (NumberFormatException legacy) { replay=0; }
                if (id.startsWith("@")) conversations.add(UUID.fromString(id.substring(1)));
                var items=navigation();
                for (int i=0;i<items.size();i++) if (items.get(i).id.equals(id)) {
                    if (i<list || i>=list+COUNT) list=Math.max(0,i-COUNT+1);
                    break;
                }
                pending=false;
                unread.remove(id);
                messages.clear();
                draft="";
                scroll=0;
            }
            case "unread" -> {
                try { if (!mc.isBlocked(owner(UUID.fromString(id)))) { unread.add("@"+id); notifyMessage.run(); } }
                catch (IllegalArgumentException ignored) {}
            }
            case "tvState" -> {
                if (id.equals("on")) liveTv=camera!=null;
                else if (id.equals("off")) liveTv=false;
                else notice(id);
            }
            case "camera" -> {
                boolean requested=cameraWait>0;
                cameraWait=0;
                if (id.equals("on")) {
                    if (visible && requested && voice.equals(value) && cameraAvailable()) {
                        feeds.reveal();
                        camera=new MonitorCamera(mc,monitor,phone);
                    } else command("camera","off","");
                } else {
                    camera=null; liveTv=false; tvTarget=null;
                    if (mc.player!=null) feeds.remove(mc.player.getUUID());
                    if (id.equals("missing")) notice("camMissing");
                    if (id.equals("full")) notice("camFull");
                }
            }
            case "cameraStop" -> {
                if (voice.equals(value)) try { feeds.remove(UUID.fromString(id)); }
                catch (IllegalArgumentException ignored) {}
            }
            case "voice" -> {
                backgroundVideo=false;
                stopCamera();
                feeds.clear();
                audio.close();
                if (!active && !id.isEmpty()) { command("voice","",""); return; }
                voice=id;
                resetSpeakers();
                roster="";
            }
            case "roster" -> { if (voice.equals(id)) roster=value; }
            case "error" -> { pending=false; error=tr(value); errorUntil=ticks+65; }
            case "created" -> {
                create=draft="";
                if (id.equals("guild")) {
                    for (var g:guilds) if (g.name().equals(value)) chooseGuild(g);
                    rail=Math.max(0,guilds.size()-5);
                } else {
                    var group=group();
                    if (group!=null) {
                        list=Math.max(0,navigation().size()-COUNT);
                        for (var c:group.channels()) if (c.name().equals(value)) {
                            if (!c.voice()) select(c.id());
                            else notice("voiceCreated");
                        }
                    }
                }
            }
        }
    }

    private Rooms.Guild group() {
        for (var g:guilds) if (g.id().equals(guild)) return g;
        return null;
    }

    private List<Entry> entries() {
        List<Entry> out=new ArrayList<>();
        var g=group();
        if (g!=null) for (var c:g.channels()) out.add(new Entry(c.id(),(c.voice()?"> ":"# ")+c.name(),c.voice()));
        else if (mc.getConnection()!=null) {
            for (var p:mc.getConnection().getOnlinePlayers()) {
                var profile=p.getProfile();
                if (mc.isBlocked(profile.id())) continue;
                UUID account=contacts.getOrDefault(profile.id(),profile.id());
                out.add(new Entry("@"+account,profile(account).display(profile.name()),false));
            }
            // Keep an open conversation addressed to its original account after a PC switch.
            for (UUID peer:conversations) {
                UUID playerId=owner(peer);
                if (peer.equals(contacts.getOrDefault(playerId,playerId)) || mc.isBlocked(playerId)) continue;
                var player=mc.getConnection().getPlayerInfo(playerId);
                if (player!=null) out.add(new Entry("@"+peer,profile(peer).display(player.getProfile().name()),false));
            }
            out.sort(Comparator.comparing(Entry::label));
        }
        return out;
    }

    private void select(String id) {
        if (feeds.showing()) feeds.toggle();
        create=draft="";
        pending=true;
        selected="";
        messages.clear();
        if (id.startsWith("@")) command("direct",id.substring(1),"");
        else command("select",id,"");
    }

    private void chooseGuild(Rooms.Guild g) {
        guild=g==null?"":g.id();
        list=0;
        var choices=entries();
        if (!choices.isEmpty()) select(choices.getFirst().id());
        else { selected=""; messages.clear(); }
    }

    void send() {
        if (card.open()) { card.save(); return; }
        if (feeds.showing()) { feeds.toggle(); return; }
        String text=Minecord.clean(draft);
        if (pending || !available() || cooldown>0 || text.isEmpty()) return;
        if (!create.isEmpty()) command(create,guild,text);
        else {
            if (selected.isEmpty()) return;
            command("post",selected,text);
            draft="";
            scroll=0;
        }
        cooldown=10;
    }

    private void label(GuiGraphicsExtractor g,String s,int x,int y,int width,int color) {
        g.text(font,font.plainSubstrByWidth(s,width),x,y,color,false);
    }

    private static final int SIDE=151, HEADER=44, ROW=17, FIRST=46, COUNT=8;
    private static final int BASE=0xff202536, MUTED=0xff949fba, LIGHT=0xffced6ec;
    private static final int PROFILE_X=52;
    private static final int PROFILE_Y=0;

    private List<Entry> navigation() {
        var options=entries();
        if (group()==null) return options;
        var nav=new ArrayList<Entry>();
        for (boolean sound:new boolean[]{false,true}) {
            nav.add(new Entry("",tr(sound?"voices":"texts"),sound));
            for (var entry:options) if (entry.voice==sound) nav.add(entry);
        }
        return nav;
    }

    private void centered(GuiGraphicsExtractor g,String text,int left,int right,int y,int color) {
        String fit=font.plainSubstrByWidth(text,right-left-4);
        g.text(font,fit,(left+right-font.width(fit))/2,y,color,false);
    }
    private void avatar(GuiGraphicsExtractor g,UUID id,String name,int x,int y,int size) {
        var p=profile(id);
        g.fill(x,y,x+size,y+size,ProfileCard.COLORS[p.color()]);
        if (p.avatar().isEmpty()) {
            String display=p.display(name);
            if (!display.isEmpty()) centered(g,display.substring(0,display.offsetByCodePoints(0,1)),x,x+size,y+(size-8)/2,0xff181e30);
        } else textures.draw(g,p.avatar(),x,y,size,size);
        g.fill(x+size-5,y+size-5,x+size+2,y+size+2,0xff161b29);
        g.fill(x+size-4,y+size-4,x+size+1,y+size+1,ProfileCard.DOT[p.presence()]);
    }

    private boolean openConversation;
    boolean enterChat() {
        boolean result=openConversation;
        openConversation=false;
        return result;
    }

    boolean mobileChat(pixelpc.client.MobileUI ui) {
        if (!available() || !voice.isEmpty() || card.open() || chatRequested() || feeds.showing()) return false;
        var g=ui.g;
        g.fill(0,0,192,252,0xff1d1d25);
        g.fill(0,0,192,24,0xff282932);
        ui.text(heading(),9,8,172,WHITE);
        if (selected.startsWith("@")) ui.hit(0,0,192,24,()->click(170,28));
        var lines=new ArrayList<Row>();
        for (var message:messages) {
            var author=profile(message.sender());
            lines.add(new Row(author.display(message.name()),ProfileCard.COLORS[author.color()],message));
            String rest=message.text();
            while (!rest.isEmpty()) {
                String part=font.plainSubstrByWidth(rest,149);
                if (part.isEmpty()) break;
                lines.add(new Row(part,WHITE,null));
                rest=rest.substring(part.length());
            }
        }
        scroll=Math.clamp(scroll,0,Math.max(0,lines.size()-16));
        int end=lines.size()-scroll, start=Math.max(0,end-16);
        for (int i=start;i<end;i++) {
            var row=lines.get(i);
            int y=30+(i-start)*12;
            if (row.author!=null) {
                var msg=row.author;
                avatar(g,msg.sender(),msg.name(),7,y,16);
                ui.hit(4,y,182,12,()->card.show(msg.sender(),msg.name(),profile(msg.sender()),accountId.equals(msg.sender())));
            }
            ui.text(row.text,31,y,155,row.color);
        }
        ui.wheel=delta->scroll+=3*(int)Math.signum(delta);
        ui.card(5,224,142,24,0xff343540);
        ui.text(draft.isEmpty()?tr("message"):font.plainSubstrByWidth(draft,130,true),11,232,130,draft.isEmpty()?MUTED:WHITE);
        ui.button(150,224,38,24,">",0xff5966ef,this::send);
        if (ticks<errorUntil) { ui.card(4,202,184,19,0xff693443); ui.text(error,9,207,174,WHITE); }
        return true;
    }

    boolean mobile(pixelpc.client.MobileUI ui) {
        if (!available() || card.open() || chatRequested()) return false;
        int tile=0xff2a2a33, blue=0xff5966ef;
        var g=ui.g;
        g.fill(0,0,192,252,0xff121217);
        g.fill(35,0,192,252,0xff1d1d25);
        ui.button(4,4,27,27,"DM",guild.isEmpty()?blue:tile,()->chooseGuild(null));
        rail=Math.clamp(rail,0,Math.max(0,guilds.size()-5));
        for (int i=0;i<5 && rail+i<guilds.size();i++) {
            var server=guilds.get(rail+i);
            int y=38+31*i;
            ui.button(4,y,27,27,font.plainSubstrByWidth(server.name(),19),
                guild.equals(server.id())?blue:tile,()->chooseGuild(server));
        }
        ui.button(4,194,27,24,"+",tile,()->{ click(18,196); openConversation=true; });
        var group=group();
        ui.text(group==null?tr("dm"):group.name(),44,10,109,WHITE);
        ui.button(157,4,29,21,voice.isEmpty()?">":"MIC",voice.isEmpty()?blue:0xff157556,()->openConversation=true);
        var options=navigation();
        list=Math.clamp(list,0,Math.max(0,options.size()-6));
        ui.wheel=delta->{
            int step=-(int)Math.signum(delta);
            if (ui.mouseX()<35) rail+=step;
            else list+=step;
        };
        for (int i=0;i<6 && i+list<options.size();i++) {
            int y=30+31*i;
            var item=options.get(list+i);
            if (item.id.isEmpty()) {
                ui.text(item.label,45,y+10,100,MUTED);
                if (group!=null && group.owner()!=null) ui.button(160,y+3,24,22,"+",tile,()->{
                    create=item.voice?"audio":"text";
                    draft="";
                    if (feeds.showing()) feeds.toggle();
                    openConversation=true;
                });
                continue;
            }
            boolean active=item.id.equals(selected), inCall=item.id.equals(voice);
            if (active || inCall) ui.card(39,y,150,29,inCall?0xff194740:0xff343442);
            if (item.id.startsWith("@")) avatar(g,UUID.fromString(item.id.substring(1)),item.label,45,y+5,18);
            else {
                ui.card(44,y+4,21,21,tile);
                ui.center(item.voice?">":"#",54,y+10,19,1,WHITE);
            }
            ui.text(item.label,72,y+4,100,WHITE);
            String preview=active && !messages.isEmpty()?messages.getLast().text():item.voice?tr("voices"):
                item.id.startsWith("@")?tr("dm"):tr("texts");
            ui.text(preview,72,y+16,107,MUTED);
            if (unread.contains(item.id)) ui.card(176,y+5,9,9,0xffff5e77);
            ui.hit(39,y,150,29,()->{
                if (item.voice) joinVoice(item);
                else if (!item.id.equals(selected)) select(item.id);
                openConversation=true;
            });
        }
        ui.card(4,222,184,27,tile);
        String user=mc.player.getGameProfile().name();
        avatar(g,accountId,user,10,226,18);
        ui.text(profile(accountId).display(user),36,231,123,WHITE);
        ui.text(">",171,231,12,MUTED);
        ui.hit(4,222,184,27,()->card.show(accountId,user,profile(accountId),true));
        return true;
    }

    private void joinVoice(Entry entry) {
        stopCamera();
        feeds.clear();
        stopInput();
        audio.close();
        command("voice",entry.id.equals(voice)?"":entry.id,"");
    }

    private void sidebar(GuiGraphicsExtractor g,int mx,int my) {
        g.fill(4,21,39,216,0xff101422);
        g.fill(39,21,SIDE,216,0xff181d2d);
        g.fill(10,25,33,44,guild.isEmpty()?ACCENT:0xff303851);
        centered(g,tr("directShort"),10,33,31,WHITE);
        if (!unread.isEmpty()) g.fill(29,24,35,30,0xffff6979);
        g.fill(12,47,31,48,0xff343a52);
        rail=Math.clamp(rail,0,Math.max(0,guilds.size()-5));
        for (int i=0;i<5 && rail+i<guilds.size();i++) {
            var item=guilds.get(rail+i);
            int y=52+i*26;
            boolean activeGuild=item.id().equals(guild);
            boolean hover=mx>=6 && mx<37 && my>=y && my<y+23;
            if (activeGuild) g.fill(4,y+4,6,y+18,0xffadb3ff);
            g.fill(10,y,33,y+22,activeGuild?ACCENT:hover?0xff465071:0xff272f45);
            String[] words=item.name().strip().split("[- _]+");
            String mark=item.name().substring(0,1);
            if (words.length>1 && !words[words.length-1].isEmpty()) mark+=words[words.length-1].substring(0,1);
            centered(g,mark.toUpperCase(Locale.ROOT),10,33,y+7,WHITE);
        }
        g.fill(10,188,33,210,0xff1e4144);
        centered(g,"+",10,33,195,GREEN);
        var group=group();
        label(g,group==null?tr("dm"):group.name(),47,29,99,WHITE);
        g.fill(39,43,SIDE,44,0xff2b3146);
        var options=navigation();
        list=Math.clamp(list,0,Math.max(0,options.size()-COUNT));
        for (int i=0;i<COUNT && i+list<options.size();i++) {
            var entry=options.get(i+list);
            int y=FIRST+i*ROW;
            boolean hover=mx>=42 && mx<148 && my>=y && my<y+ROW;
            if (entry.id.isEmpty()) {
                label(g,entry.label,47,y+5,84,MUTED);
                if (group!=null && group.owner()!=null) {
                    if (hover) g.fill(130,y+1,147,y+16,0xff434c67);
                    label(g,"+",135,y+4,10,WHITE);
                }
                continue;
            }
            boolean chosen=entry.id.equals(selected), connected=entry.id.equals(voice);
            if (chosen || connected || hover)
                g.fill(43,y,147,y+16,connected?0xff1c4041:chosen?0xff363d65:0xff292f45);
            if (chosen || connected) g.fill(43,y+3,45,y+13,connected?GREEN:0xffa2adff);
            if (entry.id.startsWith("@")) {
                UUID id=UUID.fromString(entry.id.substring(1));
                avatar(g,id,entry.label,48,y+2,12);
                label(g,entry.label,65,y+4,75,chosen?WHITE:LIGHT);
            } else {
                if (entry.voice) {
                    g.fill(49,y+6,52,y+11,GREEN);
                    g.fill(52,y+4,55,y+13,GREEN);
                    g.fill(57,y+6,58,y+11,GREEN);
                } else label(g,"#",49,y+4,10,chosen?WHITE:MUTED);
                label(g,entry.label.substring(2),63,y+4,81,connected?GREEN:chosen?WHITE:LIGHT);
            }
            if (unread.contains(entry.id)) g.fill(140,y+5,145,y+10,0xffff677f);
        }
        if (options.size()>COUNT) {
            int top=FIRST+110*list/(options.size()-COUNT);
            g.fill(148,top,150,top+24,0xff657093);
        }
        UUID self=accountId;
        String account=mc.player.getGameProfile().name();
        g.fill(39,184,SIDE,216,mx>=39 && mx<SIDE && my>=184?0xff303953:0xff121725);
        avatar(g,self,account,46,190,19);
        label(g,profile(self).display(account),71,189,76,WHITE);
        label(g,ProfileCard.label("title"),71,201,73,MUTED);
    }

    private String heading() {
        for (var entry:entries()) if (entry.id.equals(selected)) {
            if (!selected.startsWith("@")) return entry.label;
            var player=mc.getConnection().getPlayerInfo(owner(UUID.fromString(selected.substring(1))));
            String name=player==null?"":player.getProfile().name();
            return "@"+entry.label+(entry.label.equals(name)?"":"   "+name);
        }
        return tr("dm");
    }

    private void history(GuiGraphicsExtractor g,int mx,int my,String heading,int bottom) {
        List<Row> rows=new ArrayList<>();
        for (var message:messages) {
            var p=profile(message.sender());
            rows.add(new Row(p.display(message.name()),ProfileCard.COLORS[p.color()],message));
            String rest=message.text();
            while (!rest.isEmpty()) {
                String piece=font.plainSubstrByWidth(rest,228);
                if (piece.isEmpty()) break;
                rows.add(new Row(piece,WHITE,null));
                rest=rest.substring(piece.length());
            }
        }
        if (rows.isEmpty()) {
            int mid=(bottom+HEADER)/2;
            g.fill(272,mid-30,299,mid-6,0xff384267);
            centered(g,selected.startsWith("@")?"@":"#",272,299,mid-22,0xffc0c8ff);
            centered(g,heading,161,411,mid+2,WHITE);
            centered(g,tr("empty"),161,411,mid+17,MUTED);
            return;
        }
        int visible=(bottom-49)/12;
        scroll=Math.clamp(scroll,0,Math.max(0,rows.size()-visible));
        int end=rows.size()-scroll;
        int first=Math.max(0,end-visible);
        int hovered=-1;
        if (!card.open() && mx>=156 && mx<416 && my>=47 && my<47+12*(end-first)
                && (my>=65 || create.isEmpty() && ticks>=errorUntil)) {
            // Find the whole message even when scrolling has hidden its header.
            hovered=first+(my-47)/12;
            while (hovered>0 && rows.get(hovered).author==null) hovered--;
            int after=hovered+1;
            while (after<end && rows.get(after).author==null) after++;
            g.fill(156,47+12*Math.max(0,hovered-first),416,47+12*(after-first),0xff333b56);
        }
        int y=49;
        for (int i=first;i<end;i++,y+=12) {
            var row=rows.get(i);
            if (row.author==null) {
                label(g,row.text,184,y,228,WHITE);
                continue;
            }
            authors.put(y,row.author);
            avatar(g,row.author.sender(),row.author.name(),160,y,i+1<end?17:10);
            String name=font.plainSubstrByWidth(row.text,101);
            label(g,name,184,y,101,row.color);
            String detail=row.text.equals(row.author.name())?"":"@"+row.author.name();
            if (i==hovered) detail+="  PC-"+row.author.station();
            label(g,detail,191+font.width(name),y,221-font.width(name),MUTED);
        }
        if (rows.size()>visible) {
            int top=49+(bottom-69)*(rows.size()-visible-scroll)/(rows.size()-visible);
            g.fill(416,top,418,top+18,0xff5d6886);
        }
    }

    private int controlsY() { return feeds.showing()?190:160; }

    private void call(GuiGraphicsExtractor g,int mx,int my) {
        int y=controlsY();
        int bar=y-31;
        g.fill(SIDE,bar,420,y-14,0xff101c28);
        g.fill(159,bar+1,213,bar+16,padsOpen?ACCENT:0xff384769);
        centered(g,tr("pads"),159,213,bar+5,WHITE);
        g.fill(215,bar+1,255,bar+16,controls.blocked()?0xffa13754:0xff285457);
        centered(g,controls.blocked()?"Mute x":"Mute",215,255,bar+5,WHITE);
        g.fill(257,bar+1,307,bar+16,controls.deaf()?0xffa13754:0xff285457);
        centered(g,controls.deaf()?"Deaf x":"Deafen",257,307,bar+5,WHITE);
        if (!speaking.isEmpty()) {
            var names=new ArrayList<String>();
            for (UUID id:speaking.keySet()) {
                var player=mc.getConnection().getPlayerInfo(id);
                names.add(player==null?id.toString().substring(0,8):player.getProfile().name());
            }
            label(g,"> "+String.join(", ",names),311,bar+5,103,GREEN);
            if (!padsOpen && mx>=309 && mx<415 && my>=bar && my<bar+17) {
                int top=bar-12*Math.min(6,names.size());
                for (int i=0;i<Math.min(6,names.size());i++) {
                    g.fill(216,top,415,top+12,0xff101c28);
                    label(g,names.get(i),221,top+2,190,GREEN);
                    top+=12;
                }
            }
        }
        if (padsOpen) {
            g.fill(SIDE,bar-33,420,bar,0xff141829);
            label(g,tr("padHint"),160,bar-30,252,GREY);
            for (int i=0;i<4;i++) {
                int left=159+i*64;
                g.fill(left,bar-18,left+61,bar-2,0xff444b88);
                centered(g,tr("pad"+pads.pad(i)),left,left+61,bar-14,WHITE);
            }
        }
        g.fill(SIDE,y-14,420,y+25,0xff162e34);
        String room="";
        for (var server:guilds) for (var c:server.channels()) if (voice.equals(c.id())) room=c.name();
        if (heard.isEmpty()) {
            for (int i=0;i<3;i++) g.fill(160+i*3,y-6-2*i,162+i*3,y-3,GREEN);
            label(g,audio.failed()?tr("audioError"):room+"   /   "+roster,174,y-11,238,GREEN);
        } else {
            UUID id=heard.get(speakerIndex);
            var info=mc.getConnection().getPlayerInfo(id);
            String name=info==null?id.toString().substring(0,8):info.getProfile().name();
            int level=audio.volume(id);
            centered(g,"<",158,174,y-11,WHITE);
            label(g,name,175,y-11,76,WHITE);
            centered(g,">",252,268,y-11,WHITE);
            g.fill(270,y-8,371,y-5,0xff486065);
            g.fill(270,y-8,270+level,y-5,GREEN);
            g.fill(268+level,y-11,272+level,y-2,WHITE);
            boolean hover=mx>=373 && mx<416 && my>=y-14 && my<y;
            g.fill(373,y-13,416,y-1,hover?0xff414965:0xff243f48);
            centered(g,level+"%",373,416,y-11,level==0?0xffffa4a4:GREEN);
            if (audio.failed() || (mx>=158 && mx<416 && my>=y-14 && my<y && !adjusting)) {
                g.fill(155,y-80,417,y-65,0xff080b15);
                String hint=mx>=268?tr(level==0?"restoreVoice":"adjustVoice"):room+" / "+roster;
                label(g,audio.failed()?tr("audioError"):hint,160,y-77,253,GREEN);
            }
        }
        g.fill(159,y,238,y+20,controls.blocked()?0xff4b3545:audio.transmitting()?0xff168768:0xff285457);
        String status=controls.blocked()?"Mute":mic==CallHardware.Mic.NONE?tr("micAbsent"):automatic?(audio.transmitting()?tr("onAir"):tr("micOn")):
            audio.talking()?tr("onAir"):tr("ptt");
        centered(g,status,159,238,y+6,WHITE);
        g.fill(240,y,279,y+20,automatic?0xffa13754:0xff414965);
        centered(g,automatic?"Stop":"Auto",240,279,y+6,WHITE);
        if (!automatic && mx>=159 && mx<279 && my>=y && my<y+20) {
            g.fill(155,y-48,417,y-32,0xff080b15);
            label(g,tr(switch(mic) {
                case NONE -> "micRange";
                case BUILTIN -> "micInternal";
                case STUDIO -> "micStudio";
                case BASIC -> "micBasic";
                case PRO -> "micPro";
            }),160,y-44,250,GREEN);
        }
        if (automatic && mx>=159 && mx<279 && my>=y && my<y+20) {
            g.fill(155,y-48,417,y-32,0xff080b15);
            label(g,tr("threshold")+" "+audio.threshold(),160,y-44,250,GREEN);
        }
        g.fill(283,y,362,y+20,camera!=null?0xff995072:0xff384769);
        centered(g,camera!=null?tr("stopCam"):cameraWait>0?"...":tr("startCam"),283,362,y+6,WHITE);
        g.fill(366,y,412,y+20,0xffa33956);
        centered(g,tr("leaveCall"),366,412,y+6,WHITE);
    }

    void render(GuiGraphicsExtractor g,int mx,int my) {
        if (visible && camera!=null) camera.look.cursor(mx,my);
        g.fill(4,21,420,216,BASE);
        if (!available()) { centered(g,tr("offline"),4,420,110,WHITE); return; }
        sidebar(g,mx,my);
        String heading=heading();
        g.fill(SIDE,21,420,HEADER,0xff272d41);
        boolean cameraSettings=!voice.isEmpty() && cameraAvailable();
        label(g,heading,161,29,cameraSettings?47:feeds.any()?189:248,WHITE);
        if (cameraSettings) {
            g.fill(212,24,238,41,liveTv?0xffbe354b:0xff414965);
            centered(g,"TV",212,238,29,WHITE);
            g.fill(241,24,272,41,chromaKey?0xff127449:0xff414965);
            centered(g,"OBS",241,272,29,WHITE);
            if (chromaKey) g.fill(241,39,272,41,0xff65ff95);
            g.fill(275,24,354,41,quality==CameraRaster.Quality.STANDARD?0xff414965:0xff285457);
            String mode=builtIn==null?tr(quality.key):
                (VideoFrame.WIDTH/builtIn.step)+"×"+(VideoFrame.HEIGHT/builtIn.step);
            centered(g,mode,275,354,29,WHITE);
        }
        if (feeds.any()) {
            g.fill(357,24,413,41,0xff414965);
            centered(g,tr(feeds.showing()?"camChat":"camView"),357,413,29,WHITE);
        }
        authors.clear();
        if (feeds.showing()) feeds.render(g,(id,name)->profile(contacts.getOrDefault(id,id)).display(name));
        else history(g,mx,my,heading,voice.isEmpty()?185:129);
        if (!voice.isEmpty()) call(g,mx,my);
        if (!feeds.showing()) {
            g.fill(159,188,350,210,0xff333b51);
            g.fill(353,188,412,210,cooldown>0?0xff414864:ACCENT);
            centered(g,tr("send"),353,412,195,WHITE);
            String placeholder=create.isEmpty()?tr("message")+" "+heading:tr("new"+create);
            String input=font.plainSubstrByWidth(draft,171,true)+(ticks%20<12?"_":" ");
            label(g,draft.isEmpty()?placeholder:input,166,195,179,draft.isEmpty()?GREY:WHITE);
        }
        if (!create.isEmpty() || ticks<errorUntil) {
            g.fill(155,47,416,65,0xff394571);
            label(g,ticks<errorUntil?error:tr("new"+create),162,52,249,WHITE);
        }
        if (cameraSettings && !consent && tvTarget==null && !card.open() && my>=24 && my<41
                && (mx>=212 && mx<238 || mx>=241 && mx<272 || mx>=275 && mx<354)) {
            g.fill(155,44,417,61,0xff080b15);
            String hint=mx<238?tr(liveTv?"tvStop":"tvStart"):mx<272?tr(chromaKey?"camRoom":"camGreen"):
                builtIn==null?tr(quality.key+"Hint"):tr("camInternal")+" · "+tr(quality.key);
            label(g,hint,160,49,252,WHITE);
        }
        if (tvTarget!=null) {
            g.fill(155,65,418,128,0xff111728);
            label(g,tr("tvPublic"),161,71,251,WHITE);
            label(g,"TV   "+tvTarget.toShortString()+"   /   "+tr("tvSilent"),161,85,251,GREY);
            g.fill(161,101,282,122,0xffbe354b);
            g.fill(286,101,411,122,0xff414965);
            centered(g,tr("tvStart"),161,282,107,WHITE);
            centered(g,tr("tvCancel"),286,411,107,WHITE);
        }
        if (consent) {
            g.fill(155,65,418,128,0xff111728);
            label(g,tr("allowMic"),161,71,251,WHITE);
            label(g,tr("allowInfo"),161,85,251,GREY);
            g.fill(161,101,282,122,0xff168768);
            g.fill(286,101,411,122,0xff414965);
            centered(g,tr("enableMic"),161,282,107,WHITE);
            centered(g,tr("noMic"),286,411,107,WHITE);
        }
        if (!card.open() && mx>=6 && mx<37) {
            int index=rail+(my-52)/26;
            String hint=my>=188 && my<210?tr("addServer"):my>=25 && my<44?tr("dm"):
                my>=52 && my<182 && index<guilds.size()?guilds.get(index).name():"";
            if (!hint.isEmpty()) {
                g.fill(38,my-7,49+font.width(hint),my+9,0xff080b15);
                label(g,hint,43,my-3,125,WHITE);
            }
        }
        if (card.open()) {
            g.fill(4,21,420,216,0xbb080b15);
            g.pose().pushMatrix();
            g.pose().translate(PROFILE_X,PROFILE_Y);
            card.render(g,ticks);
            g.pose().popMatrix();
        }
    }

    void click(double x,double y) {
        if (!available()) return;
        if (card.open()) { card.click(x-PROFILE_X,y-PROFILE_Y); return; }
        if (tvTarget!=null) {
            if (visible && camera!=null && cameraAvailable() && mc.isWindowActive()
                    && x>=161 && x<282 && y>=101 && y<122)
                command("tvStart",Long.toString(tvTarget.asLong()),voice);
            tvTarget=null;
            return;
        }
        if (consent) {
            consent=false;
            if (visible && !voice.isEmpty() && !controls.blocked() && mc.isWindowActive()
                    && x>=161 && x<282 && y>=101 && y<122 && checkMic(true)) {
                automatic=true;
                audio.activate();
            }
            return;
        }
        UUID self=accountId;
        if (x>=39 && x<SIDE && y>=184 && y<216) {
            card.show(self,mc.player.getGameProfile().name(),profile(self),true);
            return;
        }
        if (x>=212 && x<238 && y>=24 && y<41 && cameraAvailable()) { selectTv(); return; }
        if (!voice.isEmpty() && x>=241 && x<272 && y>=24 && y<41 && cameraAvailable()) {
            chromaKey=!chromaKey;
            return;
        }
        if (!voice.isEmpty() && x>=275 && x<354 && y>=24 && y<41 && cameraAvailable()) {
            if (builtIn!=null) { notice("camInternal"); return; }
            quality=quality.next();
            if (camera!=null) camera.restartScan();
            return;
        }
        if (feeds.any() && x>=357 && x<413 && y>=24 && y<41) { feeds.toggle(); return; }
        if (x>=SIDE && x<420 && y>=21 && y<HEADER && selected.startsWith("@")) {
            UUID peer=UUID.fromString(selected.substring(1));
            var online=mc.getConnection().getPlayerInfo(owner(peer));
            if (online!=null) card.show(peer,online.getProfile().name(),profile(peer),self.equals(peer));
            return;
        }
        if (x>=6 && x<37) {
            if (y>=25 && y<44) chooseGuild(null);
            else if (y>=52 && y<182) {
                int index=rail+(int)(y-52)/26;
                if (index<guilds.size()) chooseGuild(guilds.get(index));
            } else if (y>=188 && y<210) { create="guild"; draft=""; if (feeds.showing()) feeds.toggle(); }
            return;
        }
        if (x>=42 && x<148 && y>=FIRST && y<FIRST+COUNT*ROW) {
            int index=list+(int)(y-FIRST)/ROW;
            var options=navigation();
            if (index>=options.size()) return;
            var entry=options.get(index);
            if (entry.id.isEmpty()) {
                if (group()!=null && group().owner()!=null && x>=130) {
                    create=entry.voice?"audio":"text";
                    draft="";
                    if (feeds.showing()) feeds.toggle();
                }
            } else if (entry.voice) joinVoice(entry);
            else select(entry.id);
            return;
        }
        int yCall=controlsY();
        int bar=yCall-31;
        if (!voice.isEmpty() && x>=SIDE && x<420) {
            if (y>=bar && y<bar+17) {
                if (x>=159 && x<213) padsOpen=!padsOpen;
                if (x>=215 && x<255) controls.mute();
                if (x>=257 && x<307) controls.deafen();
                if (controls.blocked()) {
                    stopInput();
                }
                if (controls.deaf()) {
                    speaking.clear();
                    audio.close();
                }
                return;
            }
            if (padsOpen && y>=bar-33 && y<bar) {
                if (!controls.blocked() && x>=159 && x<415 && y>=bar-18 && checkMic(true)) pads.trigger((int)(x-159)/64);
                return;
            }
        }
        if (!voice.isEmpty() && !heard.isEmpty() && y>=yCall-14 && y<yCall) {
            if (x>=158 && x<174) speakerIndex=Math.floorMod(speakerIndex-1,heard.size());
            else if (x>=252 && x<268) speakerIndex=(speakerIndex+1)%heard.size();
            else if (x>=268 && x<373) { adjusting=true; move(x); }
            else if (x>=373 && x<416) audio.toggleVolume(heard.get(speakerIndex));
            return;
        }
        if (!voice.isEmpty() && y>=yCall && y<yCall+20) {
            if (!controls.blocked() && visible && mc.isWindowActive()) {
                if (x>=159 && x<279 && !checkMic(true)) return;
                if (x>=159 && x<238 && !automatic) audio.press();
                if (x>=240 && x<279) {
                    boolean ask=!automatic;
                    stopInput();
                    padsOpen=false;
                    consent=ask;
                }
            }
            if (x>=283 && x<362) toggleCamera();
            if (x>=366 && x<412) {
                stopCamera();
                feeds.clear();
                audio.close();
                voice="";
                resetSpeakers();
                command("voice","","");
            }
            return;
        }
        if (feeds.showing()) {
            if (x>=SIDE && x<420 && y>=HEADER && y<176) feeds.click(x,y);
            return;
        }
        if (x>=353 && x<412 && y>=188 && y<210) { send(); return; }
        if (x>=156 && x<416 && y>=49 && y<(voice.isEmpty()?185:129)
                && (y>=65 || create.isEmpty() && ticks>=errorUntil)) {
            int header=49+((int)y-49)/12*12;
            var message=authors.get(header);
            if (message==null && x>=160 && x<177 && y<header+5) message=authors.get(header-12);
            if (message!=null) card.show(message.sender(),message.name(),profile(message.sender()),self.equals(message.sender()));
        }
    }


    void scroll(double x,double y,int delta) {
        if (card.open()) return;
        int bottom=controlsY();
        if (automatic && x>=159 && x<279 && y>=bottom && y<bottom+20) {
            audio.adjust(delta);
            return;
        }
        if (padsOpen && x>=159 && x<415 && y>=bottom-49 && y<bottom-31) {
            pads.cycle((int)(x-159)/64,delta);
            return;
        }
        if (!voice.isEmpty() && !heard.isEmpty() && x>=268 && x<416 && y>=bottom-14 && y<bottom) {
            if (!adjusting) audio.stepVolume(heard.get(speakerIndex),delta);
            return;
        }
        if (x<39) rail=Math.clamp(rail+delta,0,Math.max(0,guilds.size()-5));
        else if (x<SIDE) list=Math.clamp(list+delta,0,Math.max(0,navigation().size()-COUNT));
        else scroll+=delta*3;
    }

    boolean cancel() {
        if (tvTarget!=null) { tvTarget=null; return true; }
        if (consent) { consent=false; return true; }
        if (card.open()) { card.close(); return true; }
        if (create.isEmpty()) return false;
        create=draft="";
        return true;
    }
}
