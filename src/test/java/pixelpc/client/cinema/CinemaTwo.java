package pixelpc.client.cinema;

import java.awt.Rectangle;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.system.MemoryUtil;
import pixelpc.cinema.CinemaMedia;
import pixelpc.cinema.CinemaMessage;
import pixelpc.cinema.CinemaServer;
import pixelpc.cinema.CinemaState;
import pixelpc.cinema.ProjectorEntity;

// Two cinemas side by side, 30 blocks apart. "Host" shows a browser page in A, "Second" a page
// painted by this test in B, because only one game on this computer may contain Chromium.
// "Server" owns the world, stands between them and watches both. It also tries to open a third show.
// The page in B carries the same kind of time code without its highest bit, so every picture tells
// where it comes from. The tones differ too: 880 Hz in A, 550 Hz in B.
final class CinemaTwo {
    private static final BlockPos A=CinemaWorldTest.PROJECTOR, B=new BlockPos(42,-51,22), C=new BlockPos(27,-60,36);
    private static final long MARK=1L<<40;
    private static final int HIGH=880, LOW=550;
    private static final String[] SECOND={
        // The first room is opened to the side of the second one and to the back.
        "fill 24 -60 -2 25 -48 31 minecraft:air","fill -2 -60 30 25 -48 31 minecraft:air",
        "fill 26 -61 -2 58 -61 45 minecraft:gray_wool","fill 0 -61 30 25 -61 45 minecraft:gray_wool","fill 28 -60 -1 56 -48 -1 minecraft:black_concrete",
        "fill 34 -59 0 49 -51 0 pixelpc:cinema_screen[facing=south]","setblock 42 -51 22 pixelpc:projector[facing=north,hanging=true]",
        "setblock 32 -60 2 pixelpc:cinema_tower[facing=south,half=lower]","setblock 32 -59 2 pixelpc:cinema_tower[facing=south,half=upper]",
        "setblock 51 -60 2 pixelpc:cinema_tower[facing=south,half=lower]","setblock 51 -59 2 pixelpc:cinema_tower[facing=south,half=upper]",
        "setblock 41 -60 1 pixelpc:cinema_center[facing=south]","setblock 35 -60 1 pixelpc:cinema_sub[facing=south]",
        "setblock 30 -57 12 pixelpc:cinema_surround[facing=east]","setblock 53 -57 12 pixelpc:cinema_surround[facing=west]",
        // A small third screen behind the viewer, for the show that is one too many.
        "fill 24 -60 44 31 -56 44 pixelpc:cinema_screen[facing=north]","setblock 27 -60 36 pixelpc:projector[facing=south]"};
    private static final String MIDDLE="tp Server 27 -60 28 180 -8", NEAR_A="tp Server 21 -60 28 180 -8", NEAR_B="tp Server 33 -60 28 180 -8";

    private final CinemaWorldTest t;
    private final CinemaScripts room;
    private final CinemaParty party;
    private final CinemaClient client=CinemaClient.INSTANCE;
    private static final Minecraft mc=Minecraft.getInstance();

    CinemaTwo(CinemaWorldTest t,CinemaScripts room) { this.t=t; this.room=room; party=new CinemaParty(t,room); }

    // ---------------------------------------------------------------- what the viewer sees and hears

    private static String name(BlockPos pos) { return pos.equals(A)?"A":pos.equals(B)?"B":"C"; }
    private static final class Seen {
        final List<Long> ages=new ArrayList<>(),times=new ArrayList<>();
        int foreign,unreadable,sounds;
        double high,low;
        // A page that is silent for a moment pauses its speakers, so the best moment counts.
        float level;
        boolean playing;
        synchronized void picture(BlockPos pos,Picture p) {
            long now=System.currentTimeMillis(),code=CinemaWorldTest.timecode((x,y)->p.y.get(y*p.width+x)&255,p.width);
            times.add(now);
            if (code<=0) { unreadable++; return; }
            if ((code<MARK)!=pos.equals(B)) { foreign++; return; }
            ages.add(now-(code|MARK));
        }
        synchronized void sound(SpeakerSystem.Stream out,float[] pcm) {
            level=Math.max(level,out.level());
            playing|=out.clock()!=Long.MIN_VALUE;
            sounds++; high+=power(pcm,HIGH); low+=power(pcm,LOW);
        }
        private static double power(float[] pcm,int frequency) {
            double k=2*Math.cos(2*Math.PI*frequency/Opus.RATE),a=0,b=0;
            for (float x:pcm) { double c=x+k*a-b; b=a; a=c; }
            return a*a+b*b-k*a*b;
        }
        synchronized long gap() {
            long most=0;
            for (int i=1;i<times.size();i++) most=Math.max(most,times.get(i)-times.get(i-1));
            return times.isEmpty()?-1:Math.max(most,System.currentTimeMillis()-times.getLast());
        }
        synchronized int pictures() { return ages.size(); }
        synchronized List<Long> delays() { return List.copyOf(ages); }
    }
    private final Map<BlockPos,Seen> seen=new ConcurrentHashMap<>();
    private Seen seen(BlockPos pos) { return seen.computeIfAbsent(pos,k->new Seen()); }
    private void watch() {
        Viewer.watcher=(v,p)->seen(v.pos).picture(v.pos,p);
        Viewer.listener=(v,sound)->seen(v.pos).sound(v.sound,sound[0]);
    }

    private CinemaState state(BlockPos pos) { return client.screen(pos).state(); }
    private Viewer show(BlockPos pos) { var s=client.screen(pos); return s==null?null:client.viewer(s.state().stream); }
    private boolean watching(BlockPos pos) { return show(pos)!=null && client.screen(pos).notice==Screening.Notice.NONE; }

    private void pictures(String when,BlockPos pos,int least) {
        var s=seen(pos);
        t.check(s.pictures()>=least && s.foreign==0,when+": "+name(pos)+" shows its own page: "+CinemaParty.spread(s.delays())+", from the other page "+s.foreign+", unreadable "+s.unreadable);
    }
    private void sounds(String when,BlockPos pos) {
        var v=show(pos);
        var s=seen(pos);
        if (v==null) { t.check(false,when+": no show in "+name(pos)); return; }
        double own=pos.equals(A)?s.high:s.low,other=pos.equals(A)?s.low:s.high;
        t.check(s.sounds>20 && own>other*20,String.format(Locale.ROOT,"%s: the sound of %s is its own tone, %d blocks, %.0f times stronger than the tone of the other",when,name(pos),s.sounds,own/Math.max(1e-12,other)));
        var places=v.sound.scene.speakers().stream().map(SpeakerSystem.Speaker::id).collect(Collectors.toSet());
        t.check(places.equals(ids(pos)) && s.playing && s.level>CinemaWorldTest.TONE/20,
            when+": "+name(pos)+" plays from its own "+places.size()+" speakers, level "+s.level+", gaps "+v.sound.underruns);
    }
    private Set<Long> ids(BlockPos pos) { return state(pos).speakers.stream().map(x->x.pos().asLong()).collect(Collectors.toSet()); }

    private void measure(String name,BlockPos... shows) {
        t.step(name,100,()->{ seen.clear(); CinemaScripts.load(); room.mark(); CinemaWorldTest.measure(true); });
        t.step(name+" result",1,()->{
            CinemaWorldTest.measure(false);
            t.log("MEASURE "+name+": viewer "+CinemaWorldTest.speed()+", "+room.uploads()+", "+party.tick()+", "+CinemaScripts.load());
            int kbps=0;
            for (var pos:shows) {
                var v=show(pos);
                if (v==null) { t.check(false,name+": no show in "+name(pos)); continue; }
                kbps+=v.kbps;
                t.log("MEASURE "+name+": "+name(pos)+" "+v.width+"x"+v.height+", "+v.fps+" fps, "+v.kbps+" kbit/s, reserve "+v.delay()+" ms, decoder "+v.decoder()+", sound gaps "+v.sound.underruns);
                pictures(name,pos,70);
                sounds(name,pos);
            }
            if (shows.length>1) t.log("MEASURE "+name+": together "+kbps+" kbit/s for this viewer");
        });
    }

    // Reads the time code of a screen from the finished image of the game, at the place where the
    // camera sees that screen.
    private void rendered(String name) {
        t.step(name+" chat",3,()->mc.gui.getChat().clearMessages(true));
        t.step(name,10,()->Screenshot.takeScreenshot(mc.getMainRenderTarget(),image->{
            try (image) {
                long now=System.currentTimeMillis();
                image.writeToFile(java.nio.file.Path.of(System.getProperty("pixelpc.cinemaOut")).resolve(name+".png"));
                for (var pos:List.of(A,B)) {
                    long code=code(client.screen(pos),image.getWidth(),image.getHeight(),(x,y)->{
                        int c=image.getPixel(x,y);
                        return ((c>>16&255)*3+(c>>8&255)*6+(c&255))/10;
                    });
                    long age=now-(code|MARK);
                    t.check(code>0 && (code<MARK)==pos.equals(B) && age>=0 && age<5000,"on the finished image the screen of "+name(pos)+" carries the page of "+(code<=0?"nobody":code<MARK?"B":"A")+", drawn "+age+" ms before");
                }
            } catch (IOException e) { throw new IllegalStateException(e); }
        }));
    }
    private static long code(Screening s,int width,int height,java.util.function.IntBinaryOperator luma) {
        var camera=mc.gameRenderer.getMainCamera();
        var area=s.area();
        double t=Math.tan(Math.toRadians(camera.getFov())/2);
        var f=camera.forwardVector();
        var u=camera.upVector();
        var l=camera.leftVector();
        int[] light=new int[41];
        int least=255,most=0;
        for (int i=0;i<41;i++) {
            Vec3 d=area.point((40+(i%21)*40+20)/1280.0*area.width(),area.height()*(1-(40+i/21*48+24)/720.0)).subtract(camera.position());
            double z=d.x*f.x()+d.y*f.y()+d.z*f.z(),x=-(d.x*l.x()+d.y*l.y()+d.z*l.z()),y=d.x*u.x()+d.y*u.y()+d.z*u.z();
            int px=(int)((x/z/t*height/width+1)/2*width),py=(int)((1-y/z/t)/2*height);
            if (z<=0 || px<0 || py<0 || px>=width || py>=height) return -1;
            light[i]=luma.applyAsInt(px,py);
            least=Math.min(least,light[i]);
            most=Math.max(most,light[i]);
        }
        if (most-least<50) return -1;
        long value=0;
        for (int i=0;i<41;i++) if (light[i]>(least+most)/2) value|=1L<<i;
        return value;
    }

    // Texts in the chat of this player that come from the cinema.
    private static List<String> notices() {
        try {
            var field=ChatComponent.class.getDeclaredField("allMessages");
            field.setAccessible(true);
            var out=new ArrayList<String>();
            for (var m:(List<?>)field.get(mc.gui.getChat()))
                if (((GuiMessage)m).content().getContents() instanceof TranslatableContents c && c.getKey().startsWith("gui.pixelpc.cinema.")) out.add(c.getKey().substring(19));
            return out;
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }

    // ---------------------------------------------------------------- the world and its viewer

    private void owner(BlockPos pos,String player) {
        var server=mc.getSingleplayerServer();
        var p=(ProjectorEntity)server.overworld().getBlockEntity(pos);
        p.state().owner=server.getPlayerList().getPlayerByName(player).getUUID();
        p.state().ownerName=player;
        CinemaParty.changed(p);
    }
    private int stream;
    private Viewer kept;
    private int gaps;
    // One show stops. The other one must not even notice.
    private void stop(BlockPos stopped,BlockPos other) {
        String a=name(stopped),b=name(other);
        t.step("before stop "+a,40,()->{ seen.clear(); kept=show(other); stream=state(other).stream; gaps=kept.sound.underruns; });
        t.step("stop "+a,1,()->t.mark("stop-"+a));
        t.await("stopped-"+a,200);
        t.step("ended "+a,()->{},()->show(stopped)==null && state(stopped).stream==0,60);
        t.step("after stop "+a,60,()->{});
        t.step("stop check "+a,1,()->{
            var s=seen(other);
            t.check(show(stopped)==null && state(stopped).stream==0 && client.screen(stopped).ended.equals("stopped"),a+" is over, reason \""+client.screen(stopped).ended+"\"");
            t.check(show(other)==kept && state(other).stream==stream && s.pictures()>70 && s.gap()<500,
                "stopping "+a+" leaves "+b+" untouched: same show "+(show(other)==kept)+", "+s.pictures()+" pictures, longest pause "+s.gap()+" ms, new sound gaps "+(kept.sound.underruns-gaps));
            sounds("after the end of "+a,other);
        });
    }
    private void again(BlockPos pos) {
        t.step("again "+name(pos),()->t.mark("again-"+name(pos)),()->watching(pos),300);
        t.step("again check "+name(pos),1,()->t.check(watching(pos),name(pos)+" can start again"));
    }
    private void nearest(BlockPos near,BlockPos far,String place) {
        t.step("near "+name(near),50,()->t.command(place));
        t.step("near clear "+name(near),60,seen::clear);
        t.step("near check "+name(near),1,()->{
            var v=show(far);
            t.check(client.screen(near).seen() && client.screen(far).seen(),"both screens are in view next to "+name(near));
            pictures("one picture allowed, next to "+name(near),near,60);
            t.check(seen(far).times.isEmpty() && v!=null && v.kbps<400,"one picture allowed, next to "+name(near)+": no pictures of "+name(far)+", "+seen(far).times.size()+" shown, "+(v==null?-1:v.kbps)+" kbit/s, its screen says "+client.screen(far).notice);
            sounds("one picture allowed",near);
            sounds("one picture allowed",far);
        });
    }
    private String openThird() {
        HostShow.bare=true;
        var error=client.openPage(C,"http://127.0.0.1/third",0);
        if (error==null) client.goLive(C,0);
        return error;
    }

    void world() {
        try {
            var config=FabricLoader.getInstance().getConfigDir();
            Files.createDirectories(config);
            Files.writeString(config.resolve("mine-os-cinema-server.properties"),"max-shows=2\n");
        } catch (IOException e) { throw new IllegalStateException(e); }
        watch();
        room.build();
        t.step("second cinema",40,()->t.command(SECOND));
        t.step("found",()->{},()->client.screen(B)!=null && client.screen(B).area()!=null && client.screen(C)!=null && client.screen(C).area()!=null,200);
        t.step("second speakers",()->CinemaClient.set(B,CinemaServer.AUTO,b->{}),()->state(B).speakers.size()==6,100);
        t.step("two cinemas",1,()->{
            var both=new HashSet<>(ids(A));
            both.retainAll(ids(B));
            t.check(state(A).speakers.size()==8 && state(B).speakers.size()==6 && both.isEmpty(),"the search of B leaves the speakers of A alone: "+state(A).speakers.size()+" and "+state(B).speakers.size()+", common "+both.size());
            t.check(!state(A).screen.equals(state(B).screen),"every projector has its own screen, "+(int)state(A).screen.center().distanceTo(state(B).screen.center())+" blocks apart");
            t.check(CinemaServer.config().maxShows==2,"the server reads max-shows from its file: "+CinemaServer.config().maxShows);
        });
        party.publish("world");
        t.await("in-A",2400);
        t.await("in-B",2400);
        t.step("seats",60,()->{
            t.command("gamemode creative @a","tp Host 12 -60 14 180 -8","tp Second 42 -60 14 180 -8",MIDDLE);
            party.onServer(()->{ owner(A,"Host"); owner(B,"Second"); });
        });
        measure("no show");
        t.step("start A",()->t.mark("start-A"),()->watching(A),600);
        t.step("settle A",40,()->{});
        measure("one show",A);
        t.step("start B",()->t.mark("start-B"),()->watching(B),300);
        t.step("settle B",40,()->{});
        t.step("both live",1,()->t.check(watching(A) && watching(B) && state(A).stream!=state(B).stream && state(A).hostName.equals("Host") && state(B).hostName.equals("Second"),
            "both shows are live at once: "+state(A).stream+" of "+state(A).hostName+" and "+state(B).stream+" of "+state(B).hostName));
        measure("two shows",A,B);
        t.step("measured",1,()->t.mark("measured"));
        rendered("two-both");

        // One show more than the server allows.
        t.step("third show",()->t.check(openThird()==null,"the viewer opens a page of their own at a third projector"),()->notices().contains("limit"),80);
        t.step("third refused",1,()->{
            var h=client.hostAt(C);
            t.check(notices().contains("limit") && state(C).stream==0 && h!=null && h.phase()==HostShow.Phase.PRIVATE,"a third show is refused with the notice \"limit\", the page stays private");
            // The texts arrive together with the control panel.
            if (I18n.exists("gui.pixelpc.cinema.slate.idle")) t.check(I18n.exists("gui.pixelpc.cinema.limit"),"the player reads: "+ProjectorScreen.tr("limit").getString());
            else t.log("SKIP this build has no texts of the cinema yet, the player reads: "+ProjectorScreen.tr("limit").getString());
            t.check(watching(A) && watching(B),"the refused show disturbs nobody");
            client.closeHost();
        });

        // Every owner tries to control the cinema of the other.
        int[] streams=new int[2];
        t.step("rights",1,()->{ streams[0]=state(A).stream; streams[1]=state(B).stream; t.mark("try"); });
        t.await("tried-B",300);
        t.await("tried-A",300);
        t.step("rights settle",40,seen::clear);
        t.step("rights check",1,()->{
            for (var pos:List.of(A,B)) {
                var s=state(pos);
                t.check(s.stream==streams[pos.equals(A)?0:1] && client.screen(pos).projector.on() && s.volume!=11 && !s.paused && watching(pos) && seen(pos).pictures()>25,
                    "the owner of the other cinema changes nothing in "+name(pos)+": volume "+s.volume+", paused "+s.paused+", on "+client.screen(pos).projector.on()+", "+seen(pos).pictures()+" pictures in 2 s");
                t.check(show(pos).pointerX<0,"packets of another player do not get into the show of "+name(pos)+", pointer "+show(pos).pointerX);
            }
            t.check(state(A).shared && !state(B).shared,"nobody else shares or closes the page of A");
        });

        // Personal limit of pictures.
        t.step("one picture",1,()->CinemaPrefs.INSTANCE.maxShows=1);
        nearest(B,A,NEAR_B);
        t.step("one picture shot",5,()->t.shot("two-one-picture"));
        nearest(A,B,NEAR_A);
        t.step("two pictures",50,()->{ CinemaPrefs.INSTANCE.maxShows=2; t.command(MIDDLE); });
        t.step("two pictures clear",60,seen::clear);
        t.step("two pictures check",1,()->{ pictures("two pictures allowed again",A,60); pictures("two pictures allowed again",B,60); });

        stop(A,B);
        t.step("free place",()->openThird(),()->client.hostAt(C)!=null && client.hostAt(C).live(),80);
        t.step("free place check",20,()->{ t.check(client.hostAt(C)!=null && client.hostAt(C).live(),"the free place goes to the third show"); client.closeHost(); });
        t.step("free place end",1,()->t.check(state(C).stream==0,"the third show ends with its page"));
        again(A);
        stop(B,A);
        again(B);
        t.step("end settle",40,seen::clear);
        t.step("end check",1,()->{ pictures("at the end",A,25); pictures("at the end",B,25); });
        t.step("end",20,()->t.mark("end"));
        t.step("wait others",60,()->{});
    }

    // ---------------------------------------------------------------- the two owners

    private void enter(BlockPos own) {
        t.await("world",4800);
        if (own.equals(A)) t.step("offline chromium",()->{},()->de.keksuccino.rinku.Rinku.isInitialized(),1200);
        party.join(name(own));
        t.step("in",1,()->t.mark("in-"+name(own)));
        t.await("start-"+name(own),2400);
        t.step("projector",()->{},()->client.screen(own)!=null && client.screen(own).area()!=null,200);
        t.step("module",CinemaClient::prepare,MediaRuntime::ready,1200);
    }
    private HostShow host(BlockPos own) { return client.hostAt(own); }
    private void run(BlockPos own) {
        String me=name(own);
        var other=own.equals(A)?B:A;
        // A guest without rights could click when the page is shared. The owner of B must not.
        if (own.equals(A)) t.step("share",1,()->client.share(own,true));
        t.await("measured",2400);
        t.step("host log",1,()->{
            var h=host(own);
            t.log("MEASURE host of "+me+": "+h.surface.width()+"x"+h.surface.height()+", "+h.sentFps+" fps, "+h.sentKbps+" kbit/s with "+h.encoder+", "
                +String.format(Locale.ROOT,"%.1f ms per picture",h.frameMillis)+", viewers "+h.viewers+", watching "+h.watching+", congested "+h.congested);
            t.check(h.sentFps>=20,"the host of "+me+" sends at least 20 pictures a second: "+h.sentFps);
        });
        t.await("try",2400);
        t.step("try",40,()->{
            int foreign=state(other).stream;
            CinemaClient.set(other,CinemaServer.VOLUME,b->b.writeByte(11));
            CinemaClient.set(other,CinemaServer.POWER,b->b.writeBoolean(false));
            CinemaClient.send(CinemaMessage.START,other,b->b.writeInt(foreign));
            CinemaClient.send(CinemaMessage.HOLD,other,b->b.writeBoolean(true));
            CinemaClient.send(CinemaMessage.SHARE,other,b->b.writeBoolean(own.equals(B)?false:true));
            CinemaClient.send(CinemaMessage.STOP,other,b->{});
            client.input(other,Input.button(true,0,.5,.9));
            client.input(other,Input.button(false,0,.5,.9));
            ClientPlayNetworking.send(new CinemaMedia(foreign,CinemaMedia.POINTER,0,Clock.now(),(short)0,(short)1,new byte[]{1,64,0,64,0}));
        });
        t.step("tried",1,()->{
            t.check(notices().contains("denied"),"the owner of "+me+" is told about missing rights in "+name(other)+": "+notices());
            t.mark("tried-"+name(other));
        });
        t.await("tried-"+me,300);
        t.step("no click",20,()->{});
        t.step("no click check",1,()->t.check(host(own).live() && !host(own).title.equals("Clicked"),"no click of another owner reaches the page of "+me+": \""+host(own).title+"\""));
        t.await("stop-"+me,2400);
        t.step("stop",1,()->{ client.stopLive(own); t.mark("stopped-"+me); });
    }
    private void restart(BlockPos own) {
        t.await("again-"+name(own),1200);
        t.step("live again",()->client.goLive(own,0),()->host(own).live(),100);
        t.await("end",2400);
    }

    void browser() {
        enter(A);
        t.step("power",70,()->CinemaClient.set(A,CinemaServer.POWER,b->b.writeBoolean(true)));
        room.open("clock");
        run(A);
        restart(A);
    }
    void painted() {
        // Nobody looks at this game, its page is painted by a thread of its own.
        t.step("offline slow",1,()->mc.options.framerateLimit().set(20));
        enter(B);
        t.step("open",1,()->{
            HostShow.bare=true;
            var error=client.openPage(B,"http://127.0.0.1/painted",0);
            t.check(error==null && host(B)!=null,"a page without a browser opens, answer "+error);
            play(host(B));
        });
        t.step("live",()->client.goLive(B,0),()->host(B).live(),100);
        run(B);
        restart(B);
    }

    // ---------------------------------------------------------------- the page of the test

    private static void play(HostShow host) {
        Thread.ofPlatform().daemon().name("Test page picture").start(()->paint(host));
        Thread.ofPlatform().daemon().name("Test page sound").start(()->hum(host));
    }
    private static final int W=1280, H=720;
    private static void paint(HostShow host) {
        int[] ground=new int[W*H],frame=new int[W*H];
        for (int y=0;y<H;y++) for (int x=0;x<W;x++) ground[y*W+x]=0xff000000|(20+x*40/W)<<16|(60+y*50/H)<<8|40;
        var bytes=MemoryUtil.memAlloc(W*H*4);
        var pixels=bytes.asIntBuffer();
        var all=new Rectangle[]{new Rectangle(0,0,W,H)};
        long due=System.nanoTime();
        try {
            while (true) {
                long now=System.currentTimeMillis(),code=now&~MARK;
                System.arraycopy(ground,0,frame,0,frame.length);
                for (int i=0;i<9;i++) {
                    double a=now/900.0+i*.7;
                    fill(frame,(int)(600+Math.cos(a)*(120+i*42)),(int)(420+Math.sin(a*1.3)*(60+i*18)),50+i*6,50+i*6,0xff000000|java.awt.Color.HSBtoRGB(i/9f+now%14400/14400f,.7f,.9f));
                }
                for (int i=0;i<41;i++) fill(frame,40+i%21*40,40+i/21*48,40,48,(code>>i&1)!=0?0xffffffff:0xff000000);
                pixels.put(0,frame);
                host.surface.paint(false,all,bytes,W,H);
                due=Math.max(due+33_333_333L,System.nanoTime()-33_333_333L);
                Thread.sleep(Math.max(1,(due-System.nanoTime())/1_000_000));
            }
        } catch (InterruptedException stop) { MemoryUtil.memFree(bytes); }
    }
    private static void fill(int[] frame,int x,int y,int w,int h,int color) {
        for (int row=Math.max(0,y);row<Math.min(H,y+h);row++) java.util.Arrays.fill(frame,row*W+Math.max(0,x),row*W+Math.min(W,x+w),color);
    }
    // As quiet as the tone of the browser page.
    private static void hum(HostShow host) {
        long began=System.nanoTime(),made=0;
        try {
            while (true) {
                while (made*1_000_000_000L/Opus.RATE<System.nanoTime()-began) {
                    var sound=new float[2][Opus.FRAME];
                    for (int i=0;i<Opus.FRAME;i++) sound[0][i]=sound[1][i]=(float)Math.sin((made+i)*2*Math.PI*LOW/Opus.RATE)*CinemaWorldTest.TONE;
                    made+=Opus.FRAME;
                    host.sound(sound);
                }
                Thread.sleep(5);
            }
        } catch (InterruptedException stop) { /* The game ends. */ }
    }
}
