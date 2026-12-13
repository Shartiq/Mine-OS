package pixelpc.client;

import java.nio.file.Files;

public class DesktopPreferencesTest {
    public static void main(String[] args) throws Exception {
        var dir=Files.createTempDirectory("mine-os-test");
        var file=dir.resolve("desktop.properties");
        try {
            var prefs=new DesktopPreferences(file);
            assert !prefs.aurora && prefs.shortcuts;
            prefs.aurora=true;
            prefs.shortcuts=false;
            prefs.save();
            var next=new DesktopPreferences(file);
            assert next.aurora && !next.shortcuts && !prefs.saveFailed;
            next.aurora=false;
            next.save();
            assert !new DesktopPreferences(file).aurora;
            Files.writeString(file,"wallpaper=unknown\nshortcuts=oops");
            var fallback=new DesktopPreferences(file);
            assert !fallback.aurora && fallback.shortcuts;
        } finally {
            Files.deleteIfExists(file);
            Files.delete(dir);
        }
    }
}
