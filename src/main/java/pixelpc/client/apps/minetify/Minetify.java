package pixelpc.client.apps.minetify;

import pixelpc.client.VoiceAudio;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Util;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import pixelpc.MusicFrame;
import pixelpc.MusicRange;
import pixelpc.Hardware;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import pixelpc.Control;

public final class Minetify {
    public static final Minetify INSTANCE=new Minetify();
    private static final int GREEN=0xff56ed9f, WHITE=0xfff5fff9, GREY=0xffa4bdb4, DARK=0xff10181c;
    private static final UUID LOCAL=new UUID(0,0);
    private final Path folder=FabricLoader.getInstance().getGameDir().resolve("minetify");
    private final VoiceAudio headphones=new VoiceAudio(AudioTrack.FORMAT);
    private final VoiceAudio speakers=new VoiceAudio(new javax.sound.sampled.AudioFormat(16000,16,2,true,false));
    private boolean sharing;
    private final Releases releases=new Releases();
    private final Equalizer eq=new Equalizer();
    private int page;
    private void adjust(double x,double y) {
        if (x>=69 && x<304 && y>=96 && y<137) {
            eq.set((int)(x-69)/47,Math.round((float)(116-y)*.6f));
        }
    }
    boolean canDrag() { return page==2 && confirm==null && deletion==null; }
    void drag(double x,double y) {
        if (page==2 && confirm==null && deletion==null) adjust(x,y);
    }
    private Releases.Row deletion;
    private AudioTrack confirm;
    private String publicationTitle;
    private static String tr(String key) { return Releases.tr(key); }
    void leave() {
        page=0;
        releases.reset();
        releases.rows.clear();
        confirm=null;
        deletion=null;
    }
    public void releasePacket(pixelpc.TrackPacket p) { releases.receive(p,this); }
    public java.util.concurrent.CompletableFuture<Boolean> publishStudio(String title,byte[] pcm) {
        if (confirm!=null || deletion!=null) return java.util.concurrent.CompletableFuture.completedFuture(false);
        return releases.publishStudio(title,pcm);
    }
    void worldSong(Releases.Row row,byte[] data) {
        stop();
        anchor();
        song=new AudioTrack(row.title(),null,null,-2);
        eq.reset();
        audio=new AudioTrack.DecoderTask(data);
        info=row.author();
        playing=true;
    }
    private void requestPublish() {
        if (song==null || song.path()==null || audio==null || !audio.done || audio.failed ||
                audio.length<=0 || audio.length>pixelpc.TrackStore.MAX/1600) {
            releases.status=tr("limit");
            return;
        }
        publicationTitle=song.title().replaceFirst("[.][^.]+$","").replace('|',' ').replace('§',' ').strip();
        if (publicationTitle.length()>48) publicationTitle=publicationTitle.substring(0,48);
        confirm=song;
    }
    private BlockPos monitor, origin;
    private ResourceKey<Level> dimension;
    private final java.util.Map<UUID,BlockPos> sources=new java.util.HashMap<>();

    void desktop(BlockPos pos) {
        monitor=pos.immutable();
    }

    private void anchor() {
        origin=monitor;
        dimension=Minecraft.getInstance().level.dimension();
    }

    private List<AudioTrack> tracks=List.of();
    private AudioTrack song;
    private AudioTrack.DecoderTask audio;
    private int offset;
    private double volume=.65;
    private boolean playing;
    private static final String FORMATS="MP3 WAV FLAC OGG M4A AAC OPUS";
    private String info=FORMATS;
    private boolean missing;
    private java.util.concurrent.CompletableFuture<Void> download;

    void refresh() {
        try {
            tracks=AudioTrack.library(folder);
            offset=Math.max(0,tracks.indexOf(song)-1);
            scroll(0);
            missing=AudioCodecs.WINDOWS && !java.nio.file.Files.isRegularFile(AudioCodecs.binary(folder));
            if (song==null) info=FORMATS;
        } catch (IOException e) { info="Folder error"; }
    }
    boolean scroll(double delta) {
        if (page==2) return true;
        if (page==1) {
            releases.offset=Math.clamp(releases.offset-(int)Math.signum(delta),0,Math.max(0,releases.rows.size()-4));
            return true;
        }
        offset=Math.clamp(offset-(int)Math.signum(delta),0,Math.max(0,tracks.size()-4));
        return true;
    }
    public void disconnect() {
        leave();
        sharing=false;
        sources.clear();
        speakers.close();
        stop();
    }
    public void output(String state) {
        if (sharing && state.equals("lost")) playing=false;
        sharing=state.equals("on");
        if (state.equals("off")) anchor();
        info=sharing?"Live • "+MusicRange.RADIUS+"m":state.equals("missing")?"No speakers < 3m":"Private";
        headphones.close();
    }
    private static double roomGain(Minecraft mc,BlockPos source) {
        double distance=mc.player.position().distanceTo(source.getCenter());
        if (distance>=MusicRange.RADIUS || mc.level==null) return 0;
        var hit=mc.level.clip(new net.minecraft.world.level.ClipContext(
            mc.player.getEyePosition(),source.getCenter(),
            net.minecraft.world.level.ClipContext.Block.COLLIDER,
            net.minecraft.world.level.ClipContext.Fluid.NONE,mc.player));
        boolean wall=hit.getType()==net.minecraft.world.phys.HitResult.Type.BLOCK
            && !hit.getBlockPos().equals(source);
        return mc.options.getFinalSoundSourceVolume(SoundSource.RECORDS)*MusicRange.gain(distance,wall);
    }

    public void receive(Minecraft mc,MusicFrame packet) {
        if (mc.player==null || packet.pcm().length!=MusicFrame.SIZE) return;
        if (!mc.player.getUUID().equals(packet.sender()) && mc.isBlocked(packet.sender())) return;
        double gain=roomGain(mc,packet.source());
        if (gain>0) {
            sources.put(packet.sender(),packet.source());
            var delta=packet.source().getCenter().subtract(mc.player.position());
            speakers.play(packet.sender(),MusicRange.stereo(packet.pcm(),gain,delta.x,delta.z,mc.player.getYRot()));
        }
    }
    private void stop() {
        if (audio!=null) audio.close();
        audio=null;
        song=null;
        playing=false;
        headphones.close();
    }
    private void start(int i) {
        anchor();
        select(i);
    }
    private void select(int i) {
        if (tracks.isEmpty()) return;
        i=Math.floorMod(i,tracks.size());
        if (missing && tracks.get(i).needsCodec()) {
            stop();
            info="Click Get FFmpeg";
            return;
        }
        if (audio!=null) audio.close();
        song=tracks.get(i);
        eq.reset();
        audio=new AudioTrack.DecoderTask(song);
        playing=true;
        headphones.resetFailure();
        info=song.radio()!=null?"LIVE":song.demo()>=0?"Mine-OS":"Local";
        if (i<offset || i>=offset+4) offset=Math.max(0,i-2);
        scroll(0);
    }
    void toggle() {
        if (song==null || audio.failed) start(Math.max(0,tracks.indexOf(song)));
        else {
            playing=!playing;
            if (playing && !sharing) anchor();
        }
    }
    public void tick(Minecraft mc) {
        releases.tick();
        if (download!=null && download.isDone()) {
            download=null;
            refresh();
            info=AudioCodecs.status;
        }
        if (mc.player==null || mc.level==null) return;
        sources.entrySet().removeIf(entry->{
            if (!speakers.active(entry.getKey())) return true;
            if (entry.getValue().closerToCenterThan(mc.player.position(),MusicRange.RADIUS)) return false;
            speakers.silence(entry.getKey());
            return true;
        });
        if (!playing) return;
        if (!sharing && (dimension!=mc.level.dimension() || !mc.level.hasChunkAt(origin)
                || !Hardware.usable(mc.level.getBlockState(origin)))) {
            stop();
            return;
        }
        byte[] frame=audio.poll();
        if (frame==null) {
            if (!audio.done) return;
            if (audio.failed || song.radio()!=null) {
                info=audio.failed?"Read error":"Stream ended";
                playing=false;
                audio.close();
                audio=null;
                song=null;
                return;
            }
            if (song.demo()==-2) { stop(); return; }
            int next=tracks.indexOf(song)+1;
            if (next>=tracks.size() || tracks.get(next).radio()!=null
                    || (tracks.get(next).demo()<0)!=(song.demo()<0)) { stop(); return; }
            select(next);
            return;
        }
        frame=eq.apply(frame);
        if (sharing) {
            if (!ClientPlayNetworking.canSend(MusicFrame.TYPE)) { output("lost"); return; }
            ClientPlayNetworking.send(new MusicFrame(LOCAL,net.minecraft.core.BlockPos.ZERO,AudioTrack.mix(frame,volume,true)));
            return;
        }
        double gain=roomGain(mc,origin);
        if (gain<=0) {
            headphones.silence(LOCAL);
            return;
        }
        headphones.play(LOCAL,AudioTrack.mix(frame,volume*gain,false));
        if (headphones.failed()) info="Audio error";
    }

    void click(double x,double y) {
        if (x<64 || x>=311 || y<25 || y>=211) return;
        if (confirm!=null || deletion!=null) {
            if (y>=132 && y<153 && x>=72 && x<183) {
                if (deletion!=null) releases.remove(deletion);
                else if (confirm==song && audio!=null) {
                    page=1;
                    releases.publish(publicationTitle,audio);
                } else releases.status=tr("limit");
            }
            confirm=null;
            deletion=null;
            return;
        }
        if (y>=77 && y<95) {
            if (releases.busy()) {
                if (x<129) { releases.reset(); page=0; }
                return;
            }
            releases.status="";
            if (x<129) page=0;
            else if (x<191) { page=1; releases.list(); }
            else if (x<273) requestPublish();
            else page=2;
            return;
        }
        if (y>=95 && y<155 && page!=0) {
            if (page==2) {
                if (y>=140 && x>=69 && x<305) eq.preset((int)(x-69)/59);
                else adjust(x,y);
            } else if (page==1 && !releases.busy()) {
                int i=releases.offset+(int)(y-95)/15;
                if (i<releases.rows.size()) {
                    var row=releases.rows.get(i);
                    if (x>=285 && row.mine()) deletion=row;
                    else releases.play(row);
                }
            }
            return;
        }
        if (missing && releases.status.isEmpty() && song==null && y>=61 && y<76 && x>=115 && x<230 && download==null) {
            download=AudioCodecs.install(folder);
        } else if (y<47) {
            if (x>=280) refresh();
            else if (x>=223) { refresh(); Util.getPlatform().openPath(folder); }
        } else if (y>=95 && y<155) {
            int i=offset+(int)(y-95)/15;
            if (i>=tracks.size()) return;
            if (tracks.get(i).equals(song)) toggle();
            else start(i);
        } else if (y>=158 && y<175 && audio!=null && song.radio()==null) {
            eq.reset();
            audio.cursor=(int)(audio.length*Math.clamp((x-72)/230,0,0.9999));
        } else if (y>=179 && y<204) {
            if (x<98) start(tracks.indexOf(song)-1);
            else if (x<129) toggle();
            else if (x<159) start(tracks.indexOf(song)+1);
            else if (x>=162 && x<223 && ClientPlayNetworking.canSend(Control.TYPE)) {
                ClientPlayNetworking.send(new Control("speakers",sharing?"off":"on",""));
                info="Connecting...";
            }
            else if (x>=226) volume=Math.clamp((x-230)/70,0,1);
        }
    }

    private static String time(int frames) {
        int seconds=frames/20;
        return seconds/60+":"+(seconds%60<10?"0":"")+seconds%60;
    }
    public void taskbarClick() { if (song!=null) toggle(); }
    public void taskbar(GuiGraphicsExtractor g,boolean hover) {
        if (song==null) return;
        g.fill(247,222,284,238,0xff163732);
        var font=Minecraft.getInstance().font;
        if (hover) {
            String title=font.plainSubstrByWidth(song.title(),190);
            int left=265-font.width(title)/2;
            g.fill(left-5,199,left+font.width(title)+5,217,0xff163732);
            g.text(font,title,left,204,0xffd6fff0,false);
        }
        for (int i=0;i<3;i++) g.fill(271+i*3,i==1?225:229,273+i*3,235,playing?GREEN:0xff819e92);
        g.text(Minecraft.getInstance().font,playing?"II":">",256,226,GREEN,false);
        if (sharing) g.fill(266,224,269,227,GREEN);
    }
    void render(GuiGraphicsExtractor g,int mx,int my) {
        var f=Minecraft.getInstance().font;
        String title=song==null?"Minetify":song.title();
        int accent=0xff000000 | (title.hashCode()&0x7f7f7f) | 0x508080;
        g.fill(64,25,311,211,DARK);
        g.fill(64,25,311,77,0xff15332f);
        g.fill(72,33,108,69,accent);
        for (int i=0;i<7;i++) {
            int h=3+((title.hashCode()>>i*3)&7);
            g.fill(76+i*4,51-h,78+i*4,51+h,DARK);
        }
        g.text(f,f.plainSubstrByWidth(title,180),116,50,WHITE,false);
        String progress=audio==null || song.radio()!=null?"":"   "+time(audio.cursor)+" / "+time(audio.length);
        if (!releases.status.isEmpty()) g.text(f,f.plainSubstrByWidth(releases.status,188),116,63,GREEN,false);
        else if (missing && song==null) g.text(f,AudioCodecs.status,116,63,GREEN,false);
        else g.text(f,f.plainSubstrByWidth(info+progress,188),116,63,GREY,false);
        g.text(f,"Library  "+tracks.size(),116,33,GREEN,false);
        g.text(f,"Folder",232,33,WHITE,false);
        g.text(f,"[R]",283,33,GREEN,false);
        int[] edges={68,129,191,273,308};
        String[] tabs={tr("local"),tr("world"),tr("publish"),"EQ"};
        for (int i=0;i<4;i++) {
            boolean active=i==page && i<2 || page==2 && i==3;
            g.fill(edges[i],78,edges[i+1]-2,93,active?0xff235442:0xff203232);
            g.text(f,f.plainSubstrByWidth(tabs[i],edges[i+1]-edges[i]-6),edges[i]+3,81,active?GREEN:WHITE,false);
        }
        if (confirm!=null || deletion!=null) {
            g.text(f,tr(deletion==null?"ask":"delete"),73,99,WHITE,false);
            g.text(f,f.plainSubstrByWidth(deletion==null?publicationTitle:deletion.title(),222),73,115,GREEN,false);
            g.fill(72,132,183,153,0xff286247);
            g.fill(188,132,301,153,0xff324342);
            g.text(f,tr("yes"),80,138,WHITE,false);
            g.text(f,tr("no"),197,138,WHITE,false);
        } else if (page==2) {
            String[] labels={"80","300","1k","3k","9k"};
            for (int i=0;i<5;i++) {
                int x=69+47*i, y=116-Math.round(eq.db[i]/.6f);
                g.fill(x+6,96,x+9,137,0xff43514e);
                g.fill(x+2,y-1,x+13,y+2,GREEN);
                g.text(f,labels[i],x+16,100,WHITE,false);
                g.text(f,(eq.db[i]>0?"+":"")+eq.db[i],x+16,120,GREEN,false);
            }
            for (int i=0;i<4;i++) {
                int x=69+59*i;
                boolean active=java.util.Arrays.equals(eq.db,Equalizer.PRESETS[i]);
                g.fill(x,140,x+56,155,active?0xff235442:0xff203232);
                g.text(f,tr("eq"+i),x+4,143,active?GREEN:WHITE,false);
            }
        } else if (page==1) {
            for (int i=0;i<4 && i+releases.offset<releases.rows.size();i++) {
                var row=releases.rows.get(i+releases.offset);
                int y=95+i*15;
                if (my>=y && my<y+15) g.fill(69,y,305,y+14,0xff233635);
                g.text(f,f.plainSubstrByWidth(row.title(),125),72,y+3,WHITE,false);
                g.text(f,f.plainSubstrByWidth(row.author(),78),202,y+3,GREEN,false);
                if (row.mine()) g.text(f,"[x]",286,y+3,GREY,false);
            }
        } else for (int row=0;row<4 && row+offset<tracks.size();row++) {
            int y=95+15*row;
            var item=tracks.get(row+offset);
            boolean active=item.equals(song);
            if (active || (mx>=69 && mx<306 && my>=y && my<y+15)) g.fill(69,y,305,y+14,0xff233635);
            g.text(f,""+(row+offset+1),73,y+3,GREY,false);
            g.text(f,f.plainSubstrByWidth(item.title(),165),96,y+3,active?GREEN:WHITE,false);
            g.text(f,item.radio()!=null?"LIVE":item.demo()>=0?"DEMO":"FILE",270,y+3,GREY,false);
        }
        g.fill(72,164,302,167,0xff43514e);
        if (audio!=null && audio.length>0) g.fill(72,164,72+(int)(230.0*audio.cursor/audio.length),167,GREEN);
        g.fill(99,179,128,203,GREEN);
        g.text(f,"|<",78,187,WHITE,false);
        g.text(f,playing?"II":">",110,187,DARK,false);
        g.text(f,">|",139,187,WHITE,false);
        g.fill(162,179,223,203,sharing?GREEN:0xff253538);
        g.text(f,sharing?"ON AIR":"Speakers",168,187,sharing?DARK:WHITE,false);
        g.fill(230,189,301,193,0xff485653);
        g.fill(230,189,230+(int)(volume*71),193,WHITE);
        g.fill(228+(int)(volume*70),186,233+(int)(volume*70),196,GREEN);
    }
}
