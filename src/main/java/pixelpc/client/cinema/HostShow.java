package pixelpc.client.cinema;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PacketSender;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import pixelpc.cinema.CinemaMedia;
import pixelpc.cinema.CinemaMessage;
import pixelpc.cinema.CinemaState;
import pixelpc.cinema.TokenBucket;

// The page that this player runs on a projector. It lives independently of any window: closing the
// control panel changes nothing. While live, two threads compress picture and sound and send them.
final class HostShow implements CinemaBrowser.Events {
    enum Phase { PRIVATE, STARTING, LIVE, SUSPENDED }
    // Bytes waiting in this computer's upload queue. Above the limit frames are left out.
    private static final int FULL=384*1024;

    // For tests: a page without Chromium. The test paints the surface and gives the sound itself.
    static boolean bare;

    final BlockPos pos;
    final Surface surface=new Surface();
    final Tuner tuner=new Tuner();
    private final SpeakerSystem speakers;
    SpeakerSystem.Stream local;
    private CinemaBrowser browser;
    private volatile Phase phase=Phase.PRIVATE;
    private volatile int stream;
    private volatile PacketSender sender;
    // Bytes on their way, counted anew for every show: late answers belong to the old one.
    private volatile AtomicInteger pending=new AtomicInteger();
    private volatile boolean held,shared,secret,keyWanted,watched;
    private volatile long watchedUntil;
    private volatile int fps=30,streamFps=30,kbps=2500;
    private int height;
    private volatile boolean surround;
    private Thread video,sound;

    volatile String url="",title="",problem="";
    volatile boolean busy,back,forward,playing,hasMedia;
    volatile int second,length;
    volatile String encoder="";
    volatile int sentFps,sentKbps,watching,viewers,congested;
    volatile double frameMillis;
    private long suspendedAt;
    private boolean resume;

    private double pointerX=-1,pointerY=-1;
    private long pointerMoved;
    private int pointerSent=-1;

    HostShow(BlockPos pos,SpeakerSystem speakers) { this.pos=pos; this.speakers=speakers; }

    // ---------------------------------------------------------------- page

    boolean opened() { return browser!=null || bare; }
    Phase phase() { return phase; }
    int stream() { return stream; }
    boolean live() { return phase==Phase.LIVE; }
    boolean held() { return held || secret; }
    boolean secret() { return secret; }

    // Opens the page on the render thread. Returns an error key, or null.
    String open(String address,boolean own,CinemaState settings,int resumeAt) {
        problem="";
        if (browser!=null) { browser.open(address,own); return null; }
        tuner.quality(settings.quality);
        height=tuner.plan().height();
        surround=false;
        if (bare) url=address;
        else try {
            browser=CinemaBrowser.create(address,own,height,tuner.plan().fps(),surround,surface,this);
            url=address;
            if (resumeAt>0) browser.resumeAt(resumeAt);
        } catch (RuntimeException | LinkageError unavailable) {
            System.getLogger("MineOS Cinema").log(System.Logger.Level.WARNING,"Cannot open the projector browser",unavailable);
            return "browserDown";
        }
        if (local==null) local=speakers.open(80);
        return null;
    }
    void close() {
        stopThreads();
        phase=Phase.PRIVATE;
        stream=0;
        if (browser!=null) browser.shut();
        browser=null;
        speakers.close(local);
        local=null;
        surface.close();
    }

    // ---------------------------------------------------------------- broadcast

    void starting() { phase=Phase.STARTING; startedAt=Clock.now(); }
    void refused() { if (phase==Phase.STARTING) { phase=Phase.PRIVATE; held=false; } }
    // The server never answered, for example because it runs an older version.
    boolean unanswered() { return phase==Phase.STARTING && Clock.now()-startedAt>6000; }
    private long startedAt;
    boolean shared() { return shared; }
    void share(boolean on) { shared=on; if (stream!=0) ClientPlayNetworking.send(CinemaMessage.of(CinemaMessage.SHARE,pos,b->b.writeBoolean(on))); }
    void started(int id,int maxHeight,int maxFps,int maxKbps) {
        var oldVideo=video;
        var oldSound=sound;
        stopThreads();
        stream=id;
        tuner.limits(maxHeight,maxFps,maxKbps);
        sender=ClientPlayNetworking.getSender();
        pending=new AtomicInteger();
        keyWanted=true;
        watchedUntil=Clock.now()+3000;
        phase=Phase.LIVE;
        // A pause or a password field outlives a lost connection, and the server is told again.
        if (held()) hold(held);
        if (shared) share(true);
        if (resume) { resume=false; if (browser!=null) browser.playPause(); }
        sounds.clear();
        video=Thread.ofPlatform().daemon().name("Cinema picture").priority(Thread.NORM_PRIORITY-1).start(()->{ if (after(oldVideo)) pictures(id); });
        sound=Thread.ofPlatform().daemon().name("Cinema sound").start(()->{ if (after(oldSound)) sounds(id); });
    }
    // The encoder belongs to its thread, so the next one waits until the last one has let go.
    private static boolean after(Thread old) {
        try { if (old!=null) old.join(3000); return true; }
        catch (InterruptedException stop) { return false; }
    }
    // Nothing leaves this computer after this call, whatever the server does.
    void ended() {
        stream=0;
        stopThreads();
        phase=Phase.PRIVATE;
        held=shared=false;
        watching=viewers=0;
    }
    // The connection is gone. The page waits a few minutes for the player to come back.
    void suspend() {
        // Only a page that was on the air may go on the air again by itself.
        wasLive=phase==Phase.LIVE || phase==Phase.STARTING || phase==Phase.SUSPENDED && wasLive;
        stream=0;
        stopThreads();
        if (phase!=Phase.SUSPENDED) resume=playing;
        if (playing && browser!=null) browser.playPause();
        phase=Phase.SUSPENDED;
        suspendedAt=Clock.now();
        speakers.close(local);
        local=null;
    }
    boolean expired() { return phase==Phase.SUSPENDED && Clock.now()-suspendedAt>180_000; }
    // Returns true when the broadcast goes on, false when the page only stays open for its owner.
    boolean awake() {
        if (local==null) local=speakers.open(80);
        if (wasLive) return true;
        phase=Phase.PRIVATE;
        if (resume) { resume=false; if (browser!=null) browser.playPause(); }
        return false;
    }
    private boolean wasLive;

    private void stopThreads() {
        phase=phase==Phase.LIVE?Phase.PRIVATE:phase;
        var a=video;
        var b=sound;
        video=sound=null;
        if (a!=null) a.interrupt();
        if (b!=null) b.interrupt();
        surface.wake();
    }
    void askKey() { keyWanted=true; watchedUntil=Clock.now()+3000; surface.wake(); }
    void hold(boolean on) {
        held=on;
        if (stream!=0) ClientPlayNetworking.send(CinemaMessage.of(CinemaMessage.HOLD,pos,b->b.writeBoolean(held())));
        if (!held()) askKey();
    }

    void feedback(int viewers,int watching,int congested,int skips) {
        this.viewers=viewers;
        this.watching=watching;
        this.congested=congested;
        if (watching>0) watchedUntil=Clock.now()+3000;
        tuner.feedback(watching,congested,skips,pending.get()>FULL,frameMillis);
    }

    // Client tick. The flag tells whether this player sees the picture now.
    void tick(CinemaState settings,boolean visible,CinemaPrefs prefs) {
        if (!opened()) return;
        // A field may vanish together with its page or frame, without a word.
        if (secret) fields();
        tuner.quality(settings.quality);
        tuner.personal(prefs.maxHeight);
        var plan=tuner.plan();
        if (plan.height()!=height) {
            height=plan.height();
            if (browser!=null) browser.sharpness(height);
        }
        kbps=plan.kbps();
        streamFps=plan.fps();
        watched=Clock.now()<watchedUntil && !held();
        // An unwatched page keeps playing its sound, but there is no reason to draw it 60 times.
        int wanted=visible || phase==Phase.LIVE && watched?plan.fps():4;
        if (wanted!=fps) { fps=wanted; if (browser!=null) browser.rate(fps); }
        pointerTick();
    }

    private void pointerTick() {
        if (phase!=Phase.LIVE || !watched) return;
        boolean shown=pointerX>=0 && Clock.now()-pointerMoved<4000;
        int now=shown?Input.unit(pointerX)<<16|Input.unit(pointerY):-1;
        if (now==pointerSent) return;
        pointerSent=now;
        var data=new byte[]{(byte)(shown?1:0),(byte)(now>>24),(byte)(now>>16),(byte)(now>>8),(byte)now};
        send(new CinemaMedia(stream,CinemaMedia.POINTER,0,Clock.now(),(short)0,(short)1,data));
    }
    double pointerX() { return Clock.now()-pointerMoved<4000?pointerX:-1; }
    double pointerY() { return pointerY; }

    private void send(CinemaMedia m) {
        var out=sender;
        if (out==null || m.stream()==0 || m.stream()!=stream) return;
        int size=m.data().length+32;
        var count=pending;
        count.addAndGet(size);
        out.sendPacket(m,future->count.addAndGet(-size));
    }

    private void pictures(int id) {
        VideoEncoder encoder=null;
        long known=-1,due=0,last=0,counted=System.nanoTime(),spent=0;
        int sequence=0,frames=0,bytes=0,polish=0,failures=0;
        var pace=new TokenBucket(400_000,64*1024,System.nanoTime());
        try {
            while (stream==id && !Thread.currentThread().isInterrupted()) {
                long now=System.nanoTime();
                if (now-counted>=1_000_000_000L) {
                    double seconds=(now-counted)/1e9;
                    sentFps=(int)Math.round(frames/seconds);
                    sentKbps=(int)(bytes*8/seconds/1000);
                    frameMillis=frames==0?0:spent/1e6/frames;
                    counted=now;
                    frames=bytes=0;
                    spent=0;
                }
                if (!MediaRuntime.ready() || !watched && !keyWanted) { Thread.sleep(40); continue; }
                if (held()) { Thread.sleep(40); keyWanted=true; continue; }
                if (pending.get()>FULL) { Thread.sleep(15); continue; }
                boolean changed=surface.version()!=known,key=keyWanted;
                // A still page is sent twice more, which removes the blur of the last movement.
                boolean finish=!changed && polish>0 && now-last>250_000_000L;
                if (!changed && !key && !finish) { surface.await(known,60); continue; }
                if (now<due) TimeUnit.NANOSECONDS.sleep(due-now);
                if (held()) continue;
                int w=surface.width()&~1,h=surface.height()&~1;
                if (w<16 || h<16) { Thread.sleep(20); continue; }
                int rate=streamFps;
                boolean fits=encoder!=null && encoder.width==w && encoder.height==h && encoder.fps==rate;
                if (fits && Math.abs(encoder.kbps()-kbps)>encoder.kbps()/8) fits=encoder.retune(kbps);
                if (!fits) {
                    if (encoder!=null) encoder.close();
                    encoder=VideoEncoder.open(w,h,rate,kbps,CinemaPrefs.INSTANCE.hardwareEncoder);
                    if (encoder==null) {
                        problem="noEncoder";
                        if (++failures>5) return;
                        Thread.sleep(1000);
                        continue;
                    }
                    this.encoder=encoder.name();
                    tuner.hardware(encoder.hardware());
                    key=true;
                }
                long begin=System.nanoTime();
                long version=surface.version();
                long time=surface.read(w,h,encoder);
                if (time<0) continue;
                if (key) keyWanted=false;
                int number=sequence;
                var packets=new java.util.ArrayList<VideoEncoder.Packet>(1);
                // A repeated picture belongs to the present, not to the time of its last change.
                if (!encoder.encode(changed?time:Clock.now(),key,packets::add)) { encoder.close(); encoder=null; continue; }
                spent+=System.nanoTime()-begin;
                // The field got the focus while this picture was being encoded.
                if (held()) { keyWanted=true; continue; }
                for (var p:packets) {
                    bytes+=p.data().length;
                    transmit(id,encoder,p,number++,pace);
                }
                sequence=number;
                frames++;
                known=version;
                polish=changed?2:polish-1;
                last=System.nanoTime();
                due=Math.max(due+1_000_000_000L/rate,last-1_000_000_000L/rate);
            }
        } catch (InterruptedException stop) { /* The show ended. */ }
        catch (RuntimeException | LinkageError broken) {
            problem="noEncoder";
            System.getLogger("MineOS Cinema").log(System.Logger.Level.WARNING,"Picture encoder stopped",broken);
        } finally { if (encoder!=null) encoder.close(); }
    }

    // Header of every frame: codec, width, height. A late viewer needs nothing else.
    static final int HEADER=5;
    static byte[] pack(int codec,int w,int h,byte[] data) {
        var out=new byte[data.length+HEADER];
        out[0]=(byte)codec;
        out[1]=(byte)(w>>8); out[2]=(byte)w;
        out[3]=(byte)(h>>8); out[4]=(byte)h;
        System.arraycopy(data,0,out,HEADER,data.length);
        return out;
    }
    private void transmit(int id,VideoEncoder encoder,VideoEncoder.Packet p,int number,TokenBucket pace) throws InterruptedException {
        var data=pack(encoder.wire(),encoder.width,encoder.height,p.data());
        int parts=(data.length+CinemaMedia.PART-1)/CinemaMedia.PART;
        if (parts>CinemaMedia.MAX_PARTS) { keyWanted=true; return; }
        // Large frames leave in small steps, so game packets and sound pass in between.
        pace.rate(Math.max(500_000,kbps*125*3.0),96*1024);
        for (int i=0;i<parts;i++) {
            if (stream!=id || held()) return;
            int from=i*CinemaMedia.PART,size=Math.min(CinemaMedia.PART,data.length-from);
            var part=new byte[size];
            System.arraycopy(data,from,part,0,size);
            long wait=pace.spend(size,System.nanoTime());
            if (wait>0) TimeUnit.NANOSECONDS.sleep(Math.min(wait,200_000_000L));
            send(new CinemaMedia(id,p.key()?CinemaMedia.KEYFRAME:CinemaMedia.VIDEO,number,p.time(),(short)i,(short)parts,part));
        }
    }

    // ---------------------------------------------------------------- sound

    private record Pcm(long time,float[][] sound) {}
    private final ArrayBlockingQueue<Pcm> sounds=new ArrayBlockingQueue<>(50);
    private long began=-1,samples;

    // Sound of the page, on a browser thread. Its own sample count gives steady time stamps.
    @Override public void sound(float[][] in) {
        long arrived=Clock.now()-in[0].length*1000L/Opus.RATE;
        long time=began+samples*1000/Opus.RATE;
        if (began<0 || Math.abs(arrived-time)>120) { began=arrived; samples=0; time=arrived; }
        samples+=in[0].length;
        boolean silent=true;
        check:
        for (var c:in) for (float x:c) if (x>1e-5f || x<-1e-5f) { silent=false; break check; }
        var out=local;
        // Silence is not sent: the receivers fill the gap themselves.
        if (silent && ++quiet>25) return;
        if (!silent) quiet=0;
        if (out!=null) out.push(time,in);
        if (phase==Phase.LIVE && !held) sounds.offer(new Pcm(time,in));
    }
    private int quiet=100;

    private void sounds(int id) {
        Opus.Encoder[] encoders=null;
        // Browser blocks are usually 20 ms, but any size is cut to the frames of the codec.
        float[][] rest=null;
        int filled=0,sequence=0;
        long start=0;
        try {
            while (stream==id && !Thread.currentThread().isInterrupted()) {
                var next=sounds.poll(200,TimeUnit.MILLISECONDS);
                if (next==null || !MediaRuntime.ready()) { filled=0; continue; }
                int pairs=next.sound.length>=6?3:1;
                if (encoders==null || encoders.length!=pairs) {
                    if (encoders!=null) for (var e:encoders) e.close();
                    encoders=new Opus.Encoder[pairs];
                    for (int i=0;i<pairs;i++) encoders[i]=new Opus.Encoder(pairs==1?160:i==0?128:80);
                    rest=new float[pairs*2][Opus.FRAME];
                    filled=0;
                }
                int n=next.sound[0].length;
                if (filled==0 || Math.abs(next.time-(start+filled*1000L/Opus.RATE))>40) { filled=0; start=next.time; }
                for (int i=0;i<n;) {
                    int take=Math.min(Opus.FRAME-filled,n-i);
                    for (int c=0;c<rest.length;c++) System.arraycopy(next.sound[Math.min(c,next.sound.length-1)],i,rest[c],filled,take);
                    filled+=take;
                    i+=take;
                    if (filled<Opus.FRAME) break;
                    ByteBuf out=Unpooled.buffer(800);
                    out.writeByte(pairs);
                    boolean ready=true;
                    for (int p=0;p<pairs;p++) {
                        var data=encoders[p].encode(rest[p*2],rest[p*2+1]);
                        if (data==null) { ready=false; continue; }
                        out.writeShort(data.length);
                        out.writeBytes(data);
                    }
                    if (ready && out.readableBytes()<=4096) {
                        var bytes=new byte[out.readableBytes()];
                        out.readBytes(bytes);
                        send(new CinemaMedia(id,CinemaMedia.AUDIO,sequence++,start,(short)0,(short)1,bytes));
                    }
                    out.release();
                    filled=0;
                    start=next.time+i*1000L/Opus.RATE;
                }
            }
        } catch (InterruptedException stop) { /* The show ended. */ }
        catch (RuntimeException | LinkageError broken) {
            problem="noSound";
            System.getLogger("MineOS Cinema").log(System.Logger.Level.WARNING,"Sound encoder stopped",broken);
        } finally { if (encoders!=null) for (var e:encoders) if (e!=null) e.close(); }
    }

    // ---------------------------------------------------------------- control

    // Actions of this player (own) or of a player who shares the control.
    void apply(ByteBuf b,boolean own) {
        if (browser==null) return;
        // Guests act in the browser of this player: only when invited, never during a pause or
        // next to a password, and without the shortcuts that reach the clipboard.
        if (!own && (!shared || held() || !harmless(b))) return;
        switch (b.readUnsignedByte()) {
            case Input.MOVE -> { double x=Input.fraction(b.readShort()),y=Input.fraction(b.readShort()); pointer(x,y); browser.move(x,y); }
            case Input.PRESS,Input.RELEASE -> {
                boolean down=b.getByte(b.readerIndex()-1)==Input.PRESS;
                int button=Math.clamp(b.readByte(),0,2);
                double x=Input.fraction(b.readShort()),y=Input.fraction(b.readShort());
                pointer(x,y);
                browser.button(down,button,x,y);
            }
            case Input.WHEEL -> {
                double x=Input.fraction(b.readShort()),y=Input.fraction(b.readShort());
                float amount=b.readFloat();
                if (Float.isFinite(amount)) browser.wheel(x,y,Math.clamp(amount,-20f,20f),b.readByte()&7);
            }
            case Input.KEY_DOWN -> browser.key(true,b.readInt(),b.readInt(),b.readByte()&15);
            case Input.KEY_UP -> browser.key(false,b.readInt(),b.readInt(),b.readByte()&15);
            case Input.TYPE -> { var text=CinemaMessage.text(b); if (text.length()<=512) browser.type(text); }
            case Input.OPEN -> browser.open(CinemaMessage.text(b),own);
            case Input.BACK -> { if (browser.canGoBack()) browser.goBack(); }
            case Input.FORWARD -> { if (browser.canGoForward()) browser.goForward(); }
            case Input.RELOAD -> browser.reload();
            case Input.STOP -> browser.stopLoad();
            case Input.PLAY -> browser.playPause();
            case Input.SEEK -> browser.seek(Math.clamp(b.readInt(),-3600,3600));
            case Input.ZOOM -> browser.zoom(Math.clamp(b.readByte(),-1,1));
            default -> {}
        }
    }
    static boolean harmless(ByteBuf b) {
        int at=b.readerIndex(),op=b.getUnsignedByte(at);
        if (op==Input.PRESS || op==Input.RELEASE) return b.getByte(at+1)!=2;
        if (op!=Input.KEY_DOWN && op!=Input.KEY_UP) return true;
        int key=b.getInt(at+1),modifiers=b.getByte(at+9);
        boolean shift=(modifiers&1)!=0,control=(modifiers&2)!=0,command=(modifiers&8)!=0;
        // GLFW numbers: 260 is Insert, 261 is Delete, 340 and above are the modifier keys themselves.
        return !control && !command && !(shift && (key==260 || key==261)) && key!=341 && key!=343 && key!=345 && key!=347;
    }
    private void pointer(double x,double y) {
        if (Math.abs(x-pointerX)+Math.abs(y-pointerY)<.0005) return;
        pointerX=x;
        pointerY=y;
        pointerMoved=Clock.now();
    }
    void focus(boolean on) { if (browser!=null) browser.setFocus(on); }
    void handover(UUID target) {
        String address=url;
        int at=hasMedia?second:0;
        ClientPlayNetworking.send(CinemaMessage.of(CinemaMessage.HANDOVER,pos,b->{
            b.writeLong(target.getMostSignificantBits());
            b.writeLong(target.getLeastSignificantBits());
            CinemaMessage.text(b,address);
            b.writeInt(at);
        }));
    }

    // ---------------------------------------------------------------- events of the page

    @Override public void address(String url) { this.url=url; problem=""; }
    @Override public void title(String title) { this.title=title; }
    @Override public void loading(boolean busy,boolean back,boolean forward) { this.busy=busy; this.back=back; this.forward=forward; }
    @Override public void failed(String url,int code,String text) { problem="page "+text; }
    @Override public void crashed() { problem="crashed"; }
    @Override public void fields() {
        boolean on=browser!=null && browser.secret();
        if (on==secret) return;
        secret=on;
        // Hidden before the next frame leaves; the audience sees a notice instead.
        Minecraft.getInstance().execute(()->{ if (phase==Phase.LIVE) hold(held); });
    }
    @Override public void script(String line) {
        var words=line.split(" ");
        try {
            if (words[0].equals("format")) problem="format";
            else if (words[0].equals("media")) {
                hasMedia=words.length==4;
                if (!hasMedia) { playing=false; second=length=0; return; }
                playing=words[1].equals("1");
                second=Integer.parseInt(words[2]);
                length=Integer.parseInt(words[3]);
            }
        } catch (NumberFormatException ignored) { /* Written by the page itself. */ }
    }
}
