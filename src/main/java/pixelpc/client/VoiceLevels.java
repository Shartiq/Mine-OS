package pixelpc.client;

import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

// UI writes on the client thread. Each output thread reads its own sender's level.
final class VoiceLevels {
    private final ConcurrentHashMap<UUID,Integer> levels=new ConcurrentHashMap<>();

    int get(UUID sender) { return levels.getOrDefault(sender,100); }

    void set(UUID sender,int percent) {
        if (percent>=100) levels.remove(sender);
        else levels.put(sender,Math.max(0,percent));
    }

    byte[] mix(UUID sender,byte[] pcm) {
        return DesktopAudio.mix(DesktopAudio.scale(pcm,get(sender)));
    }
}
