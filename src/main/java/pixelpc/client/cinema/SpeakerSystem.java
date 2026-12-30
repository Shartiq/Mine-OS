package pixelpc.client.cinema;

import static org.lwjgl.openal.AL10.*;
import static org.lwjgl.openal.AL11.AL_SAMPLE_OFFSET;
import static org.lwjgl.openal.ALC10.*;
import static org.lwjgl.openal.EXTEfx.*;

import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import org.lwjgl.openal.AL;
import org.lwjgl.openal.ALC;
import org.lwjgl.openal.ALCCapabilities;
import org.lwjgl.openal.ALCapabilities;
import org.lwjgl.openal.EXTDisconnect;
import org.lwjgl.openal.EXTSourceRadius;
import org.lwjgl.openal.EXTThreadLocalContext;
import org.lwjgl.openal.SOFTHRTF;
import org.lwjgl.openal.SOFTLoopback;
import org.lwjgl.openal.SOFTSourceLatency;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import pixelpc.cinema.Channel;

// Plays every show through its physical speakers. It owns a separate OpenAL context, so reloading
// the game's sounds does not interrupt a film. Each speaker is one mono source; all sources of a
// show are fed and started together and therefore stay in step to the sample.
final class SpeakerSystem {
    // A speaker as the room sees it now. Occlusion runs from 0 (free line) to 1 (behind walls).
    record Speaker(long id,double x,double y,double z,Channel channel,float volume,float occlusion) {}
    record Scene(List<Speaker> speakers,float volume,float bass,float surround,boolean surroundMix,float range) {}
    record Listener(double x,double y,double z,float fx,float fy,float fz,float ux,float uy,float uz,float reverb,float decay) {}
    private record Block(long time,float[][] sound) {}

    static final int BLOCK_MS=20;

    final class Stream {
        // Total delay between the time stamp of a sound and the moment it is heard.
        volatile int target;
        volatile Scene scene=new Scene(List.of(),1,1,1,true,48);
        private final ConcurrentLinkedDeque<Block> waiting=new ConcurrentLinkedDeque<>();
        private final Mixer mixer=new Mixer();
        private final Map<Long,Voice> voices=new HashMap<>();
        // Time stamps of the blocks queued in OpenAL, oldest first.
        private final ArrayDeque<Long> queued=new ArrayDeque<>();
        private long expected=-1;
        private boolean playing;
        private int length=Opus.FRAME;
        private volatile long heard=Long.MIN_VALUE,heardAt;
        private volatile float level;
        // Milliseconds of sound in reserve beyond the target. They only delay the show.
        private double surplus;
        // End of the last sound when the queue ran dry, until it is known whether something was missing.
        private long dry=-1;
        int underruns;

        Stream(int target) { this.target=target; }

        // Channels of one block, all of the same length. Called from decoder or capture threads.
        void push(long time,float[][] sound) {
            if (waiting.size()>200) waiting.pollFirst();
            waiting.addLast(new Block(time,sound));
        }
        // Time stamp that is audible at this moment, or Long.MIN_VALUE without running sound.
        long clock() {
            long h=heard;
            return h==Long.MIN_VALUE?h:h+(System.nanoTime()-heardAt)/1_000_000;
        }
        float level() { return level; }
        void flush() { waiting.clear(); }
        private int ahead() { return Math.max(2,Math.min(5,target/BLOCK_MS-1)); }

        private void step() {
            var s=scene;
            sync(s);
            if (voices.isEmpty()) { drain(); return; }
            Voice first=voices.values().iterator().next();
            if (playing) {
                int done=alGetSourcei(first.source,AL_BUFFERS_PROCESSED);
                boolean stopped=alGetSourcei(first.source,AL_SOURCE_STATE)!=AL_PLAYING;
                for (var v:voices.values()) v.collect(done);
                for (int i=0;i<done && !queued.isEmpty();i++) queued.pollFirst();
                if (stopped) {
                    // Nothing left to play: collect a reserve again before going on.
                    for (var v:voices.values()) v.reset();
                    queued.clear();
                    playing=false;
                    heard=Long.MIN_VALUE;
                    level=0;
                    dry=expected;
                }
            }
            // After a stall the queue may hold too much. Skip to the newest part at once.
            var newest=waiting.peekLast();
            var oldest=waiting.peekFirst();
            // Silence is not sent, so an empty queue is a fault only when the sound goes on without a gap.
            if (dry>=0 && oldest!=null) { if (oldest.time-dry<BLOCK_MS*2) underruns++; dry=-1; }
            if (newest!=null && newest.time-oldest.time>target+700) {
                while (oldest!=null && newest.time-oldest.time>target) { waiting.pollFirst(); oldest=waiting.peekFirst(); }
                expected=-1;
            }
            if (!playing) {
                if (oldest==null || newest.time-oldest.time+BLOCK_MS<target) return;
                // A burst after a pause brings more than the reserve. The older part would only add delay.
                while (newest.time-oldest.time>target) { waiting.pollFirst(); oldest=waiting.peekFirst(); }
                expected=-1;
                surplus=0;
            }
            while (queued.size()<ahead() && !waiting.isEmpty()) queue(s);
            if (!playing && !queued.isEmpty()) {
                IntBuffer all=sources();
                alSourcePlayv(all);
                MemoryUtil.memFree(all);
                playing=true;
            }
            measure(first);
            for (var v:voices.values()) v.place(s);
        }

        private void queue(Scene s) {
            var next=waiting.peekFirst();
            float[][] sound;
            long time;
            boolean gap=expected>=0 && next.time-expected>=BLOCK_MS && next.time-expected<3000;
            // Silence is the place to catch up without anybody hearing it.
            if (surplus>BLOCK_MS*2 && expected>=0 && (gap || next.time>=expected-BLOCK_MS*2 && silent(next.sound))) {
                if (!gap) waiting.pollFirst();
                expected=(gap?expected:next.time)+BLOCK_MS;
                surplus-=BLOCK_MS;
                return;
            }
            if (gap) {
                // The sender leaves out silence. Fill the gap to keep the clock running.
                sound=new float[2][length];
                time=expected;
            } else {
                waiting.pollFirst();
                if (expected>=0 && next.time<expected-BLOCK_MS*2) return; // Too old after a jump.
                sound=next.sound;
                time=next.time;
                length=sound[0].length;
            }
            expected=time+length*1000L/Opus.RATE;
            var roles=EnumSet.noneOf(Channel.class);
            for (var v:voices.values()) roles.add(v.speaker.channel);
            var parts=mixer.split(sound,roles,s.surroundMix);
            for (var v:voices.values()) v.queue(parts.get(v.speaker.channel));
            queued.addLast(time);
        }

        private static boolean silent(float[][] sound) {
            for (var c:sound) for (float x:c) if (Math.abs(x)>.0008f) return false;
            return true;
        }

        private void measure(Voice first) {
            if (!playing || queued.isEmpty()) return;
            double offset,latency=0;
            if (latencyKnown) try (var stack=MemoryStack.stackPush()) {
                var values=stack.mallocDouble(2);
                SOFTSourceLatency.alGetSourcedvSOFT(first.source,SOFTSourceLatency.AL_SEC_OFFSET_LATENCY_SOFT,values);
                offset=values.get(0);
                latency=values.get(1);
            } else offset=alGetSourcei(first.source,AL_SAMPLE_OFFSET)/(double)Opus.RATE;
            long now=queued.peekFirst()+(long)((offset-latency)*1000);
            heard=now;
            heardAt=System.nanoTime();
            // The clocks of two computers differ slightly. A change of up to one percent in speed
            // keeps the reserve at its target and cannot be heard.
            // Counted is what is left to play, so sound that was skipped a moment ago is not skipped twice.
            var newest=waiting.peekLast();
            double reserve=queued.size()*(double)BLOCK_MS-(offset-latency)*1000+(newest==null?0:Math.max(0,newest.time+BLOCK_MS-expected));
            // A slow sound device needs its own share, there is nothing to catch up below that.
            surplus=reserve-Math.max(target,latency*1000+ahead()*BLOCK_MS);
            float pitch=(float)(1+Math.clamp(surplus/8000,-.005,.01));
            for (var v:voices.values()) v.pitch(pitch);
        }

        // Adds and removes sources when the speakers of the show change.
        private void sync(Scene s) {
            boolean changed=voices.size()!=s.speakers.size();
            for (var speaker:s.speakers) {
                var v=voices.get(speaker.id);
                if (v==null) changed=true;
                else { changed|=v.speaker.channel!=speaker.channel; v.speaker=speaker; }
            }
            if (!changed) return;
            // A new set starts together, which is simpler and safer than joining a running queue.
            drain();
            for (var v:voices.values()) v.delete();
            voices.clear();
            var count=new HashMap<Channel,Integer>();
            for (var speaker:s.speakers) count.merge(speaker.channel,1,Integer::sum);
            for (var speaker:s.speakers) {
                if (voices.size()>=32) break;
                var v=new Voice(speaker);
                v.share=(float)(1/Math.sqrt(count.get(speaker.channel)));
                voices.put(speaker.id,v);
            }
        }
        private void drain() {
            for (var v:voices.values()) v.reset();
            queued.clear();
            playing=false;
            heard=Long.MIN_VALUE;
            if (voices.isEmpty()) while (waiting.size()>20) waiting.pollFirst();
        }
        private IntBuffer sources() {
            var all=MemoryUtil.memAllocInt(voices.size());
            for (var v:voices.values()) all.put(v.source);
            return all.flip();
        }
        private void delete() {
            for (var v:voices.values()) v.delete();
            voices.clear();
            waiting.clear();
        }

        private final class Voice {
            final int source=alGenSources();
            final int filter=effects?alGenFilters():0;
            Speaker speaker;
            float share=1,gain=-1,pitch=1,occluded=-1;
            private int count;

            Voice(Speaker speaker) {
                this.speaker=speaker;
                occluded=speaker.occlusion;
                alSourcef(source,AL_ROLLOFF_FACTOR,0);
                if (radius) alSourcef(source,EXTSourceRadius.AL_SOURCE_RADIUS,speaker.channel==Channel.SUB?3f:.6f);
                if (effects) {
                    alFilteri(filter,AL_FILTER_TYPE,AL_FILTER_LOWPASS);
                    org.lwjgl.openal.AL11.alSource3i(source,AL_AUXILIARY_SEND_FILTER,slot,0,AL_FILTER_NULL);
                }
            }
            void queue(float[] mono) {
                int buffer=spare.isEmpty()?alGenBuffers():spare.removeLast();
                ShortBuffer pcm=MemoryUtil.memAllocShort(mono.length);
                float peak=0;
                for (int i=0;i<mono.length;i++) {
                    float x=mono[i];
                    peak=Math.max(peak,Math.abs(x));
                    // Soft limit instead of hard clipping.
                    if (x>.9f) x=.9f+(x-.9f)/(1+(x-.9f)*10); else if (x<-.9f) x=-.9f+(x+.9f)/(1-(x+.9f)*10);
                    pcm.put(i,(short)(Math.clamp(x,-1f,1f)*32767));
                }
                alBufferData(buffer,AL_FORMAT_MONO16,pcm,Opus.RATE);
                MemoryUtil.memFree(pcm);
                alSourceQueueBuffers(source,buffer);
                count++;
                level=Math.max(level*.9f,peak);
            }
            void collect(int done) {
                for (int i=0;i<done && count>0 && alGetSourcei(source,AL_BUFFERS_PROCESSED)>0;i++) { spare.addLast(alSourceUnqueueBuffers(source)); count--; }
            }
            void reset() {
                alSourceStop(source);
                while (count>0) { spare.addLast(alSourceUnqueueBuffers(source)); count--; }
                // Buffers must not stay attached, or OpenAL keeps the old offset.
                alSourcei(source,AL_BUFFER,0);
            }
            void pitch(float value) { if (Math.abs(value-pitch)>.0004f) { pitch=value; alSourcef(source,AL_PITCH,value); } }

            // Position relative to the listener keeps precision far from the world origin.
            void place(Scene s) {
                var ear=listener;
                double dx=speaker.x-ear.x,dy=speaker.y-ear.y,dz=speaker.z-ear.z;
                double distance=Math.sqrt(dx*dx+dy*dy+dz*dz);
                alSource3f(source,AL_POSITION,(float)dx,(float)dy,(float)dz);
                float near=3,fade=(float)Math.pow(Math.clamp(1-(distance-near)/Math.max(1,s.range-near),0,1),1.6);
                float part=switch (speaker.channel) { case SUB -> s.bass; case SIDE_LEFT,SIDE_RIGHT -> s.surround; default -> 1; };
                float next=Math.min(4,s.volume*part*speaker.volume*share*fade);
                occluded+=(speaker.occlusion-occluded)*.12f;
                // Bass passes through walls better than voices.
                float wall=speaker.channel==Channel.SUB?occluded*.45f:occluded;
                if (!effects) next*=1-.65f*wall;
                if (Math.abs(next-gain)>.001f) { gain=next; alSourcef(source,AL_GAIN,next); }
                if (!effects) return;
                alFilterf(filter,AL_LOWPASS_GAIN,1-.5f*wall);
                alFilterf(filter,AL_LOWPASS_GAINHF,Math.max(.02f,1-.96f*wall));
                alSourcei(source,AL_DIRECT_FILTER,filter);
            }
            void delete() {
                reset();
                alDeleteSources(source);
                if (effects) alDeleteFilters(filter);
            }
        }
    }

    // ---------------------------------------------------------------- device

    private final Set<Stream> streams=ConcurrentHashMap.newKeySet();
    private final Set<Stream> closing=ConcurrentHashMap.newKeySet();
    private final ArrayDeque<Integer> spare=new ArrayDeque<>();
    private volatile Listener listener=new Listener(0,0,0,0,0,-1,0,1,0,0,1);
    private volatile String wanted="";
    private volatile int wantedHrtf;
    private String opened;
    private int openedHrtf;
    private final boolean loopback;
    private long device,context;
    private ALCapabilities capabilities;
    private boolean effects,radius,latencyKnown,local;
    private int slot,effect;
    private float wet=-1,tail=-1;
    private volatile boolean running;
    private volatile String failure="";
    private long retryAt;

    SpeakerSystem() { this(false); }
    // The loopback device renders into memory instead of the headphones, for tests.
    SpeakerSystem(boolean loopback) { this.loopback=loopback; }

    Stream open(int target) {
        var stream=new Stream(target);
        streams.add(stream);
        start();
        return stream;
    }
    void close(Stream stream) { if (stream!=null && streams.remove(stream)) closing.add(stream); }
    void listener(Listener l) { listener=l; }
    // Device name as in the game's sound options, and HRTF: 0 like the driver, 1 on, 2 off.
    void output(String name,int hrtf) { wanted=name==null?"":name; wantedHrtf=hrtf; }
    String failure() { return failure; }
    int streams() { return streams.size(); }

    private synchronized void start() {
        if (running || loopback) return;
        running=true;
        Thread.ofPlatform().daemon().name("Cinema audio").priority(Thread.MAX_PRIORITY-2).start(()->{
            long idle=System.nanoTime();
            while (true) {
                if (!streams.isEmpty() || !closing.isEmpty()) idle=System.nanoTime();
                // The device is released a while after the last show ends. The lock keeps a new
                // show from starting a second thread before this one has let go.
                synchronized (this) {
                    if (streams.isEmpty() && closing.isEmpty() && System.nanoTime()-idle>5_000_000_000L || Thread.currentThread().isInterrupted()) {
                        shutdown();
                        running=false;
                        return;
                    }
                }
                try {
                    step();
                    Thread.sleep(6);
                } catch (InterruptedException stop) { Thread.currentThread().interrupt(); }
                catch (RuntimeException broken) {
                    // One bad show must not silence the others for good.
                    System.getLogger("MineOS Cinema").log(System.Logger.Level.WARNING,"Cinema sound starts again",broken);
                    failure=String.valueOf(broken.getMessage());
                    for (var s:streams) s.flush();
                    shutdown();
                    retryAt=System.nanoTime()+1_000_000_000L;
                }
            }
        });
    }

    // One round of the audio thread.
    void step() {
        if (context==0 || !Objects.equals(opened,wanted) || openedHrtf!=wantedHrtf || lost()) {
            if (System.nanoTime()<retryAt) return;
            shutdown();
            if (!setup()) { retryAt=System.nanoTime()+2_000_000_000L; return; }
        }
        enter();
        for (var s:closing) { s.delete(); closing.remove(s); }
        var ear=listener;
        try (var stack=MemoryStack.stackPush()) {
            alListenerfv(AL_ORIENTATION,stack.floats(ear.fx,ear.fy,ear.fz,ear.ux,ear.uy,ear.uz));
        }
        room(ear);
        for (var s:streams) s.step();
        int error=alGetError();
        if (error!=AL_NO_ERROR) failure="OpenAL "+Integer.toHexString(error);
    }
    private boolean lost() {
        return !loopback && ALC.getCapabilities()!=null && alcIsExtensionPresent(device,"ALC_EXT_disconnect")
            && alcGetInteger(device,EXTDisconnect.ALC_CONNECTED)==ALC_FALSE;
    }

    private boolean setup() {
        opened=wanted;
        openedHrtf=wantedHrtf;
        try {
            device=loopback?SOFTLoopback.alcLoopbackOpenDeviceSOFT((String)null):alcOpenDevice(opened.isEmpty()?null:opened);
            if (device==0 && !opened.isEmpty()) device=alcOpenDevice((String)null);
            if (device==0) { failure="no device"; return false; }
            ALCCapabilities caps=ALC.createCapabilities(device);
            var attributes=new ArrayList<Integer>();
            if (loopback) attributes.addAll(List.of(ALC_FREQUENCY,Opus.RATE,SOFTLoopback.ALC_FORMAT_CHANNELS_SOFT,SOFTLoopback.ALC_STEREO_SOFT,
                SOFTLoopback.ALC_FORMAT_TYPE_SOFT,SOFTLoopback.ALC_SHORT_SOFT));
            if (caps.ALC_SOFT_HRTF && openedHrtf!=0) attributes.addAll(List.of(SOFTHRTF.ALC_HRTF_SOFT,openedHrtf==1?ALC_TRUE:ALC_FALSE));
            attributes.add(0);
            var list=MemoryUtil.memAllocInt(attributes.size());
            attributes.forEach(list::put);
            context=alcCreateContext(device,list.flip());
            MemoryUtil.memFree(list);
            if (context==0) { alcCloseDevice(device); device=0; failure="no context"; return false; }
            // With a thread-local context the game's own sound engine is never touched.
            local=caps.ALC_EXT_thread_local_context;
            if (!local) { alcDestroyContext(context); alcCloseDevice(device); context=device=0; failure="old OpenAL"; return false; }
            EXTThreadLocalContext.alcSetThreadContext(context);
            capabilities=AL.createCapabilities(caps);
            alDistanceModel(AL_NONE);
            alListener3f(AL_POSITION,0,0,0);
            radius=capabilities.AL_EXT_SOURCE_RADIUS;
            latencyKnown=capabilities.AL_SOFT_source_latency;
            effects=caps.ALC_EXT_EFX;
            if (effects) {
                effect=alGenEffects();
                alEffecti(effect,AL_EFFECT_TYPE,AL_EFFECT_REVERB);
                slot=alGenAuxiliaryEffectSlots();
                wet=tail=-1;
                room(new Listener(0,0,0,0,0,-1,0,1,0,0,1));
            }
            alGetError();
            failure="";
            return true;
        } catch (RuntimeException | LinkageError broken) {
            failure=String.valueOf(broken.getMessage());
            shutdown();
            return false;
        }
    }
    private void enter() {
        if (loopback) { EXTThreadLocalContext.alcSetThreadContext(context); AL.setCurrentThread(capabilities); }
    }

    // A light echo that follows the size of the room around the listener.
    private void room(Listener ear) {
        if (!effects) return;
        float w=wet<0?ear.reverb:wet+(ear.reverb-wet)*.02f,t=tail<0?ear.decay:tail+(ear.decay-tail)*.02f;
        if (wet>=0 && Math.abs(w-wet)<.0005f && Math.abs(t-tail)<.002f) return;
        wet=w;
        tail=t;
        alEffectf(effect,AL_REVERB_DECAY_TIME,Math.clamp(t,.1f,4f));
        alEffectf(effect,AL_REVERB_DECAY_HFRATIO,.6f);
        alEffectf(effect,AL_REVERB_GAIN,.32f);
        alEffectf(effect,AL_REVERB_REFLECTIONS_DELAY,Math.clamp(t*.012f,.004f,.05f));
        alEffectf(effect,AL_REVERB_DIFFUSION,.9f);
        alAuxiliaryEffectSloti(slot,AL_EFFECTSLOT_EFFECT,effect);
        alAuxiliaryEffectSlotf(slot,AL_EFFECTSLOT_GAIN,Math.clamp(w,0f,1f));
    }

    void shutdown() {
        if (context!=0) {
            enter();
            for (var s:streams) { var keep=List.copyOf(s.waiting); s.delete(); s.waiting.addAll(keep); s.queued.clear(); s.playing=false; s.heard=Long.MIN_VALUE; }
            for (var s:closing) s.delete();
            for (int b:spare) alDeleteBuffers(b);
            spare.clear();
            if (effects) { alDeleteAuxiliaryEffectSlots(slot); alDeleteEffects(effect); }
            EXTThreadLocalContext.alcSetThreadContext(0);
            AL.setCurrentThread(null);
            alcDestroyContext(context);
        }
        // Also without a device, or this thread would wait for it for ever.
        closing.clear();
        if (device!=0) alcCloseDevice(device);
        device=context=0;
    }

    // Test access: renders interleaved stereo samples from the loopback device.
    void render(ShortBuffer out) { SOFTLoopback.alcRenderSamplesSOFT(device,out,out.remaining()/2); }
    // Names of the output devices, for the settings page.
    static List<String> devices() {
        try { return org.lwjgl.openal.ALUtil.getStringList(0,org.lwjgl.openal.ALC11.ALC_ALL_DEVICES_SPECIFIER); }
        catch (RuntimeException | LinkageError none) { return List.of(); }
    }
}
