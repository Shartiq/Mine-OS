package pixelpc.client;

import java.io.IOException;
import java.nio.file.*;
import java.util.Properties;

final class DesktopPreferences {
    static final java.util.List<String> BACKGROUNDS=java.util.List.of(
        "aurora","frontier","campfire","outpost","crescent","spire","mesa","portal","village");
    static final int[] COLORS={0xff83cbff,0xff78ffd1,0xffffbd68,0xffff8bae,0xffbc9aff,0xffc8f072};
    // Zero keeps the current OS theme, including the classic blue gradient.
    static final int[] BARS={0,0xff12182a,0xff234687,0xff302058,0xff0c4349,0xff174a36,0xff652640,0xff57331d};
    // The tile index also identifies its wallpaper.
    record Theme(int accent,int bar) {}
    static final java.util.List<Theme> THEMES=java.util.List.of(
        new Theme(0,0),new Theme(1,4),new Theme(2,7),
        new Theme(5,5),new Theme(4,3),new Theme(0,2),
        new Theme(3,6),new Theme(4,1),new Theme(2,5));
    void applyTheme(int index) {
        Theme theme=THEMES.get(index);
        wallpaper=index;
        accent=theme.accent();
        taskbar=theme.bar();
        custom=false;
    }
    int wallpaper,accent,taskbar,volume=100;
    int bar(int system) { return taskbar==0?system:BARS[taskbar]; }
    boolean animations=true,quiet,muted;
    int color() { return COLORS[accent]; }
    int output() { return muted?0:volume; }
    private static int number(Properties p,String key,int max,int fallback) {
        try { return Math.clamp(Integer.parseInt(p.getProperty(key)),0,max); }
        catch (NumberFormatException bad) { return fallback; }
    }
    boolean shortcuts=true;
    boolean saveFailed;
    private final Path file;

    private final Properties p=new Properties();
    private final String prefix;
    DesktopPreferences(Path file) { this(file,false); }
    DesktopPreferences(Path file,boolean retro) {
        this.file=file;
        prefix=retro?"retro.":"";
        try (var in=Files.newInputStream(file)) {
            p.load(in);
            custom=Boolean.parseBoolean(p.getProperty(prefix+"custom"));
            wallpaper=Math.max(0,BACKGROUNDS.indexOf(p.getProperty(prefix+"wallpaper","aurora")));
            taskbar=number(p,prefix+"taskbar",BARS.length-1,0);
            accent=number(p,prefix+"accent",COLORS.length-1,0);
            volume=number(p,"volume",100,100);
            animations=!"false".equals(p.getProperty(prefix+"animations"));
            quiet=Boolean.parseBoolean(p.getProperty("quiet"));
            muted=Boolean.parseBoolean(p.getProperty("muted"));
            shortcuts=!"false".equals(p.getProperty(prefix+"shortcuts"));
        } catch (NoSuchFileException ignored) {
            // First launch.
        } catch (IOException | IllegalArgumentException ex) {
            System.err.println("Mine-OS desktop preferences: "+ex);
        }
    }

    boolean custom;
    Path imagePath() { return file.resolveSibling("mine-os-"+prefix+"wallpaper.png"); }

    void save() {
        p.setProperty(prefix+"custom",Boolean.toString(custom));
        p.setProperty(prefix+"wallpaper",BACKGROUNDS.get(wallpaper));
        p.setProperty(prefix+"taskbar",Integer.toString(taskbar));
        p.setProperty(prefix+"accent",Integer.toString(accent));
        p.setProperty("volume",Integer.toString(volume));
        p.setProperty(prefix+"animations",Boolean.toString(animations));
        p.setProperty("quiet",Boolean.toString(quiet));
        p.setProperty("muted",Boolean.toString(muted));
        p.setProperty(prefix+"shortcuts",Boolean.toString(shortcuts));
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
