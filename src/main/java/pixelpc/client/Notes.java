package pixelpc.client;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import net.fabricmc.loader.api.FabricLoader;

final class Notes {
    static final int LIMIT = 1024;
    private final Path file = FabricLoader.getInstance().getConfigDir().resolve("mine-os-notes.txt");
    String text = "";
    boolean dirty, failed;
    private boolean loaded;

    void load() {
        if (loaded) return;
        try {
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
