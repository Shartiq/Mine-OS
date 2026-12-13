package pixelpc.client;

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
    private final VoiceAudio audio=new VoiceAudio();
    private final List<Rooms.Guild> guilds=new ArrayList<>();
    private final List<Minecord.Message> messages=new ArrayList<>();
    private final Set<String> unread=new HashSet<>();
    private final int station;
    private final net.minecraft.core.BlockPos monitor;
    private final CameraFeeds feeds;
    private MonitorCamera camera;
    private int cameraWait;
    private String guild="", selected="", voice="", roster="", draft="", create="", error="";
    private boolean joined, active, visible, pending, newMessage;
    private int rail, list, scroll, ticks, cooldown, errorUntil;
    private record Entry(String id,String label,boolean voice) {}
    private record Row(String text,int color,Minecord.Message author) {}
    private final Map<UUID,MineProfile> profiles=new HashMap<>();
    private final Map<Integer,Minecord.Message> authors=new HashMap<>();
    private final ProfileTextures textures=new ProfileTextures();
    private final ProfileCard card;
    void dispose() { feeds.clear(); textures.trim(0); }
    private static final MineProfile OFFLINE=MineProfile.DEFAULT.forViewer(false);
    private MineProfile profile(UUID id) {
        return profiles.getOrDefault(id,mc.player!=null && mc.player.getUUID().equals(id)?MineProfile.DEFAULT:OFFLINE);
    }
    boolean nextField() {
        if (!card.open()) return false;
        card.next();
        return true;
    }

    MinecordPanel(Minecraft mc,net.minecraft.core.BlockPos pos) {
        this.mc=mc;
        this.font=mc.font;
        monitor=pos.immutable();
        station=Minecord.station(pos);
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
        return mc.player!=null && profile(mc.player.getUUID()).presence()!=MineProfile.DND
            && (newMessage || !unread.isEmpty());
    }
    String text() { return card.open()?card.text():draft; }
    void text(String value) { if (card.open()) card.text(value); else draft=value; }
    int limit() { return card.open()?card.limit():create.isEmpty()?Minecord.LIMIT:16; }

    void focus(boolean show) {
        visible=show;
        if (show) newMessage=false;
        else { audio.release(); stopCamera(); feeds.clear(); }
    }

    void open(boolean show) {
        if (active!=show && joined) command("presence",show?"on":"off","");
        active=show;
        if (!active) {
            stopCamera();
            feeds.clear();
            card.close();
            if (!voice.isEmpty()) command("voice","","");
            voice="";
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
        card.tick();
        feeds.expire(ticks);
        if (cameraWait>0 && --cameraWait==0) { command("camera","off",""); notice("camError"); }
        if (camera!=null) cameraTick();
        textures.trim(64);
        if (cooldown>0) cooldown--;
        if (!active || voice.isEmpty()) return;
        if (!mc.isWindowActive() || !available()) {
            audio.release();
            return;
        }
        for (byte[] frame;(frame=audio.poll())!=null;)
            ClientPlayNetworking.send(new Voice(mc.player.getUUID(),voice,frame));
    }
    void release() { audio.release(); }

    private void notice(String key) {
        error=tr(key);
        errorUntil=ticks+65;
    }
    private boolean cameraAvailable() {
        return visible && active && !voice.isEmpty() && available() && mc.level!=null
            && Hardware.hasWebcam(mc.level.getBlockState(monitor))
            && ClientPlayNetworking.canSend(VideoFrame.TYPE);
    }
    private void stopCamera() {
        if (camera!=null || cameraWait>0) command("camera","off","");
        cameraWait=0;
        camera=null;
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
            camera.scan();
            if (ticks%3!=0 || !camera.ready()) return;
            var packet=new VideoFrame(mc.player.getUUID(),voice,camera.capture());
            feeds.add(packet,ticks);
            ClientPlayNetworking.send(packet);
        } catch (RuntimeException e) {
            stopCamera();
            notice("camError");
            System.getLogger("Minecord").log(System.Logger.Level.WARNING,"Webcam render failed",e);
        }
    }
    void receive(VideoFrame packet) {
        if (visible && active && !voice.isEmpty() && voice.equals(packet.channel()) && available()
                && packet.pixels().length==VideoFrame.SIZE && !mc.isBlocked(packet.sender()))
            feeds.add(packet,ticks);
    }

    void receive(Voice packet) {
        if (active && !voice.isEmpty() && voice.equals(packet.channel()) && available()
                && !mc.isBlocked(packet.sender()) && packet.pcm().length==Voice.SIZE) audio.play(packet);
    }

    void receive(Minecord.Message msg) {
        if (!joined || !available() || mc.isBlocked(msg.sender())) return;
        if (messages.size()==Minecord.HISTORY) messages.removeFirst();
        messages.add(msg);
        newMessage=!visible;
    }

    void receive(Control packet) {
        String id=packet.target(), value=packet.value();
        switch (packet.action()) {
            case "profile" -> {
                try {
                    UUID who=UUID.fromString(id);
                    var updated=MineProfile.decode(value);
                    profiles.put(who,updated);
                    if (who.equals(card.id) && !who.equals(mc.player.getUUID())) card.refresh(updated);
                }
                catch (IllegalArgumentException ignored) {}
            }
            case "profileSaved" -> { if (card.open() && mc.player.getUUID().equals(card.id)) card.close(); }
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
                    guilds.add(new Rooms.Guild(parts[0],parts[1],parts[2].equals("1")?mc.player.getUUID():null,channels));
                }
                if (selected.isEmpty() && !guilds.isEmpty()) guild=guilds.getFirst().id();
            }
            case "selected" -> {
                selected=id;
                pending=false;
                unread.remove(id);
                messages.clear();
                draft="";
                scroll=0;
            }
            case "unread" -> {
                try { if (!mc.isBlocked(UUID.fromString(id))) unread.add("@"+id); }
                catch (IllegalArgumentException ignored) {}
            }
            case "camera" -> {
                boolean requested=cameraWait>0;
                cameraWait=0;
                if (id.equals("on")) {
                    if (requested && voice.equals(value) && cameraAvailable()) {
                        feeds.reveal();
                        camera=new MonitorCamera(mc,monitor);
                    } else command("camera","off","");
                } else {
                    camera=null;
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
                stopCamera();
                feeds.clear();
                audio.close();
                if (!active && !id.isEmpty()) { command("voice","",""); return; }
                voice=id;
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
                        list=Math.max(0,group.channels().size()-8);
                        for (var c:group.channels()) if (c.name().equals(value) && !c.voice()) select(c.id());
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
                if (!mc.isBlocked(profile.id())) out.add(new Entry("@"+profile.id(),profile.name(),false));
            }
            out.sort(Comparator.comparing(Entry::label));
        }
        return out;
    }

    private void select(String id) {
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

    void render(GuiGraphicsExtractor g,int mx,int my) {
        g.fill(9,25,311,211,0xff242735);
        g.fill(9,25,37,211,0xff141622);
        g.fill(37,25,119,211,0xff1b1e2c);
        if (!available()) { label(g,tr("offline"),17,45,286,WHITE); return; }
        g.fill(12,29,34,48,guild.isEmpty()?ACCENT:0xff363b52);
        label(g,"DM",16,35,18,WHITE);
        if (!unread.isEmpty()) g.fill(29,27,35,33,0xffff6979);
        for (int i=0;i<5 && rail+i<guilds.size();i++) {
            var item=guilds.get(rail+i);
            int y=52+i*26;
            g.fill(12,y,34,y+22,item.id().equals(guild)?ACCENT:0xff33384b);
            label(g,item.name(),17,y+7,13,WHITE);
        }
        g.fill(12,185,34,206,0xff24463f);
        label(g,"+",20,191,12,GREEN);
        var group=group();
        label(g,group==null?tr("dm"):group.name(),42,32,74,WHITE);
        var options=entries();
        list=Math.clamp(list,0,Math.max(0,options.size()-8));
        String heading="";
        for (var entry:options) if (entry.id.equals(selected)) heading=entry.label;
        for (int i=0;i<8 && i+list<options.size();i++) {
            var entry=options.get(i+list);
            int y=46+i*17;
            boolean chosen=entry.id.equals(selected) || entry.id.equals(voice);
            if (chosen || mx>=39 && mx<118 && my>=y && my<y+17)
                g.fill(39,y,117,y+16,chosen?0xff414965:0xff30364d);
            if (entry.id.startsWith("@")) {
                var contact=profile(UUID.fromString(entry.id.substring(1)));
                g.fill(41,y+2,53,y+14,ProfileCard.COLORS[contact.color()]);
                textures.draw(g,contact.avatar(),41,y+2,12,12);
                g.fill(49,y+10,55,y+16,0xff141622);
                g.fill(50,y+11,54,y+15,ProfileCard.DOT[contact.presence()]);
                label(g,entry.label,57,y+4,54,chosen?WHITE:GREY);
            } else label(g,entry.label,43,y+4,70,entry.voice?GREEN:chosen?WHITE:GREY);
            if (unread.contains(entry.id)) g.fill(111,y+4,116,y+9,0xfffa6178);
        }
        if (group!=null && group.owner()!=null) {
            g.fill(40,186,76,206,0xff343853);
            g.fill(78,186,116,206,0xff24463f);
            label(g,"+ #",48,192,24,WHITE);
            label(g,"+ >",87,192,24,GREEN);
        } else label(g,"PC-"+station,43,192,72,GREY);
        g.fill(119,25,311,44,0xff2e3243);
        if (selected.startsWith("@") && !heading.isEmpty()) {
            var peer=profile(UUID.fromString(selected.substring(1)));
            if (!peer.name().isEmpty()) heading="@"+heading+"  "+peer.name();
        }
        label(g,heading,126,31,feeds.any()?73:115,WHITE);
        if (feeds.any()) {
            g.fill(201,27,243,42,0xff414965);
            label(g,tr(feeds.showing()?"camChat":"camView"),204,31,37,WHITE);
        }
        int accent=ProfileCard.COLORS[profile(mc.player.getUUID()).color()];
        g.fill(245,27,308,42,0xff181d30);
        g.fill(248,30,257,39,accent);
        textures.draw(g,profile(mc.player.getUUID()).avatar(),248,30,9,9);
        label(g,ProfileCard.label("title"),261,31,46,WHITE);
        authors.clear();
        boolean inCall=!voice.isEmpty();
        int bottom=inCall?147:183;
        List<Row> rows=new ArrayList<>();
        for (var message:messages) {
            var p=profile(message.sender());
            String author=p.name().isBlank()?message.name()+"  /  PC-"+message.station():
                font.plainSubstrByWidth(p.name(),66)+"  @"+message.name();
            rows.add(new Row(author,ProfileCard.COLORS[p.color()],message));
            String rest=message.text();
            while (!rest.isEmpty()) {
                String piece=font.plainSubstrByWidth(rest,174);
                if (piece.isEmpty()) break;
                rows.add(new Row(piece,WHITE,null));
                rest=rest.substring(piece.length());
            }
        }
        if (rows.isEmpty()) label(g,tr("empty"),126,55,177,GREY);
        int visible=(bottom-48)/10;
        scroll=Math.clamp(scroll,0,Math.max(0,rows.size()-visible));
        int end=rows.size()-scroll;
        int y=48;
        for (int i=Math.max(0,end-visible);i<end;i++,y+=10) {
            var row=rows.get(i);
            if (row.author!=null) {
                authors.put(y,row.author);
                if (mx>=124 && mx<306 && my>=y && my<y+10) g.fill(124,y-1,306,y+9,0xff393f55);
                var author=profile(row.author.sender());
                g.fill(125,y,134,y+9,row.color);
                textures.draw(g,author.avatar(),125,y,9,9);
                g.fill(131,y+6,135,y+10,ProfileCard.DOT[author.presence()]);
            }
            label(g,row.text,row.author==null?126:136,y,row.author==null?179:170,row.color);
        }
        if (scroll>0) g.fill(307,48,309,60,ACCENT);
        if (feeds.showing()) feeds.render(g);
        if (inCall) {
            g.fill(120,146,311,184,0xff172d30);
            String room="";
            for (var server:guilds) for (var c:server.channels()) if (voice.equals(c.id())) room=c.name();
            label(g,audio.failed?tr("audioError"):room+" / "+roster,126,149,180,GREEN);
            g.fill(124,161,236,181,audio.talking()?0xff229a79:0xff385255);
            label(g,audio.talking()?tr("talking"):tr("hold"),127,167,106,WHITE);
            g.fill(239,161,279,181,camera!=null?0xffb44054:0xff39466d);
            label(g,camera!=null?"CAM -":cameraWait>0?"...":"CAM +",244,167,33,WHITE);
            g.fill(282,161,306,181,0xffb44054);
            label(g,"x",291,167,10,WHITE);
        }
        g.fill(124,186,265,206,0xff40455a);
        g.fill(267,186,307,206,cooldown>0?0xff43465b:ACCENT);
        label(g,"Enter",273,192,32,WHITE);
        label(g,font.plainSubstrByWidth(draft,121,true)+(ticks%20<12?"_":" "),129,192,134,WHITE);
        if (!create.isEmpty() || ticks<errorUntil) {
            g.fill(120,45,311,65,0xff34395c);
            label(g,ticks<errorUntil?error:tr("new"+create),126,51,181,WHITE);
        }
        if (card.open()) card.render(g,ticks);
    }

    void click(double x,double y) {
        if (!available()) return;
        if (card.open()) { card.click(x,y); return; }
        UUID self=mc.player.getUUID();
        if (x>=245 && x<308 && y>=27 && y<42) {
            card.show(self,mc.player.getGameProfile().name(),profile(self),true);
            return;
        }
        if (feeds.any() && x>=201 && x<243 && y>=27 && y<42) { feeds.toggle(); return; }
        if (feeds.showing() && x>=120 && x<311 && y>=44 && y<146) { feeds.click(x,y); return; }
        if (x>=120 && x<245 && y>=25 && y<44 && selected.startsWith("@")) {
            UUID peer=UUID.fromString(selected.substring(1));
            var online=mc.getConnection().getPlayerInfo(peer);
            if (online!=null) card.show(peer,online.getProfile().name(),profile(peer),self.equals(peer));
            return;
        }
        if (x>=124 && x<306 && y>=48 && y<(voice.isEmpty()?183:146)
                && (y>=65 || create.isEmpty() && ticks>=errorUntil)) {
            var message=authors.get(48+((int)y-48)/10*10);
            if (message!=null) card.show(message.sender(),message.name(),profile(message.sender()),self.equals(message.sender()));
            return;
        }
        if (x>=12 && x<35) {
            if (y>=29 && y<48) chooseGuild(null);
            else if (y>=52 && y<182) {
                int index=rail+(int)(y-52)/26;
                if (index<guilds.size()) chooseGuild(guilds.get(index));
            } else if (y>=185 && y<207) { create="guild"; draft=""; }
        } else if (x>=39 && x<118) {
            if (y>=46 && y<182) {
                int index=list+(int)(y-46)/17;
                var items=entries();
                if (index>=items.size()) return;
                var entry=items.get(index);
                if (entry.voice) {
                    stopCamera();
                    feeds.clear();
                    audio.close();
                    command("voice",entry.id.equals(voice)?"":entry.id,"");
                } else select(entry.id);
            } else if (y>=186 && y<206 && group()!=null && group().owner()!=null) {
                create=x<77?"text":"audio";
                draft="";
            }
        } else if (x>=267 && x<307 && y>=186 && y<206) send();
        else if (!voice.isEmpty() && y>=161 && y<181) {
            if (x>=124 && x<236 && mc.isWindowActive()) audio.press();
            if (x>=239 && x<279) toggleCamera();
            if (x>=282 && x<306) {
                stopCamera();
                feeds.clear();
                audio.close();
                voice="";
                command("voice","","");
            }
        }
    }

    void scroll(double x,int delta) {
        if (card.open()) return;
        if (x<37) rail=Math.clamp(rail+delta,0,Math.max(0,guilds.size()-5));
        else if (x<119) list=Math.clamp(list+delta,0,Math.max(0,entries().size()-8));
        else scroll+=delta*3;
    }

    boolean cancel() {
        if (card.open()) { card.close(); return true; }
        if (create.isEmpty()) return false;
        create=draft="";
        return true;
    }
}
