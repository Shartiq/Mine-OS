package pixelpc.client;

import java.nio.file.Files;

public class DesktopPreferencesTest {
    public static void main(String[] args) throws Exception {
        var dir=Files.createTempDirectory("mine-os-test");
        var file=dir.resolve("desktop.properties");
        try {
            var prefs=new DesktopPreferences(file);
            assert prefs.wallpaper==0 && prefs.shortcuts;
            assert DesktopPreferences.BACKGROUNDS.size()==9;
            assert DesktopPreferences.BACKGROUNDS.getFirst().equals("aurora");
            prefs.shortcuts=false;
            for (int i=0;i<DesktopPreferences.BACKGROUNDS.size();i++) {
                prefs.wallpaper=i;
                prefs.save();
                var next=new DesktopPreferences(file);
                assert next.wallpaper==i && !next.shortcuts && !prefs.saveFailed;
            }
            Files.writeString(file,"wallpaper=bliss\nshortcuts=false");
            var migrated=new DesktopPreferences(file);
            assert migrated.wallpaper==0 && !migrated.shortcuts;
            Files.writeString(file,"wallpaper=unknown\nshortcuts=oops");
            var fallback=new DesktopPreferences(file);
            assert fallback.wallpaper==0 && fallback.shortcuts;
            System.out.println("Nine wallpaper choices and legacy settings passed");
        } finally {
            Files.deleteIfExists(file);
            Files.delete(dir);
        }
    }
}
