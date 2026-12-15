package pixelpc.client;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

// UI writes on the client thread. Each output thread reads its own sender's level.
final class VoiceLevels {
    private record Level(int percent,int restore) {}
    private static final Level FULL=new Level(100,100);
    private final ConcurrentHashMap<UUID,Level> levels=new ConcurrentHashMap<>();

    int get(UUID sender) { return levels.getOrDefault(sender,FULL).percent(); }

    void set(UUID sender,int percent) {
        if (percent>=100) levels.remove(sender);
        else if (percent>0) levels.put(sender,new Level(percent,percent));
        else levels.put(sender,new Level(0,levels.getOrDefault(sender,FULL).restore()));
    }

    void toggle(UUID sender) {
        Level current=levels.getOrDefault(sender,FULL);
        set(sender,current.percent()==0?current.restore():0);
    }

    void step(UUID sender,int direction) {
        set(sender,get(sender)+5*Integer.signum(direction));
    }

    byte[] mix(UUID sender,byte[] pcm) {
        return DesktopAudio.mix(DesktopAudio.scale(pcm,get(sender)));
    }
}
