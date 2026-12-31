package pixelpc.client.cinema;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import pixelpc.cinema.CinemaServer;

// Runs a real cinema in a hidden game: builds the room, plays a local page with a time code, a
// flash and a beep, and checks picture, sound, latency and speed. Loaded only by cinema.ps1.
public final class CinemaWorldTest implements ClientModInitializer {
    static final BlockPos PROJECTOR=pixelpc.cinema.CinemaRoom.PROJECTOR;
    private record Step(String name,Runnable action,BooleanSupplier done,int limit) {}
    private final List<Step> steps=new ArrayList<>();
    private Path out;
    private String role;
    private int index=-1,ticks;
    private boolean started;
    String world="";
    private HttpServer web;
    private int port;
    private long lastFrame;
    private static final List<Long> frames=new ArrayList<>();
    private static boolean measuring;

    @Override public void onInitializeClient() {
        role=System.getProperty("pixelpc.cinema");
        if (role==null) return;
        out=Path.of(System.getProperty("pixelpc.cinemaOut"));
        try { serve(); } catch (IOException e) { throw new IllegalStateException(e); }
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        LevelRenderEvents.END_MAIN.register(c->{
            long now=System.nanoTime();
            if (measuring && lastFrame!=0) frames.add(now-lastFrame);
            lastFrame=now;
        });
        switch (role) {
            case "solo" -> new CinemaScripts(this).solo();
            case "sync" -> new CinemaScripts(this).sync();
            case "server" -> new CinemaParty(this,new CinemaScripts(this)).server();
            case "host" -> new CinemaParty(this,new CinemaScripts(this)).host();
            case "viewer" -> new CinemaParty(this,new CinemaScripts(this)).viewer();
            case "two-world" -> new CinemaTwo(this,new CinemaScripts(this)).world();
            case "two-host" -> new CinemaTwo(this,new CinemaScripts(this)).browser();
            case "two-guest" -> new CinemaTwo(this,new CinemaScripts(this)).painted();
            case "probe" -> new CinemaScripts(this).probe();
            case "ui" -> new CinemaUiScript(this,new CinemaScripts(this)).run();
            case "look" -> new CinemaScripts(this).look();
            case "web" -> new CinemaScripts(this).web();
            default -> throw new IllegalArgumentException(role);
        }
    }

    // ---------------------------------------------------------------- script

    void step(String name,Runnable action,BooleanSupplier done,int limit) { steps.add(new Step(name,action,done,limit)); }
    void step(String name,int wait,Runnable action) {
        int[] left={0};
        step(name,()->{ left[0]=wait; action.run(); },()->--left[0]<=0,wait+20);
    }
    void log(String text) {
        System.out.println("[cinema "+role+"] "+text);
        try { Files.writeString(out.resolve(role+".txt"),text+"\n",StandardOpenOption.CREATE,StandardOpenOption.APPEND); }
        catch (IOException e) { throw new IllegalStateException(e); }
    }
    void check(boolean ok,String what) {
        log((ok?"PASS ":"FAIL ")+what);
        if (!ok) failures++;
    }
    int failures;
    // Marks on disk keep several games in step.
    void mark(String name) {
        log("mark "+name);
        try { Files.createFile(out.resolve("mark-"+name)); } catch (IOException e) { throw new IllegalStateException(e); }
    }
    boolean marked(String name) { return Files.exists(out.resolve("mark-"+name)); }
    void await(String name,int limit) { step("offline wait for "+name,()->{},()->marked(name),limit); }
    void shot(String name) {
        Screenshot.takeScreenshot(Minecraft.getInstance().getMainRenderTarget(),image->{
            try (image) { image.writeToFile(out.resolve(name+".png")); }
            catch (IOException e) { throw new IllegalStateException(e); }
        });
    }
    static void measure(boolean on) { measuring=on; if (on) frames.clear(); }
    // Average rate and the rate of the slowest hundredth of the frames.
    static String speed() {
        if (frames.size()<20) return "no frames";
        var sorted=frames.stream().sorted().toList();
        double sum=frames.stream().mapToLong(Long::longValue).sum()/1e6,slow=sorted.get((int)(sorted.size()*.99))/1e6;
        return String.format(Locale.ROOT,"%.0f fps, frame %.2f ms, 99%% under %.2f ms",frames.size()*1000/sum,sum/frames.size(),slow);
    }
    static double frameMillis() { return frames.isEmpty()?0:frames.stream().mapToLong(Long::longValue).average().orElse(0)/1e6; }
    void command(String... lines) {
        var server=Minecraft.getInstance().getSingleplayerServer();
        server.execute(()->{ for (var line:lines) server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(),line); });
    }
    String page(String name) { return "http://127.0.0.1:"+port+"/"+name; }

    private void tick(Minecraft mc) {
        if (!started) {
            if (mc.screen instanceof TitleScreen && mc.getOverlay()==null) {
                started=true;
                CinemaPrefs.INSTANCE.consent=true;
                if (List.of("probe","host","viewer","two-host","two-guest").contains(role)) return;
                world="Cinema-"+UUID.randomUUID();
                String name=world;
                var settings=new LevelSettings(name,GameType.CREATIVE,LevelSettings.DifficultySettings.DEFAULT,true,WorldDataConfiguration.DEFAULT);
                mc.createWorldOpenFlows().createFreshLevel(name,settings,new WorldOptions(42L,false,false),WorldPresets::createFlatWorldDimensions,mc.screen);
            }
            return;
        }
        if (!role.equals("probe") && (mc.player==null || mc.level==null)) { if (index>=0 && !steps.get(index).name.startsWith("offline")) return; }
        if (index>=0 && index<steps.size()) {
            var step=steps.get(index);
            boolean done;
            try { done=step.done.getAsBoolean(); }
            catch (RuntimeException e) { log("FAIL "+step.name+": "+e); failures++; done=true; }
            if (!done && ++ticks<step.limit) return;
            if (!done) { log("FAIL "+step.name+" took too long"); failures++; }
        }
        ticks=0;
        if (++index>=steps.size()) { if (index==steps.size()) finish(mc); return; }
        try { steps.get(index).action.run(); }
        catch (RuntimeException e) { log("FAIL "+steps.get(index).name+": "+e); e.printStackTrace(); failures++; }
    }
    private void finish(Minecraft mc) {
        log(failures==0?"DONE":"DONE with "+failures+" failures");
        web.stop(0);
        mc.stop();
    }

    // ---------------------------------------------------------------- pages

    private void serve() throws IOException {
        web=HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(),0),0);
        port=web.getAddress().getPort();
        web.setExecutor(java.util.concurrent.Executors.newFixedThreadPool(4,r->{ var t=new Thread(r,"Cinema test web"); t.setDaemon(true); return t; }));
        web.createContext("/",exchange->{
            String path=exchange.getRequestURI().getPath().substring(1);
            byte[] body;
            String type="text/html; charset=utf-8";
            if (path.endsWith(".webm") || path.endsWith(".mp4")) {
                var file=Path.of(System.getProperty("pixelpc.cinemaMedia","")).resolve(path);
                body=Files.isRegularFile(file)?Files.readAllBytes(file):new byte[0];
                type=path.endsWith("webm")?"video/webm":"video/mp4";
                String range=exchange.getRequestHeaders().getFirst("Range");
                if (range!=null && range.startsWith("bytes=")) {
                    int from=Integer.parseInt(range.substring(6).split("-")[0]);
                    var part=java.util.Arrays.copyOfRange(body,from,body.length);
                    exchange.getResponseHeaders().add("Content-Range","bytes "+from+"-"+(body.length-1)+"/"+body.length);
                    exchange.getResponseHeaders().add("Accept-Ranges","bytes");
                    exchange.getResponseHeaders().add("Content-Type",type);
                    exchange.sendResponseHeaders(206,part.length);
                    try (var o=exchange.getResponseBody()) { o.write(part); }
                    return;
                }
            } else body=html(path).getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type",type);
            exchange.sendResponseHeaders(200,body.length);
            try (var o=exchange.getResponseBody()) { o.write(body); }
        });
        web.start();
    }

    // The time code is 41 black and white squares, so that a viewer can read the moment of drawing
    // from the pixels alone. The square on the right flashes together with a beep once a second.
    // The tone is far below hearing: the tests run while somebody works at this computer.
    static final float TONE=.002f;
    private static String html(String path) { return source(path).replace("%TONE%",Float.toString(TONE)); }
    private static String source(String path) {
        return switch (path) {
            case "clock" -> """
                <!doctype html><title>Mine-OS cinema test</title><body style="margin:0;overflow:hidden;background:#101830">
                <canvas id=c width=1280 height=720></canvas><script>
                addEventListener('click',()=>document.title='Clicked');
                const g=c.getContext('2d');let audio,next=0,n=0;
                function tone(at){const o=audio.createOscillator(),v=audio.createGain();o.frequency.value=880;v.gain.value=%TONE%;o.connect(v).connect(audio.destination);o.start(at);o.stop(at+.12)}
                function draw(){const now=Date.now();n++;
                 const s=g.createLinearGradient(0,0,1280,720);s.addColorStop(0,'#12306a');s.addColorStop(1,'#6a2360');g.fillStyle=s;g.fillRect(0,0,1280,720);
                 for(let i=0;i<9;i++){g.fillStyle=`hsl(${i*40+now/40%360},70%,55%)`;const a=now/900+i*.7;g.beginPath();g.arc(640+Math.cos(a)*(120+i*42),430+Math.sin(a*1.3)*(60+i*18),24+i*3,0,7);g.fill()}
                 for(let i=0;i<41;i++){g.fillStyle=Math.floor(now/2**i)%2?'#fff':'#000';g.fillRect(40+(i%21)*40,40+Math.floor(i/21)*48,40,48)}
                 const flash=now%1000<120;g.fillStyle=flash?'#fff':'#000';g.fillRect(1000,40,220,120);
                 g.fillStyle='#fff';g.font='bold 54px sans-serif';g.fillText('Mine-OS Cinema',40,690);g.font='32px monospace';g.fillText('frame '+n,960,690);
                 requestAnimationFrame(draw)}
                draw();
                audio=new AudioContext();setInterval(()=>{const now=Date.now(),t=audio.currentTime;const second=Math.ceil((now+60)/1000)*1000;if(second!==next){next=second;tone(t+(second-now)/1000)}},100);
                </script>""";
            case "gaps" -> "<!doctype html><title>Gaps</title><script>const a=new AudioContext();setInterval(()=>{const o=a.createOscillator(),v=a.createGain();"
                +"o.frequency.value=440;v.gain.value=%TONE%;o.connect(v).connect(a.destination);o.start();o.stop(a.currentTime+1)},4500)</script>";
            case "still" -> "<!doctype html><title>Still page</title><body style='font:28px sans-serif;margin:40px;background:#fff;color:#123'><h1>Text that does not move</h1>"
                +"<p>Mine-OS cinema shows ordinary pages too. The quick brown fox jumps over the lazy dog 0123456789.</p><input id=a placeholder=name style='font-size:28px'> <input type=password id=p style='font-size:28px'>"
                +"<select id=s style='font-size:28px'><option>One<option>Two<option>Three</select><div style='height:3000px'></div>";
            case "film" -> "<!doctype html><title>Film</title><body style='margin:0;background:#000'><video id=v src=film.webm autoplay loop style='width:100vw;height:100vh'></video><script>v.volume=%TONE%*4</script>";
            case "film4" -> "<!doctype html><title>Film mp4</title><body style='margin:0;background:#000'><video id=v src=film.mp4 autoplay loop style='width:100vw;height:100vh'></video><script>v.volume=%TONE%*4;"
                +"document.title='avc:'+v.canPlayType('video/mp4; codecs=\"avc1.42E01E, mp4a.40.2\"')+' vp9:'+v.canPlayType('video/webm; codecs=\"vp9, opus\"')+' av1:'+v.canPlayType('video/mp4; codecs=\"av01.0.05M.08\"')</script>";
            default -> "<!doctype html><title>Empty</title>";
        };
    }
    // Reads the time code from luma values. Returns -1 when the squares are not clearly black or white.
    static long timecode(java.util.function.IntBinaryOperator luma,int width) {
        double k=width/1280.0;
        long value=0;
        for (int i=0;i<41;i++) {
            int l=luma.applyAsInt((int)((40+(i%21)*40+20)*k),(int)((40+i/21*48+24)*k));
            if (l>70 && l<180) return -1;
            if (l>=180) value|=1L<<i;
        }
        return value;
    }
}
