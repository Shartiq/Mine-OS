package pixelpc.client;

import java.io.IOException;
import java.nio.file.*;
import java.util.Properties;

final class DesktopPreferences {
    boolean aurora;
    boolean shortcuts=true;
    boolean saveFailed;
    private final Path file;

    DesktopPreferences(Path file) {
        this.file=file;
        Properties p=new Properties();
        try (var in=Files.newInputStream(file)) {
            p.load(in);
            aurora="aurora".equals(p.getProperty("wallpaper"));
            shortcuts=!"false".equals(p.getProperty("shortcuts"));
        } catch (NoSuchFileException ignored) {
            // First launch.
        } catch (IOException | IllegalArgumentException ex) {
            System.err.println("Mine-OS desktop preferences: "+ex);
        }
    }

    void save() {
        Properties p=new Properties();
        p.setProperty("wallpaper",aurora?"aurora":"bliss");
        p.setProperty("shortcuts",Boolean.toString(shortcuts));
        try {
            Files.createDirectories(file.getParent());
            Path tmp=Files.createTempFile(file.getParent(),"mine-os-", ".tmp");
            try {
                try (var out=Files.newOutputStream(tmp)) { p.store(out,"Mine-OS"); }
                Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING);
            } finally {
                Files.deleteIfExists(tmp);
            }
            saveFailed=false;
        } catch (IOException ex) {
            saveFailed=true;
            System.err.println("Mine-OS desktop preferences: "+ex);
        }
    }
}
