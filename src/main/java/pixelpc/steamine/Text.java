package pixelpc.steamine;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.List;

// Small UTF-8 line files with atomic replacement.
final class Text {
    private Text() {}

    static List<String> read(Path file) {
        if (!Files.isRegularFile(file)) return List.of();
        try { return Files.readAllLines(file,StandardCharsets.UTF_8); }
        catch (IOException e) { return List.of(); }
    }

    static void write(Path root,Path file,List<String> lines) throws IOException {
        Files.createDirectories(root);
        Path tmp=Files.createTempFile(root,"steamine-",".tmp");
        try {
            Files.write(tmp,lines,StandardCharsets.UTF_8);
            Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING);
        } finally { Files.deleteIfExists(tmp); }
    }
}
