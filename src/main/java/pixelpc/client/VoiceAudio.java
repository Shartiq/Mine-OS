package pixelpc.client;

import java.util.*;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;
import javax.sound.sampled.*;
import pixelpc.Voice;

// Device access stays on daemon threads. Only the explicit talk button starts capture.
final class VoiceAudio {
    private static final AudioFormat FORMAT=new AudioFormat(16000,16,1,true,false);
    private final AudioFormat output;
    VoiceAudio() { this(FORMAT); }
    VoiceAudio(AudioFormat output) { this.output=output; }
    private final ArrayBlockingQueue<byte[]> outgoing=new ArrayBlockingQueue<>(4);
    private final Map<UUID,Speaker> speakers=new HashMap<>();
    private volatile int generation;
    private volatile boolean talking;
    volatile boolean failed;
    private long deadline;

    boolean talking() { return talking; }

    void press() {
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

    synchronized void release() {
        generation++;
        talking=false;
        outgoing.clear();
    }

    byte[] poll() { return outgoing.poll(); }

    void play(Voice packet) { play(packet.sender(),packet.pcm()); }

    void play(UUID sender,byte[] pcm) {
        speakers.values().removeIf(s->!s.running);
        if (speakers.size()>=8 && !speakers.containsKey(sender)) return;
        speakers.computeIfAbsent(sender,id->new Speaker()).frames.offer(pcm);
    }

    boolean active(UUID sender) {
        var speaker=speakers.get(sender);
        return speaker!=null && speaker.running;
    }

    void silence(UUID sender) {
        var speaker=speakers.remove(sender);
        if (speaker!=null) speaker.stop();
    }

    void close() {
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

        Speaker() {
            Thread.ofPlatform().daemon().name("Minecord output").start(()->{
                try (SourceDataLine out=AudioSystem.getSourceDataLine(output)) {
                    out.open(output,(int)output.getFrameRate()*output.getFrameSize()/5);
                    line=out;
                    out.start();
                    while (running) {
                        byte[] frame=frames.poll(1,TimeUnit.SECONDS);
                        if (frame==null || !running) break;
                        out.write(frame,0,frame.length);
                    }
                } catch (LineUnavailableException | InterruptedException | RuntimeException e) {
                    failed=true;
                } finally { running=false; }
            });
        }
    }
}
