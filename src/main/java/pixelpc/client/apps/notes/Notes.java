package pixelpc.client.apps.notes;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.UUID;

final class Notes {
    static final int LIMIT = 1024;
    private final Path file,legacy;

    Notes() { file=legacy=null; loaded=true; }
    boolean temporary() { return file==null; }

    Notes(Path config,UUID device) {
        file=config.resolve("mine-os-notes").resolve(device+".txt");
        legacy=config.resolve("mine-os-notes.txt");
    }
    String text = "";
    boolean dirty, failed;
    private boolean loaded;

    void load() {
        if (loaded) return;
        try {
            Files.createDirectories(file.getParent());
            if (Files.notExists(file) && Files.exists(legacy)) {
                Path first=file.getParent().resolve("legacy-device");
                if (Files.notExists(first)) Files.writeString(first,file.getFileName().toString(),java.nio.file.StandardOpenOption.CREATE_NEW);
                if (Files.readString(first).equals(file.getFileName().toString())) Files.copy(legacy,file);
            }
            if (Files.exists(file)) text = Files.readString(file);
            loaded = true;
            failed = false;
        } catch (IOException e) {
            failed = true;
        }
    }

    void edit(String value) {
        if (loaded && !value.equals(text)) {
            text = value;
            dirty = true;
        }
    }

    void save() {
        if (temporary()) { dirty=false; return; }
        if (!dirty) return;
        try {
            Path tmp = Files.createTempFile(file.getParent(), "mine-os", ".tmp");
            Files.writeString(tmp, text);
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            dirty = failed = false;
        } catch (IOException e) {
            failed = true;
        }
    }
}
