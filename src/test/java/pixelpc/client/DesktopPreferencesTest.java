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
            prefs.animations=false;
            assert prefs.bar(123)==123;
            prefs.taskbar=4;
            prefs.accent=3;
            prefs.quiet=prefs.muted=true;
            prefs.volume=65;
            for (int i=0;i<DesktopPreferences.BACKGROUNDS.size();i++) {
                prefs.wallpaper=i;
                prefs.save();
                var next=new DesktopPreferences(file);
                assert next.taskbar==4 && next.bar(123)==DesktopPreferences.BARS[4];
                assert next.volume==65 && next.output()==0 && next.quiet && !next.animations && next.accent==3;
                assert next.wallpaper==i && !next.shortcuts && !prefs.saveFailed;
            }
            var retro=new DesktopPreferences(file,true);
            assert retro.output()==0 && retro.wallpaper==0 && retro.shortcuts;
            assert retro.taskbar==0;
            retro.taskbar=7;
            retro.wallpaper=4;
            retro.save();
            var modern=new DesktopPreferences(file);
            assert modern.taskbar==4 && new DesktopPreferences(file,true).taskbar==7;
            assert modern.wallpaper==8 && !modern.shortcuts && modern.output()==0;
            modern.save();
            assert new DesktopPreferences(file,true).wallpaper==4;
            Files.writeString(file,"wallpaper=bliss\nshortcuts=false");
            var migrated=new DesktopPreferences(file);
            assert migrated.wallpaper==0 && !migrated.shortcuts;
            Files.writeString(file,"wallpaper=unknown\nshortcuts=oops");
            var fallback=new DesktopPreferences(file);
            assert fallback.wallpaper==0 && fallback.shortcuts;
            assert migrated.volume==100 && migrated.animations && !migrated.quiet;
            Files.writeString(file,"volume=oops\naccent=99");
            var bad=new DesktopPreferences(file);
            assert bad.output()==100 && bad.color()==DesktopPreferences.COLORS[5];
            var pcm=new byte[]{0,-128,-2,127};
            DesktopAudio.set(50);
            assert java.util.Arrays.equals(DesktopAudio.mix(pcm),new byte[]{0,-64,-1,63});
            DesktopAudio.set(0);
            assert java.util.Arrays.equals(DesktopAudio.mix(pcm),new byte[4]);
            DesktopAudio.set(100);
            assert DesktopAudio.mix(pcm)==pcm && pcm[1]==-128;
            var log=new NotificationLog();
            for (int i=0;i<40;i++) log.post("test",""+i,null);
            assert log.items.size()==32 && log.unread==32 && log.items.getFirst().detail().equals("39");
            log.open();
            log.scroll(50);
            assert log.offset==27 && log.unread==0 && log.ticks==0;
            log.post("test","live",null);
            assert log.offset==0 && log.unread==0;
            log.clear();
            assert log.items.isEmpty();
            System.out.println("Preferences, audio and notifications passed. Keyboard: "+new KeyboardLayout().current());
        } finally {
            Files.deleteIfExists(file);
            Files.delete(dir);
        }
    }
}
