package pixelpc;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.UUID;

// A private login per player and monitor. The first seat keeps legacy profile and guild ownership.
record Workstation(UUID device, UUID account) {
    static Workstation resolve(Path dir, UUID player, String dimension, long position) throws IOException {
        return resolve(dir,player,dimension+"/"+position);
    }

    static Workstation resolve(Path dir, UUID player, String address) throws IOException {
        Files.createDirectories(dir);
        Path binding=dir.resolve(player+".station");
        if (Files.notExists(binding)) {
            Path tmp=Files.createTempFile(dir,"station-", ".tmp");
            try {
                Files.writeString(tmp,UUID.randomUUID()+"\n"+address);
                Files.move(tmp,binding);
            } finally { Files.deleteIfExists(tmp); }
        }
        String[] data=Files.readString(binding).split("\n",-1);
        if (data.length!=2 || data[1].isBlank()) throw new IOException("Invalid station binding");
        UUID seed=UUID.fromString(data[0]);
        UUID device=UUID.nameUUIDFromBytes((seed+"/"+player+"/"+address).getBytes(StandardCharsets.UTF_8));
        return new Workstation(device,address.equals(data[1])?player:device);
    }
}
