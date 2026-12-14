package pixelpc.client;

import java.io.IOException;
import java.nio.file.*;
import java.util.Properties;

// Per-player workstation preferences. Do not store open documents or relaunch apps.
final class WindowLayout {
    private final Path file;
    private final Properties entries=new Properties();
    boolean failed;

    WindowLayout(Path file) {
        this.file=file;
        if (file==null) return;
        try (var in=Files.newInputStream(file)) {
            entries.load(in);
        } catch (NoSuchFileException ignored) {
        } catch (IOException | IllegalArgumentException ex) { failed=true; }
    }

    WindowFrame create(DesktopApp app,int depth) {
        var frame=new WindowFrame(app.window(),depth);
        String value=entries.getProperty(app.getClass().getName());
        if (value!=null) frame.restore(value);
        return frame;
    }

    void remember(DesktopApp app,WindowFrame frame) {
        if (file==null) return;
        String key=app.getClass().getName(), value=frame.encode();
        if (!failed && value.equals(entries.getProperty(key))) return;
        entries.setProperty(key,value);
        try {
            Files.createDirectories(file.getParent());
            var tmp=Files.createTempFile(file.getParent(),"windows-",".tmp");
            try {
                try (var out=Files.newOutputStream(tmp)) { entries.store(out,"Mine-OS windows"); }
                Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING);
                failed=false;
            } finally { Files.deleteIfExists(tmp); }
        } catch (IOException ex) { failed=true; }
    }
}
