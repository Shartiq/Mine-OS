package pixelpc;

import java.nio.file.Files;

public class ServerSettingsTest {
    public static void main(String[] args) throws Exception {
        var dir=Files.createTempDirectory("mine-os-rules");
        var file=dir.resolve("mine-os.properties");
        try {
            var settings=new ServerSettings(dir);
            settings.load();
            assert ServerSettings.KEYS.stream().allMatch(settings::allows);
            for (String key:ServerSettings.KEYS) {
                settings.set(key,false);
                var next=new ServerSettings(dir);
                next.load();
                assert !next.allows(key);
            }
            settings.set("camera",true);
            Files.writeString(file,"camera=false\nvoice=bad\n");
            try { settings.load(); throw new AssertionError(); } catch (java.io.IOException expected) {}
            assert settings.allows("camera") && !settings.allows("voice");
            var broken=new ServerSettings(dir);
            try { broken.load(); throw new AssertionError(); } catch (java.io.IOException expected) {}
            assert ServerSettings.KEYS.stream().noneMatch(broken::allows);
            Files.writeString(file,"voice=false\n");
            settings.load();
            assert settings.allows("local") && !settings.allows("voice");
            System.out.println("Server settings defaults, persistence, malformed input and reload OK");
        } finally { Files.deleteIfExists(file); Files.delete(dir); }
    }
}
