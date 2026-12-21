package pixelpc.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

// One power sequence per workstation. No deferred playback when the user unmutes.
final class PowerChime {
    interface Output {
        Runnable play(long position,String clip,float volume);
    }
    private static final class Phrase {
        final boolean on;
        final ArrayList<Runnable> stops=new ArrayList<>();
        int age;
        Phrase(boolean on) { this.on=on; }
        void stop() { stops.forEach(Runnable::run); }
    }
    private final Map<Long,Phrase> playing=new HashMap<>();

    void start(long position,boolean on) {
        if (DesktopAudio.muted()) { clear(); return; }
        var previous=playing.get(position);
        if (previous!=null) {
            if (previous.on==on) return;
            previous.stop();
        }
        playing.put(position,new Phrase(on));
    }

    void tick(Output output) {
        if (playing.isEmpty()) return;
        if (DesktopAudio.muted()) { clear(); return; }
        playing.entrySet().removeIf(entry->{
            var phrase=entry.getValue();
            int age=phrase.age++;
            if (age==0 || (age==22 && phrase.on)) {
                String clip=age==22?"post":phrase.on?"power_on":"power_off";
                phrase.stops.add(output.play(entry.getKey(),clip,(age==22?.85f:.4f)*DesktopAudio.gain()));
            }
            return age>=150;
        });
    }

    void clear() {
        playing.values().forEach(Phrase::stop);
        playing.clear();
    }
}
