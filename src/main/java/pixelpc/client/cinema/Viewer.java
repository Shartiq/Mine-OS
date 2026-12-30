package pixelpc.client.cinema;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.util.ArrayDeque;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.core.BlockPos;
import pixelpc.cinema.CinemaMedia;
import pixelpc.cinema.CinemaMessage;

// The show of another player on this computer: no browser, only a decoder thread, the sound of the
// speakers, and a short queue of pictures that are shown exactly when their sound is heard.
final class Viewer {
    final int stream;
    final BlockPos pos;
    final int soundRange;
    private final SpeakerSystem speakers;
    final SpeakerSystem.Stream sound;
    private final Assembler assembler=new Assembler();
    private final ArrayBlockingQueue<Object> work=new ArrayBlockingQueue<>(240);
    private final Picture.Pool pool=new Picture.Pool();
    private final ArrayDeque<Picture> shown=new ArrayDeque<>();
    private volatile boolean running=true,needKey;
    private volatile String decoder="";
    // Smallest difference between arrival and time stamp in the last seconds.
    private long offset=Long.MAX_VALUE,offsetNext=Long.MAX_VALUE,offsetAt;
    // Nearer shows have used up the number of pictures this player allows.
    boolean crowded;
    private volatile int delay=240;
    private int underruns,refused;
    private volatile long noVideoUntil;
    private long calmSince=Clock.now(),lastKey,lastPicture;
    private boolean askedVideo=true,askedAudio=true;
    private int ticks,frames,lost;
    volatile int fps,kbps,width,height;
    private int bytes;
    double pointerX=-1,pointerY=-1;
    long latency; // Time from the browser of the host to this screen, valid on one computer.

    Viewer(int stream,BlockPos pos,int soundRange,SpeakerSystem speakers) {
        this.stream=stream; this.pos=pos; this.soundRange=soundRange; this.speakers=speakers;
        sound=speakers.open(delay);
        Thread.ofPlatform().daemon().name("Cinema viewer "+stream).priority(Thread.NORM_PRIORITY-1).start(this::run);
    }
    void close() {
        running=false;
        work.clear();
        work.offer(this);
        speakers.close(sound);
        synchronized (shown) { while (!shown.isEmpty()) shown.poll().release(); }
    }

    // ---------------------------------------------------------------- network, client thread

    void receive(CinemaMedia m) {
        bytes+=m.data().length+32;
        long now=Clock.now();
        if (m.kind()==CinemaMedia.POINTER) {
            var d=m.data();
            if (d.length!=5) return;
            boolean visible=d[0]!=0;
            pointerX=visible?((d[1]&255)<<8|d[2]&255)/65535.0:-1;
            pointerY=((d[3]&255)<<8|d[4]&255)/65535.0;
            return;
        }
        // Old packets of a stalled connection say nothing about the present delay.
        long lag=now-m.time();
        if (m.kind()==CinemaMedia.AUDIO || m.part()==0) {
            offsetNext=Math.min(offsetNext,lag);
            offset=Math.min(offset,lag);
            if (now-offsetAt>5000) { offset=offsetNext; offsetNext=Long.MAX_VALUE; offsetAt=now; }
        }
        if (m.kind()==CinemaMedia.AUDIO) { work.offer(m); return; }
        var frame=assembler.add(m);
        if (frame!=null) { if (!work.offer(frame)) { assembler.reset(); lost++; } }
        else if (assembler.broken() && m.part()==0) askKey();
    }
    private void askKey() {
        long now=Clock.now();
        if (now-lastKey<700) return;
        lastKey=now;
        watch(true);
    }
    private void watch(boolean key) {
        if (!ClientPlayNetworking.canSend(CinemaMessage.TYPE)) return;
        ClientPlayNetworking.send(CinemaMessage.of(CinemaMessage.WATCH,pos,b->{
            b.writeInt(stream);
            b.writeBoolean(askedVideo);
            b.writeBoolean(askedAudio);
            b.writeBoolean(key);
        }));
    }
    // The flag tells whether the player had the screen in view in the last seconds.
    void tick(CinemaPrefs prefs,boolean allowed) {
        long now=Clock.now();
        // Behind the player the picture is not needed. The sound goes on without it.
        // Without the codecs nothing can be shown, so nothing is requested either.
        boolean ready=MediaRuntime.ready(),video=ready && now>=noVideoUntil && allowed && !prefs.hidden,audio=ready && !prefs.muted && prefs.volume>0;
        if (video!=askedVideo || audio!=askedAudio) {
            boolean back=video && !askedVideo;
            askedVideo=video;
            askedAudio=audio;
            if (back) assembler.reset();
            if (!video) synchronized (shown) { while (shown.size()>1) shown.poll().release(); }
            watch(back);
        }
        if (needKey) { needKey=false; assembler.reset(); askKey(); }
        // Adapt the reserve: up at once after a gap, down slowly while everything is smooth.
        if (sound.underruns!=underruns) {
            underruns=sound.underruns;
            if (now-calmSince>1500) delay=Math.min(900,delay+70);
            calmSince=now;
        } else if (now-calmSince>15_000 && delay>170) { delay-=10; calmSince=now-5000; }
        sound.target=delay;
        if (++ticks%20!=0) return;
        fps=frames;
        kbps=bytes*8/1000;
        frames=bytes=0;
        int skipped=Math.min(255,lost);
        lost=0;
        if (ClientPlayNetworking.canSend(CinemaMessage.TYPE)) ClientPlayNetworking.send(CinemaMessage.of(CinemaMessage.STATS,pos,b->{
            b.writeInt(stream);
            b.writeShort(delay);
            b.writeByte(Math.min(255,fps));
            b.writeByte(skipped);
        }));
    }
    int delay() { return delay; }
    String decoder() { return decoder; }
    boolean waiting() { return width==0 || assembler.broken() && Clock.now()-lastPicture>1500; }

    // ---------------------------------------------------------------- decoder thread

    private void run() {
        VideoDecoder video=null;
        Opus.Decoder[] audio=null;
        try {
            while (running) {
                var item=work.poll(250,TimeUnit.MILLISECONDS);
                if (item==null || !running) continue;
                if (!MediaRuntime.ready()) continue;
                if (item instanceof CinemaMedia m) {
                    ByteBuf b=Unpooled.wrappedBuffer(m.data());
                    int pairs=b.readUnsignedByte();
                    if (pairs!=1 && pairs!=3) continue;
                    if (audio==null || audio.length!=pairs) {
                        if (audio!=null) for (var d:audio) d.close();
                        audio=new Opus.Decoder[pairs];
                        for (int i=0;i<pairs;i++) audio[i]=new Opus.Decoder();
                    }
                    var out=new float[pairs*2][];
                    boolean complete=true;
                    for (int i=0;i<pairs && complete;i++) {
                        int size=b.isReadable(2)?b.readUnsignedShort():0;
                        if (size<1 || size>b.readableBytes()) { complete=false; break; }
                        var pcm=audio[i].decode(m.data(),b.readerIndex(),size);
                        b.skipBytes(size);
                        if (pcm==null || i>0 && pcm[0].length!=out[0].length) complete=false; else { out[i*2]=pcm[0]; out[i*2+1]=pcm[1]; }
                    }
                    if (complete) {
                        sound.push(m.time(),out);
                        if (listener!=null) listener.accept(this,out);
                    }
                } else if (item instanceof Assembler.Frame f) {
                    if (f.data().length<=HostShow.HEADER) continue;
                    int codec=f.data()[0],w=(f.data()[1]&255)<<8|f.data()[2]&255,h=(f.data()[3]&255)<<8|f.data()[4]&255;
                    if (codec!=VideoEncoder.H264 && codec!=VideoEncoder.VP9 || w<16 || h<16 || w>4096 || h>2304) continue;
                    if (f.key() && (video==null || video.wire()!=codec || w!=width || h!=height)) {
                        if (video!=null) video.close();
                        int choice=CinemaPrefs.INSTANCE.hardwareDecoder;
                        video=VideoDecoder.open(codec,choice==1 || choice==0 && h>=1000,pool);
                        if (video==null) {
                            // This computer cannot decode the picture. Try again later and later.
                            decoder="none";
                            noVideoUntil=Clock.now()+Math.min(120_000L,4000L<<Math.min(5,refused++));
                            continue;
                        }
                        refused=0;
                        decoder=video.hardware()?"gpu":"cpu";
                        width=w;
                        height=h;
                    }
                    if (video==null) continue;
                    if (!video.decode(f.data(),HostShow.HEADER,f.time(),this::add,w,h)) {
                        needKey=true;
                        // A complete picture that fails means a lost decoder, for example after a driver reset.
                        if (f.key()) { video.close(); video=null; }
                    }
                }
            }
        } catch (InterruptedException stop) { /* Closed. */ }
        catch (RuntimeException | LinkageError broken) {
            decoder="none";
            System.getLogger("MineOS Cinema").log(System.Logger.Level.WARNING,"Cinema decoder stopped",broken);
        } finally {
            if (video!=null) video.close();
            if (audio!=null) for (var d:audio) if (d!=null) d.close();
            pool.close();
        }
    }
    private void add(Picture p) {
        synchronized (shown) {
            if (!running) { p.release(); return; }
            // The queue is short. A computer that cannot keep up shows fewer pictures, not old ones.
            while (shown.size()>=24) shown.poll().release();
            shown.add(p);
        }
    }

    // ---------------------------------------------------------------- render thread

    // Time stamp that should be visible now: the sound leads, without sound the network does.
    long clock() {
        long heard=sound.clock();
        if (heard!=Long.MIN_VALUE) return heard;
        return offset==Long.MAX_VALUE?Long.MIN_VALUE:Clock.now()-offset-delay;
    }
    // For tests: sees every picture at the moment it goes to the graphics card.
    static java.util.function.BiConsumer<Viewer,Picture> watcher;
    // For tests: hears every decoded sound on its way to the speakers.
    static java.util.function.BiConsumer<Viewer,float[][]> listener;
    // The newest due picture, or null when the last one stays. The caller releases it.
    Picture poll() {
        long now=clock();
        Picture best=null;
        synchronized (shown) {
            while (!shown.isEmpty() && (shown.peek().time<=now+4 || shown.peek().time>now+3000)) {
                if (best!=null) best.release();
                best=shown.poll();
            }
        }
        if (best!=null) {
            frames++;
            lastPicture=Clock.now();
            latency=lastPicture-best.time;
            if (watcher!=null) watcher.accept(this,best);
        }
        return best;
    }
    int alive() { return pool.alive.get(); }
}
