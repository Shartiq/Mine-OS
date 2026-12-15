package pixelpc.client;

import java.util.*;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;
import javax.sound.sampled.*;
import pixelpc.Voice;

// Device access stays on daemon threads. Only the explicit talk button starts capture.
public final class VoiceAudio {
    private static final AudioFormat FORMAT=new AudioFormat(16000,16,1,true,false);
    private final AudioFormat output;
    public VoiceAudio() { this(FORMAT); }
    public VoiceAudio(AudioFormat output) { this.output=output; }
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

    public void press() {
        if (talking) return;
        failed=false;
        int id=++generation;
        deadline=System.nanoTime()+30_000_000_000L;
        talking=true;
        Thread.ofPlatform().daemon().name("Minecord input").start(()->{
            try (TargetDataLine mic=AudioSystem.getTargetDataLine(FORMAT)) {
                if (id!=generation) return;
                mic.open(FORMAT,Voice.SIZE*4);
                if (id!=generation) return;
                mic.start();
                while (id==generation && System.nanoTime()<deadline) {
                    byte[] data=new byte[Voice.SIZE];
                    if (mic.read(data,0,data.length)!=data.length) break;
                    synchronized(this) {
                        if (id==generation) outgoing.offer(data);
                    }
                }
            } catch (LineUnavailableException | RuntimeException ex) {
                if (id==generation) failed=true;
            } finally {
                if (id==generation) talking=false;
            }
        });
    }

    public synchronized void release() {
        generation++;
        talking=false;
        outgoing.clear();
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
