package pixelpc;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;

final class ServerSettings {
    static final List<String> KEYS=List.of("guest","local","voice","camera","speakers","purchases");
    private final Path file;
    private Set<String> enabled=Set.of();
    private boolean initialized;
    ServerSettings(Path root) { file=root.resolve("mine-os.properties"); }
    boolean allows(String key) { return enabled.contains(key); }
    String status() {
        var result=new StringJoiner("   ","Mine-OS  ","");
        for (var key:KEYS) result.add(key+"="+allows(key));
        return result.toString();
    }
    void load() throws IOException {
        var p=new Properties();
        try (var in=Files.newInputStream(file)) { p.load(in); }
        catch (NoSuchFileException missing) {
            if (initialized) throw missing;
            persist(Set.copyOf(KEYS));
            return;
        }
        var next=new HashSet<String>();
        for (String key:p.stringPropertyNames())
            if (!KEYS.contains(key)) throw new IOException("Unknown Mine-OS setting: "+key);
        for (String key:KEYS) {
            String value=p.getProperty(key,"true").strip();
            if (value.equalsIgnoreCase("true")) next.add(key);
            else if (!value.equalsIgnoreCase("false")) throw new IOException("Expected true or false for "+key);
        }
        enabled=Set.copyOf(next);
        initialized=true;
    }
    void set(String key,boolean value) throws IOException {
        if (!initialized) throw new IOException("Fix mine-os.properties and reload first");
        if (!KEYS.contains(key)) throw new IllegalArgumentException(key);
        var next=new HashSet<>(enabled);
        if (value) next.add(key); else next.remove(key);
        persist(next);
    }
    private void persist(Set<String> next) throws IOException {
        var p=new Properties();
        for (var key:KEYS) p.setProperty(key,Boolean.toString(next.contains(key)));
        Path tmp=Files.createTempFile(file.getParent(),"mine-os-", ".tmp");
        try {
            try (var out=Files.newOutputStream(tmp)) { p.store(out,"Mine-OS server settings"); }
            try { Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING); }
            catch (AtomicMoveNotSupportedException ex) { Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING); }
            enabled=Set.copyOf(next);
            initialized=true;
        } finally { Files.deleteIfExists(tmp); }
    }
}
