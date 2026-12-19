package pixelpc.client;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

// One short phrase per workstation. No deferred playback when the user unmutes.
final class PowerChime {
    interface Output {
        Runnable play(long position,float pitch,float volume);
    }
    private static final float[] UP={.75f,1f,1.25f,1.5f}, DOWN={1.25f,1f,.75f};
    private static final class Phrase {
        final boolean on;
        final float[] pitches;
        final ArrayList<Runnable> stops=new ArrayList<>();
        int age;
        Phrase(boolean on) { this.on=on; pitches=on?UP:DOWN; }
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
            if (age%3==0 && age/3<phrase.pitches.length) {
                phrase.stops.add(output.play(entry.getKey(),phrase.pitches[age/3],.32f*DesktopAudio.gain()));
            }
            // Retain stop handles while the final note decays.
            return age>=3*phrase.pitches.length+40;
        });
    }

    void clear() {
        playing.values().forEach(Phrase::stop);
        playing.clear();
    }
}
