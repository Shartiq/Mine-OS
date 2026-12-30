package pixelpc.client.cinema;

import java.awt.Rectangle;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import org.lwjgl.system.MemoryUtil;
import pixelpc.cinema.CinemaServer;
import pixelpc.cinema.CinemaState;

// The scenarios of the in-game cinema test.
final class CinemaScripts {
    private final CinemaWorldTest t;
    private final CinemaClient client=CinemaClient.INSTANCE;
    CinemaScripts(CinemaWorldTest t) { this.t=t; }

    Screening screen() { return client.screen(CinemaWorldTest.PROJECTOR); }
    HostShow host() { return client.hostAt(CinemaWorldTest.PROJECTOR); }

    static final String[] ROOM={
        "gamerule advance_time false","time set midnight","difficulty peaceful","gamerule spawn_mobs false","gamerule advance_weather false",
        "fill -2 -61 -2 25 -48 31 minecraft:black_concrete","fill 0 -60 0 23 -50 29 minecraft:air",
        "fill 0 -61 0 23 -61 29 minecraft:gray_wool","fill -1 -60 0 -1 -50 29 minecraft:brown_terracotta","fill 24 -60 0 24 -50 29 minecraft:brown_terracotta",
        "fill 4 -59 0 19 -51 0 pixelpc:cinema_screen[facing=south]",
        "setblock 12 -51 22 pixelpc:projector[facing=north,hanging=true]",
        "setblock 2 -60 2 pixelpc:cinema_tower[facing=south,half=lower]","setblock 2 -59 2 pixelpc:cinema_tower[facing=south,half=upper]",
        "setblock 21 -60 2 pixelpc:cinema_tower[facing=south,half=lower]","setblock 21 -59 2 pixelpc:cinema_tower[facing=south,half=upper]",
        "setblock 11 -60 1 pixelpc:cinema_center[facing=south]","setblock 5 -60 1 pixelpc:cinema_sub[facing=south]",
        "setblock 0 -57 12 pixelpc:cinema_surround[facing=east]","setblock 23 -57 12 pixelpc:cinema_surround[facing=west]",
        "setblock 0 -57 19 pixelpc:cinema_surround[facing=east]","setblock 23 -57 19 pixelpc:cinema_surround[facing=west]",
        "fill 5 -60 14 18 -60 14 minecraft:red_nether_brick_stairs[facing=south]","fill 5 -60 17 18 -60 17 minecraft:red_nether_brick_stairs[facing=south]"};

    void build() {
        t.step("travel",60,()->t.command("tp @a 12 -60 15 180 -8","gamemode creative @a"));
        t.step("build",40,()->{
            t.command(ROOM);
            t.command("tp @a 12 -60 15 180 -8");
        });
        t.step("found",()->{},()->screen()!=null && screen().area()!=null,200);
        t.step("area",5,()->{
            var a=screen().area();
            t.check(a.width()==16 && a.height()==9,"screen of single panels is one area "+a.width()+"x"+a.height());
            CinemaClient.set(CinemaWorldTest.PROJECTOR,CinemaServer.AUTO,b->{});
        });
        t.step("speakers",()->{},()->screen().state().speakers.size()==8,100);
        t.step("roles",1,()->t.log("speakers "+screen().state().speakers.stream().map(s->s.channel().key).toList()));
        t.step("media",CinemaClient::prepare,()->MediaRuntime.ready() || MediaRuntime.state()==MediaRuntime.State.FAILED,2400);
        t.step("media ready",1,()->t.check(MediaRuntime.ready(),"FFmpeg is loaded in the game "+MediaRuntime.problem()));
        // Players without the browser mod must be able to watch too.
        if (CinemaClient.browserInstalled()) t.step("rinku",()->{},()->de.keksuccino.rinku.Rinku.isInitialized(),2400);
    }

    void look() {
        build();
        t.step("off",20,()->t.shot("01-off"));
        t.step("power",70,()->CinemaClient.set(CinemaWorldTest.PROJECTOR,CinemaServer.POWER,b->b.writeBoolean(true)));
        t.step("idle",10,()->t.shot("02-idle"));
        open("clock");
        t.step("shot",20,()->t.shot("03-live"));
        t.step("projector view",20,()->t.command("tp @a 12 -56 26 180 -20"));
        t.step("projector shot",5,()->t.shot("04-projector"));
        t.step("beam view",20,()->t.command("tp @a 2 -58 16 230 -25"));
        t.step("beam shot",5,()->t.shot("05-beam"));
        t.step("speaker view",20,()->t.command("tp @a 6 -60 5 115 8"));
        t.step("speaker shot",5,()->t.shot("06-speakers"));
        t.step("lens view",8,()->t.command("effect give @a minecraft:slow_falling 60 0 true","tp @a 12 -52 20 0 -5"));
        t.step("lens shot",2,()->t.shot("07-lens"));
        t.step("surround view",20,()->t.command("tp @a 4 -57 16 80 -5"));
        t.step("surround shot",5,()->t.shot("08-surround"));
        // Free-standing screen and equipment in daylight.
        t.step("outside",30,()->t.command("time set noon","fill 40 -60 10 45 -57 10 pixelpc:cinema_screen[facing=south]",
            "setblock 47 -60 12 pixelpc:cinema_tower[facing=south,half=lower]","setblock 47 -59 12 pixelpc:cinema_tower[facing=south,half=upper]","setblock 42 -60 13 pixelpc:projector[facing=north]",
            "setblock 45 -60 13 pixelpc:cinema_sub[facing=south]","setblock 39 -60 12 pixelpc:cinema_center[facing=south]","tp @a 43 -60 16 180 10"));
        t.step("outside shot",5,()->t.shot("09-outside"));
        t.step("behind",20,()->t.command("tp @a 40 -60 7 -20 5"));
        t.step("behind shot",5,()->t.shot("10-behind"));
    }

    // Real sites on the internet, without sound, and screens of other sizes.
    void web() {
        build();
        t.step("power",70,()->{ CinemaPrefs.INSTANCE.muted=true; CinemaClient.set(CinemaWorldTest.PROJECTOR,CinemaServer.POWER,b->b.writeBoolean(true)); });
        // -Case youtube or -Case size runs one part.
        String only=System.getProperty("pixelpc.cinemaCase","");
        if (only.equals("size")) { sizes(); return; }
        if (only.isEmpty()) {
        visit("wikipedia","https://ru.wikipedia.org/wiki/Кинотеатр",100);
        t.step("wikipedia check",1,()->t.check(host().problem.isEmpty() && host().url.contains("wikipedia.org"),"an ordinary site opens: \""+host().title+"\""));
        }
        visit("youtube","https://www.youtube.com/watch?v=aqz-KE-bpKQ",140);
        // The temporary profile is asked about cookies every time. The film waits behind that window.
        t.step("youtube refuse cookies",160,()->script("[...document.querySelectorAll('button')].find(b=>/^(Reject all|Отклонить все|Відхилити всі)/.test((b.innerText||'').trim()))?.click()"));
        t.step("youtube shot 2",5,()->t.shot("web-youtube-film"));
        t.step("youtube measure",()->{ load(); CinemaWorldTest.measure(true); mark(); },this::seconds5,160);
        t.step("youtube check",1,()->{ t.log("with the site: "+CinemaWorldTest.speed()+", "+load()+", "+uploads()); t.check(host().hasMedia && host().playing && host().second>2,"a YouTube film plays, second "+host().second+" of "+host().length); });
        if (!only.isEmpty()) return;
        visit("twitch","https://www.twitch.tv/directory",120);
        visit("nowhere","https://does-not-exist.invalid/",80);
        t.step("nowhere check",1,()->t.check(!host().problem.isEmpty(),"an unreachable site is reported: "+host().problem));
        t.step("close",40,client::closeHost);
        sizes();
    }
    private void script(String code) {
        try {
            var f=HostShow.class.getDeclaredField("browser");
            f.setAccessible(true);
            ((CinemaBrowser)f.get(host())).script(code);
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
    }
    private void sizes() {
        size("small",3,2,new net.minecraft.core.BlockPos(80,-60,40));
        size("large",32,18,new net.minecraft.core.BlockPos(40,-60,40));
        size("wide",20,12,new net.minecraft.core.BlockPos(100,-60,40));
    }
    private void visit(String name,String url,int ticks) {
        t.step("visit "+name,20,()->{
            var error=host()==null?client.openPage(CinemaWorldTest.PROJECTOR,url,0):null;
            if (error!=null) t.check(false,name+" cannot be opened: "+error);
            else client.input(CinemaWorldTest.PROJECTOR,Input.open(url));
        });
        t.step(name+" live",20,()->{ if (!host().live()) client.goLive(CinemaWorldTest.PROJECTOR,0); });
        t.step(name+" loads",ticks,()->{});
        t.step(name+" shot",5,()->{ t.log(name+": \""+host().title+"\" "+host().url+", problem \""+host().problem+"\", media "+host().hasMedia+" playing "+host().playing+" second "+host().second); t.shot("web-"+name); });
    }
    private void size(String name,int w,int h,net.minecraft.core.BlockPos p) {
        var projector=p.offset(w/2,0,Math.max(4,w*2/3));
        java.util.function.Supplier<Screening> room=()->client.screens().stream().filter(s->s.pos.equals(projector)).findFirst().orElse(null);
        t.step("build "+name,40,()->t.command("fill "+p.getX()+" "+p.getY()+" "+p.getZ()+" "+(p.getX()+w-1)+" "+(p.getY()+h-1)+" "+p.getZ()+" pixelpc:cinema_screen[facing=south]",
            "setblock "+projector.getX()+" "+projector.getY()+" "+projector.getZ()+" pixelpc:projector[facing=north]",
            "tp @a "+(p.getX()+w/2.0)+" "+p.getY()+" "+(projector.getZ()+2)+" 180 "+(-Math.min(20,h))));
        t.step("found "+name,()->{},()->room.get()!=null && room.get().area()!=null,200);
        t.step("on "+name,70,()->{ CinemaClient.set(projector,CinemaServer.AUTO,b->{}); CinemaClient.set(projector,CinemaServer.POWER,b->b.writeBoolean(true)); });
        t.step("open "+name,40,()->{ var error=client.openPage(projector,t.page("clock"),0); if (error!=null) t.check(false,name+" screen, page refused: "+error); });
        t.step("live "+name,60,()->client.goLive(projector,0));
        t.step("picture "+name,5,()->{
            var a=room.get().area();
            t.check(a.width()==w && a.height()==h && room.get().notice==Screening.Notice.NONE,name+" screen shows the page on "+a.width()+"x"+a.height()+" panels, picture "+client.host().surface.width()+"x"+client.host().surface.height());
            t.shot("web-size-"+name);
        });
        t.step("speed "+name,()->{ load(); CinemaWorldTest.measure(true); mark(); },this::seconds5,160);
        t.step("speed done "+name,20,()->{ t.log(name+" screen: "+CinemaWorldTest.speed()+", "+load()+", "+uploads()); client.closeHost(); });
    }

    void open(String page) {
        t.step("open "+page,1,()->{
            var error=client.openPage(CinemaWorldTest.PROJECTOR,t.page(page),0);
            t.check(error==null && host()!=null,"browser opens "+page+", answer "+error);
        });
        t.step("painted",()->{},()->host()!=null && host().surface.width()>0,400);
        t.step("page",1,()->t.log(host()==null?"no page":"page "+host().surface.width()+"x"+host().surface.height()+" \""+host().title+"\" problem \""+host().problem+"\""));
        t.step("live",()->client.goLive(CinemaWorldTest.PROJECTOR,0),()->host().live(),100);
        t.step("running",60,()->{});
    }

    void solo() {
        build();
        t.step("settle",60,()->{});
        t.step("before",()->{ load(); CinemaWorldTest.measure(true); },this::seconds5,160);
        double[] base=new double[1];
        t.step("before done",1,()->{ base[0]=CinemaWorldTest.frameMillis(); t.log("projector off: "+CinemaWorldTest.speed()+", "+load()); });
        t.step("power",70,()->CinemaClient.set(CinemaWorldTest.PROJECTOR,CinemaServer.POWER,b->b.writeBoolean(true)));
        open("clock");
        t.step("picture",1,()->{
            t.check(screen().notice==Screening.Notice.NONE,"picture on the screen, notice "+screen().notice);
            t.check(host().surface.width()==1280 && host().surface.height()==720,"browser paints "+host().surface.width()+"x"+host().surface.height());
        });
        t.step("shot",5,()->t.shot("solo-live"));
        // Without other players nothing is encoded.
        t.step("idle encoder wait",40,()->{});
        t.step("idle encoder",1,()->t.check(host().sentKbps==0,"no viewers, no video traffic: "+host().sentKbps+" kbit/s"));
        t.step("during",()->{ load(); CinemaWorldTest.measure(true); mark(); },this::seconds5,160);
        t.step("during done",1,()->{ t.log("projector on, own browser: "+CinemaWorldTest.speed()+", "+load()); t.log(uploads());
            t.log(String.format(Locale.ROOT,"frame time added %.2f ms",CinemaWorldTest.frameMillis()-base[0])); });
        t.step("behind",120,()->t.command("tp @a 12 -60 15 0 0"));
        t.step("behind check",20,()->t.check(!screen().seen(),"screen behind the player is not drawn"));
        t.step("behind measure",()->{ load(); CinemaWorldTest.measure(true); mark(); },this::seconds5,160);
        t.step("behind done",1,()->t.log("looking away: "+CinemaWorldTest.speed()+", "+load()+", "+uploads()));
        t.step("closed window",1,()->t.check(host().opened() && Minecraft.getInstance().screen==null,"page runs without a window"));
        // Input reaches the page, passwords hide the picture.
        t.step("still",60,()->{ t.command("tp @a 12 -60 15 180 -8"); client.input(CinemaWorldTest.PROJECTOR,Input.open(t.page("still"))); });
        t.step("still title",()->{},()->host().title.equals("Still page"),100);
        t.step("still quiet",60,()->{});
        long[] version=new long[1];
        t.step("still version",40,()->version[0]=host().surface.version());
        t.step("still check",1,()->t.check(host().surface.version()-version[0]<4,"a still page is not repainted: "+(host().surface.version()-version[0])+" paints in 2 s"));
        t.step("click password",10,()->{
            // The second field of the page.
            client.input(CinemaWorldTest.PROJECTOR,Input.button(true,0,.43,.335));
            client.input(CinemaWorldTest.PROJECTOR,Input.button(false,0,.43,.335));
        });
        t.step("password",()->{},()->host().secret(),60);
        t.step("password shot",10,()->{ t.check(host().held(),"a password field hides the picture"); t.shot("solo-password"); });
        t.step("scroll",20,()->{
            client.input(CinemaWorldTest.PROJECTOR,Input.button(true,0,.8,.8));
            client.input(CinemaWorldTest.PROJECTOR,Input.button(false,0,.8,.8));
            client.input(CinemaWorldTest.PROJECTOR,Input.wheel(.5,.5,-5,0));
        });
        t.step("scrolled",30,()->t.check(!host().held(),"leaving the field shows the picture again"));
        t.step("scroll shot",5,()->t.shot("solo-scrolled"));
        // A login form that is sent takes its password field with it.
        t.step("password again",60,()->{
            client.input(CinemaWorldTest.PROJECTOR,Input.wheel(.5,.5,20,0));
            client.input(CinemaWorldTest.PROJECTOR,Input.wheel(.5,.5,20,0));
        });
        t.step("password click",()->{
            client.input(CinemaWorldTest.PROJECTOR,Input.button(true,0,.43,.335));
            client.input(CinemaWorldTest.PROJECTOR,Input.button(false,0,.43,.335));
        },()->host().secret(),60);
        t.step("film",60,()->client.input(CinemaWorldTest.PROJECTOR,Input.open(t.page("film"))));
        t.step("film plays",()->{},()->host().hasMedia && host().playing && host().second>=2,200);
        t.step("no secret",50,()->{});
        t.step("film check",5,()->{ t.check(!host().secret(),"a new page is shown again after a password field");
            t.check(host().playing && host().length==12,"a VP9 film plays, second "+host().second+" of "+host().length); t.shot("solo-film"); });
        // Chromium builds without licensed codecs cannot play H.264. The player must be told.
        t.step("film4",100,()->client.input(CinemaWorldTest.PROJECTOR,Input.open(t.page("film4"))));
        t.step("film4 check",1,()->t.check(host().playing || host().problem.equals("format"),"an H.264 film plays or the reason is shown: playing "+host().playing+", problem \""+host().problem+"\", page says \""+host().title+"\""));
        t.step("film back",80,()->client.input(CinemaWorldTest.PROJECTOR,Input.open(t.page("film"))));
        t.step("pause",20,()->client.input(CinemaWorldTest.PROJECTOR,Input.simple(Input.PLAY)));
        t.step("paused",1,()->t.check(host().hasMedia && !host().playing,"the pause button of the panel works"));
        // Home network addresses are refused for others.
        t.step("private address",20,()->host().apply(pixelpc.cinema.CinemaMessage.of((byte)0,CinemaWorldTest.PROJECTOR,Input.open("http://192.168.0.1/")).body(),false));
        t.step("private refused",1,()->t.check(!host().url.contains("192.168"),"another player cannot open the home network"));
        t.step("close",40,client::closeHost);
        t.step("closed",1,()->t.check(client.host()==null && screen().state().stream==0,"the show ends when the page closes"));
        t.step("off",40,()->CinemaClient.set(CinemaWorldTest.PROJECTOR,CinemaServer.POWER,b->b.writeBoolean(false)));
        t.step("off check",1,()->t.check(!screen().projector.on() && screen().power==0,"projector is off"));
        t.step("after",()->{ load(); CinemaWorldTest.measure(true); },this::seconds5,160);
        t.step("after done",1,()->t.log("projector off again: "+CinemaWorldTest.speed()+", "+load()));
    }
    private int waited;
    private boolean seconds5() { if (++waited<110) return false; waited=0; CinemaWorldTest.measure(false); return true; }

    private long markNanos,markUploads,markBytes,markUpload,markRender;
    private int markFrames;
    private void mark() {
        markNanos=System.nanoTime(); markUploads=ScreenTexture.uploads; markBytes=ScreenTexture.uploadedBytes; markUpload=ScreenTexture.uploadNanos;
        markRender=CinemaRenderer.nanos; markFrames=CinemaRenderer.frames;
    }
    private String uploads() {
        double s=(System.nanoTime()-markNanos)/1e9;
        long n=ScreenTexture.uploads-markUploads;
        return String.format(Locale.ROOT,"uploads %.0f/s, %.0f MB/s, %.2f ms each; cinema code %.3f ms per frame",n/s,(ScreenTexture.uploadedBytes-markBytes)/s/1e6,
            n==0?0:(ScreenTexture.uploadNanos-markUpload)/1e6/n,(CinemaRenderer.nanos-markRender)/1e6/Math.max(1,CinemaRenderer.frames-markFrames));
    }
    private static long loadAt,loadCpu;
    // Processor time since the last call, with the processes of Chromium.
    static String load() {
        long now=System.nanoTime(),cpu=java.util.stream.Stream.concat(java.util.stream.Stream.of(ProcessHandle.current()),ProcessHandle.current().descendants())
            .mapToLong(p->p.info().totalCpuDuration().map(java.time.Duration::toNanos).orElse(0L)).sum();
        double cores=loadAt==0?0:(cpu-loadCpu)/(double)(now-loadAt);
        loadAt=now;
        loadCpu=cpu;
        return String.format(Locale.ROOT,"%.2f processor cores since the last line, heap %.0f MB",cores,ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed()/1e6)+card();
    }
    // Memory and load of the whole graphics card, where the driver has a tool for it.
    private static String card() {
        try {
            var p=new ProcessBuilder("nvidia-smi","--query-gpu=memory.used,utilization.gpu,utilization.encoder,utilization.decoder","--format=csv,noheader,nounits").start();
            var n=new String(p.getInputStream().readAllBytes()).strip().split(", *");
            return n.length<4?"":", video memory "+n[0]+" MB, graphics card "+n[1]+"%, encoder "+n[2]+"%, decoder "+n[3]+"%";
        } catch (java.io.IOException none) { return ""; }
    }

    // Difference between the flash in the picture and the beep in the sound of the browser.
    void sync() {
        build();
        var flashes=java.util.Collections.synchronizedList(new ArrayList<Long>());
        var beeps=java.util.Collections.synchronizedList(new ArrayList<Long>());
        var lags=java.util.Collections.synchronizedList(new ArrayList<Long>());
        CinemaBrowser[] browser=new CinemaBrowser[1];
        boolean[] dark={true},quiet={true};
        int[] count={0};
        String[] thread={""};
        t.step("open",20,()->browser[0]=CinemaBrowser.create(t.page("clock"),true,720,60,false,new Surface() {
            @Override synchronized void paint(boolean popup,Rectangle[] areas,java.nio.ByteBuffer source,int w,int h) {
                long now=System.currentTimeMillis(),p=MemoryUtil.memAddress0(source);
                thread[0]=Thread.currentThread().getName();
                count[0]++;
                boolean lit=(MemoryUtil.memGetInt(p+(100L*w+1100)*4)&255)>128;
                if (lit && dark[0]) flashes.add(now);
                dark[0]=!lit;
                long code=CinemaWorldTest.timecode((x,y)->MemoryUtil.memGetInt(p+((long)y*w+x)*4)&255,w);
                if (code>0) lags.add(now-code);
            }
        },new CinemaBrowser.Events() {
            public void sound(float[][] c) {
                long now=System.currentTimeMillis()-c[0].length*1000L/Opus.RATE;
                for (int i=0;i<c[0].length;i++) {
                    boolean loud=Math.abs(c[0][i])>CinemaWorldTest.TONE/8;
                    if (loud && quiet[0]) { beeps.add(now+i*1000L/Opus.RATE); quiet[0]=false; }
                }
                boolean silent=true;
                for (float x:c[0]) if (Math.abs(x)>CinemaWorldTest.TONE/40) silent=false;
                if (silent) quiet[0]=true;
            }
            public void address(String url) {} public void title(String title) {} public void loading(boolean busy,boolean back,boolean forward) {}
            public void failed(String url,int code,String text) { t.log("load failed "+text); } public void script(String line) {} public void crashed() {} @Override public void fields() {}
        }));
        t.step("collect",240,()->{});
        t.step("result",10,()->{
            t.log("paint thread \""+thread[0]+"\", "+count[0]/12.0+" paints per second");
            t.log("flashes "+flashes.stream().map(x->x%1000).toList());
            t.log("beeps "+beeps.stream().map(x->x%1000).toList());
            t.log("paint after drawing: "+lags.stream().skip(lags.size()/2).mapToLong(x->x).average().orElse(-1)+" ms");
            var d=new ArrayList<Long>();
            for (long f:flashes) beeps.stream().min(java.util.Comparator.comparingLong(b->Math.abs(b-f))).ifPresent(b->d.add(b-f));
            t.log("sound minus picture at capture: "+d);
            browser[0].shut();
        });
    }
    // One feature more in every round. The last line of the log names the feature that breaks Chromium.
    void probe() {
        t.step("rinku",()->{},()->de.keksuccino.rinku.Rinku.isInitialized(),1200);
        String only=System.getProperty("pixelpc.cinemaCase","");
        if (only.isEmpty()) {
            round("plain page",()->BrowserProbe.open(t.page("clock"),false,false,null));
            round("own frame rate",()->BrowserProbe.open(t.page("clock"),true,false,null));
            round("sound handler",()->BrowserProbe.open(t.page("clock"),true,true,null));
            round("profile in memory",()->BrowserProbe.open(t.page("clock"),true,true,BrowserProbe.memory()));
        }
        if (only.isEmpty() || only.contains("brief")) for (int wait:new int[]{1,2,4,8,3,1}) {
            CinemaBrowser[] b=new CinemaBrowser[1];
            t.step("brief page",wait,()->{ t.log("page for "+wait+" ticks"); b[0]=CinemaBrowser.create(t.page("clock"),true,720,60,false,new Surface(),new Quiet()); });
            t.step("brief page end",30,()->b[0].shut());
        }
        if (only.isEmpty() || only.contains("page")) page("cinema page",b->{},b->{});
        // Long enough for the level meter of cinema.ps1. The handler must take the sound away from the speakers.
        if (only.contains("leak")) {
            int[] sound={0};
            boolean[] heard={false};
            CinemaBrowser[] c=new CinemaBrowser[1];
            // Loud milliseconds of every beep that reach the game, 1000 are played.
            var beeps=new ArrayList<Integer>();
            int[] run={0,0};
            java.util.function.Supplier<CinemaBrowser.Events> ear=()->new Quiet() {
                @Override public void sound(float[][] x) {
                    sound[0]++;
                    boolean loud=false;
                    for (float v:x[0]) if (Math.abs(v)>CinemaWorldTest.TONE/2) loud=true;
                    if (loud) { run[0]+=x[0].length; run[1]=0; heard[0]=true; }
                    else if (run[0]>0 && (run[1]+=x[0].length)>9600) { beeps.add(run[0]/48); run[0]=0; }
                }
            };
            t.step("cinema sound",50,()->{ t.log("LEAK cinema page, start"); c[0]=CinemaBrowser.create(t.page("clock"),true,720,60,false,new Surface(),ear.get()); });
            t.step("cinema muted",40,()->{ t.log("LEAK cinema page, running"); c[0].isAudioMuted().thenAccept(x->t.log("muted "+x)); });
            t.step("beeps end",10,()->{ t.check(heard[0],"the cinema page gives its sound to the game: "+sound[0]+" packets"); beeps.clear(); run[0]=0; });
            t.step("gaps",280,()->{ t.log("LEAK after silence"); c[0].open(t.page("gaps"),true); });
            t.step("gaps end",20,()->{ t.log("LEAK end"); beeps.removeIf(x->x<500); t.check(!beeps.isEmpty() && beeps.stream().allMatch(x->x>900),"after a silence the whole sound arrives, ms of 1000: "+beeps); c[0].shut(); });
        }
        if (only.isEmpty() || only.contains("rate")) page("new rate at once",b->b.rate(60),b->{});
        if (only.isEmpty() || only.contains("sharp")) page("new sharpness at once",b->b.sharpness(1080),b->{});
        if (only.isEmpty() || only.contains("slow")) page("slower later",b->{},b->b.rate(4));
        if (only.isEmpty() || only.contains("fast")) page("faster later",b->b.rate(20),b->b.rate(60));
        if (only.isEmpty() || only.contains("finer")) page("sharper later",b->{},b->b.sharpness(1080));
        if (only.isEmpty() || only.contains("coarse")) page("coarser later",b->{},b->b.sharpness(480));
    }
    private void round(String name,java.util.function.Supplier<BrowserProbe> open) {
        BrowserProbe[] b=new BrowserProbe[1];
        t.step(name,60,()->{ t.log("try "+name); b[0]=open.get(); });
        t.step(name+" result",10,()->{ t.check(b[0].paints>30,name+": "+b[0].paints+" paints, "+b[0].packets+" sound packets"); b[0].close(true); });
    }
    private void page(String name,java.util.function.Consumer<CinemaBrowser> atOnce,java.util.function.Consumer<CinemaBrowser> later) {
        var surface=new Surface();
        CinemaBrowser[] b=new CinemaBrowser[1];
        int[] sounds={0};
        t.step(name,40,()->{
            t.log("try "+name);
            b[0]=CinemaBrowser.create(t.page("clock"),true,720,60,false,surface,new CinemaBrowser.Events() {
                public void sound(float[][] c) { sounds[0]++; }
                public void address(String url) {} public void title(String title) { t.log("title "+title); } public void loading(boolean busy,boolean back,boolean forward) {}
                public void failed(String url,int code,String text) { t.log("load failed "+text); } public void script(String line) {} public void crashed() { t.log("page process gone"); } @Override public void fields() {}
            });
            atOnce.accept(b[0]);
        });
        t.step(name+" later",20,()->{ t.log("change "+surface.width()+"x"+surface.height()); later.accept(b[0]); });
        t.step(name+" result",10,()->{ t.check(surface.version()>30,name+": "+surface.version()+" paints "+surface.width()+"x"+surface.height()+", "+sounds[0]+" sound packets"); b[0].shut(); });
    }
    private static class Quiet implements CinemaBrowser.Events {
        public void sound(float[][] c) {} public void address(String url) {} public void title(String title) {} public void loading(boolean busy,boolean back,boolean forward) {}
        public void failed(String url,int code,String text) {} public void script(String line) {} public void crashed() {} @Override public void fields() {}
    }
}
