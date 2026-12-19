package pixelpc.client;

import java.nio.file.Files;

public class DesktopPreferencesTest {
    public static void main(String[] args) throws Exception {
        var dir=Files.createTempDirectory("mine-os-test");
        var file=dir.resolve("desktop.properties");
        try {
            var prefs=new DesktopPreferences(file);
            assert prefs.firstRun && prefs.wallpaper==0 && prefs.shortcuts;
            var draft=prefs.draft();
            draft.theme=3;
            draft.step=2;
            draft.volume=35;
            draft.muted=draft.quiet=true;
            draft.shortcuts=false;
            prefs.checkpoint(draft);
            prefs=new DesktopPreferences(file);
            assert prefs.firstRun && prefs.volume==100 && prefs.wallpaper==0;
            draft=prefs.draft();
            assert draft.step==2 && draft.theme==3 && !draft.shortcuts && draft.volume==35;
            prefs.finish(draft);
            prefs=new DesktopPreferences(file);
            assert !prefs.firstRun && prefs.wallpaper==3 && !prefs.shortcuts && prefs.quiet && prefs.output()==0;
            prefs.checkpoint(prefs.draft());
            prefs.finish(null);
            assert !new DesktopPreferences(file).firstRun && prefs.volume==35;
            Files.delete(file);
            prefs=new DesktopPreferences(file);
            assert DesktopPreferences.BACKGROUNDS.size()==9;
            assert DesktopPreferences.BACKGROUNDS.getFirst().equals("aurora");
            var source=dir.resolve("source.png");
            var picture=new java.awt.image.BufferedImage(400,100,1);
            for (int x=110;x<290;x++) for (int y=0;y<100;y++) picture.setRGB(x,y,0xff00ff00);
            javax.imageio.ImageIO.write(picture,"png",source.toFile());
            Files.copy(source,dir.resolve("a.JPEG"));
            Files.writeString(dir.resolve("not-a-photo.txt"),"");
            assert WallpaperImage.folder(dir).equals(java.util.List.of(dir.resolve("a.JPEG"),source));
            Files.delete(dir.resolve("a.JPEG"));
            Files.delete(dir.resolve("not-a-photo.txt"));
            var full=WallpaperImage.read(source,false);
            assert full.getWidth()==400 && full.getHeight()==100 && full.getRGB(1,1)==0xff000000;
            var cropped=WallpaperImage.read(source);
            assert cropped.getWidth()==848 && cropped.getHeight()==480;
            assert cropped.getRGB(1,1)==0xff00ff00;
            WallpaperImage.save(cropped,prefs.imagePath());
            prefs.custom=true;
            prefs.save();
            assert new DesktopPreferences(file).custom && !new DesktopPreferences(file,true).custom;
            assert WallpaperImage.read(prefs.imagePath()).getRGB(400,200)==0xff00ff00;
            javax.imageio.ImageIO.write(picture,"jpeg",source.toFile());
            assert WallpaperImage.read(source).getHeight()==480;
            Files.writeString(source,"invalid");
            try { WallpaperImage.read(source); throw new AssertionError(); } catch (java.io.IOException expected) {}
            javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(8193,1,1),"png",source.toFile());
            try { WallpaperImage.read(source); throw new AssertionError(); } catch (java.io.IOException expected) {}
            try { WallpaperImage.read(source,false); throw new AssertionError(); } catch (java.io.IOException expected) {}
            Files.delete(source);
            Files.delete(prefs.imagePath());
            prefs.custom=false;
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
            assert DesktopPreferences.THEMES.size()==DesktopPreferences.BACKGROUNDS.size();
            modern.custom=true;
            for (int i=0;i<DesktopPreferences.THEMES.size();i++) {
                modern.applyTheme(i);
                modern.save();
                var saved=new DesktopPreferences(file);
                var theme=DesktopPreferences.THEMES.get(i);
                assert !saved.custom && saved.wallpaper==i && saved.accent==theme.accent();
                assert saved.taskbar==theme.bar() && saved.output()==0 && !saved.shortcuts;
            }
            modern.applyTheme(0);
            assert modern.taskbar==0 && modern.accent==0 && modern.wallpaper==0;
            modern.save();
            assert new DesktopPreferences(file,true).wallpaper==4;
            Files.writeString(file,"wallpaper=bliss\nshortcuts=false");
            var migrated=new DesktopPreferences(file);
            assert !migrated.firstRun && migrated.wallpaper==0 && !migrated.shortcuts;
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
            Files.writeString(file,"broken=\\uQQQQ");
            var damaged=new DesktopPreferences(file);
            assert damaged.loadFailed && !damaged.firstRun;
            damaged.save();
            assert !damaged.saveFailed && !damaged.loadFailed;
            try (var backups=Files.list(dir)) {
                var backup=backups.filter(path->path.toString().endsWith(".bak")).findFirst().orElseThrow();
                assert Files.readString(backup).equals("broken=\\uQQQQ");
                Files.delete(backup);
            }
            var log=new NotificationLog();
            for (int i=0;i<40;i++) log.post("test",""+i,null);
            assert log.items.size()==32 && log.unread==32 && log.items.getFirst().detail().equals("39");
            log.open();
            log.scroll(50);
            assert log.offset==27 && log.unread==32 && log.ticks==0;
            log.post("test","live",null);
            assert log.offset==0 && log.unread==32;
            log.read(log.at(0));
            log.filter();
            assert log.count()==31 && log.at(0).detail().equals("39");
            log.scroll(50);
            log.dismiss(log.at(30));
            assert log.offset==25 && log.unread==30;
            log.readAll();
            assert log.count()==0 && log.offset==0;
            log.filter();
            assert log.count()==31 && !log.at(0).fresh();
            log.clear();
            assert log.items.isEmpty();
            System.out.println("Preferences, audio and notifications passed. Keyboard: "+new KeyboardLayout().current());
        } finally {
            Files.deleteIfExists(file);
            Files.delete(dir);
        }
    }
}
