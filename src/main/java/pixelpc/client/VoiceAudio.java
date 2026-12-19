package pixelpc.client;

import java.util.*;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;
import javax.sound.sampled.*;
import pixelpc.Voice;

// Device access stays on daemon threads. Capture requires a held button or explicit voice activation.
public final class VoiceAudio {
    private static final AudioFormat FORMAT=new AudioFormat(16000,16,1,true,false);
    private final AudioFormat output;
    public VoiceAudio() { this(FORMAT); }
    @FunctionalInterface interface Input {
        TargetDataLine acquire() throws LineUnavailableException;
    }
    private static final Set<VoiceAudio> capturing=java.util.concurrent.ConcurrentHashMap.newKeySet();
    private final Input input;
    private TargetDataLine capture;

    public VoiceAudio(AudioFormat output) { this(output,()->AudioSystem.getTargetDataLine(FORMAT)); }
    VoiceAudio(AudioFormat output,Input input) { this.output=output; this.input=input; }

    static void disconnect() {
        for (var audio:capturing.toArray(VoiceAudio[]::new)) audio.release();
    }
    private final ArrayBlockingQueue<byte[]> outgoing=new ArrayBlockingQueue<>(4);
    private final Map<UUID,Speaker> speakers=new HashMap<>();
    private final VoiceLevels levels=new VoiceLevels();
    public int volume(UUID sender) { return levels.get(sender); }
    public void toggleVolume(UUID sender) { levels.toggle(sender); }
    public void stepVolume(UUID sender,int direction) { levels.step(sender,direction); }
    public void volume(UUID sender,int percent) { levels.set(sender,percent); }
    private volatile int generation;
    private volatile boolean talking;
    private volatile boolean failed;
    public void resetFailure() { failed=false; }
    public boolean failed() { return failed; }
    private long deadline;

    public static int rms(byte[] frame) {
        long sum=0;
        for (int i=0;i+1<frame.length;i+=2) {
            int sample=(frame[i]&255) | (frame[i+1]<<8);
            sum+=(long)sample*sample;
        }
        return (int)Math.sqrt(sum/Math.max(1,frame.length/2));
    }

    public boolean talking() { return talking; }

    private volatile int threshold=900;
    private volatile long lastSpeech;
    public boolean transmitting() { return talking && System.nanoTime()-lastSpeech<150_000_000L; }
    public int threshold() { return threshold; }
    public void adjust(int step) { threshold=Math.clamp(threshold+step*100,100,5000); }

    static final class Gate {
        private int tail;
        boolean pass(byte[] data,int threshold) {
            if (rms(data)>=threshold) tail=7;
            if (tail==0) return false;
            tail--;
            return true;
        }
    }

    public void press() { start(false); }
    public void activate() { start(true); }
    private synchronized void start(boolean automatic) {
        if (talking) return;
        lastSpeech=System.nanoTime()-1_000_000_000L;
        failed=false;
        int id=++generation;
        deadline=System.nanoTime()+30_000_000_000L;
        talking=true;
        capturing.add(this);
        Thread.ofPlatform().daemon().name("Minecord input").start(()->{
            try (TargetDataLine mic=input.acquire()) {
                if (id!=generation) return;
                mic.open(FORMAT,Voice.SIZE*4);
                synchronized(this) {
                    if (id!=generation) return;
                    capture=mic;
                }
                mic.start();
                var gate=new Gate();
                while (id==generation && (automatic || System.nanoTime()<deadline)) {
                    byte[] data=new byte[Voice.SIZE];
                    if (mic.read(data,0,data.length)!=data.length) break;
                    synchronized(this) {
                        if (id==generation && (!automatic || gate.pass(data,threshold))) {
                            lastSpeech=System.nanoTime();
                            outgoing.offer(data);
                        }
                    }
                }
            } catch (LineUnavailableException | RuntimeException ex) {
                if (id==generation) failed=true;
            } finally {
                synchronized(this) {
                    if (id==generation) {
                        capture=null;
                        talking=false;
                        capturing.remove(this);
                    }
                }
            }
        });
    }

    public synchronized void release() {
        generation++;
        talking=false;
        outgoing.clear();
        capturing.remove(this);
        // A driver may be blocked in read(). Close the old line off the game thread.
        var line=capture;
        capture=null;
        if (line!=null) Thread.ofPlatform().daemon().name("Minecord release").start(line::close);
    }

    public byte[] poll() { return outgoing.poll(); }

    public void play(Voice packet) { play(packet.sender(),packet.pcm()); }

    public void play(UUID sender,byte[] pcm) {
        speakers.values().removeIf(s->!s.running);
        if (speakers.size()>=8 && !speakers.containsKey(sender)) return;
        speakers.computeIfAbsent(sender,Speaker::new).frames.offer(pcm);
    }

    public boolean active(UUID sender) {
        var speaker=speakers.get(sender);
        return speaker!=null && speaker.running;
    }

    public void silence(UUID sender) {
        var speaker=speakers.remove(sender);
        if (speaker!=null) speaker.stop();
    }

    public void close() {
        release();
        for (var speaker:speakers.values()) speaker.stop();
        speakers.clear();
    }

    private final class Speaker {
        volatile boolean running=true;
        final ArrayBlockingQueue<byte[]> frames=new ArrayBlockingQueue<>(6);
        private volatile SourceDataLine line;

        void stop() {
            running=false;
            frames.clear();
            var out=line;
            if (out!=null && out.isOpen()) out.flush();
        }

        Speaker(UUID sender) {
            Thread.ofPlatform().daemon().name("Minecord output").start(()->{
                try (SourceDataLine out=AudioSystem.getSourceDataLine(output)) {
                    out.open(output,(int)output.getFrameRate()*output.getFrameSize()/5);
                    line=out;
                    out.start();
                    while (running) {
                        byte[] frame=frames.poll(1,TimeUnit.SECONDS);
                        if (frame==null || !running) break;
                        out.write(levels.mix(sender,frame),0,frame.length);
                    }
                } catch (LineUnavailableException | InterruptedException | RuntimeException e) {
                    failed=true;
                } finally { running=false; }
            });
        }
    }
}
