package pixelpc.cinema;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.Properties;

// Server limits, in config/mine-os-cinema-server.properties. Unknown or broken values fall back
// to the defaults and are clamped, so a typo cannot open the server to abuse.
public final class CinemaConfig {
    public boolean enabled=true;
    public int maxHeight=1080, maxFps=60, maxKbps=8000, videoRange=64, audioRange=48, maxShows=8;

    public static CinemaConfig load(Path file) {
        var c=new CinemaConfig();
        var p=new Properties();
        boolean found=true;
        try (var in=Files.newInputStream(file)) { p.load(in); }
        catch (NoSuchFileException missing) { found=false; }
        catch (IOException | IllegalArgumentException broken) { System.getLogger("MineOS Cinema").log(System.Logger.Level.WARNING,"Cannot read "+file,broken); }
        c.enabled=!"false".equalsIgnoreCase(p.getProperty("enabled","true").strip());
        c.maxHeight=number(p,"max-height",c.maxHeight,360,2160);
        c.maxFps=number(p,"max-fps",c.maxFps,5,60);
        c.maxKbps=number(p,"max-kbps",c.maxKbps,300,30000);
        c.videoRange=number(p,"video-range",c.videoRange,8,160);
        c.audioRange=number(p,"audio-range",c.audioRange,8,128);
        c.maxShows=number(p,"max-shows",c.maxShows,0,64);
        if (!found) c.save(file);
        return c;
    }
    private static int number(Properties p,String key,int value,int min,int max) {
        try { return Math.clamp(Integer.parseInt(p.getProperty(key,Integer.toString(value)).strip()),min,max); }
        catch (NumberFormatException bad) { return value; }
    }
    private void save(Path file) {
        String text="""
            # Mine-OS cinema, server limits. Restart the server after a change.
            # Turns projector broadcasts on or off.
            enabled=%s
            # Largest picture height in lines (360-2160) and frame rate (5-60).
            max-height=%d
            max-fps=%d
            # Largest video bitrate of one show in kbit/s. Traffic of the server is about
            # this value multiplied by the number of viewers.
            max-kbps=%d
            # How far from the screen and the speakers players receive picture and sound, in blocks.
            video-range=%d
            audio-range=%d
            # Projectors that may broadcast at the same time on the whole server.
            max-shows=%d
            """.formatted(enabled,maxHeight,maxFps,maxKbps,videoRange,audioRange,maxShows);
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file,text);
        } catch (IOException e) { System.getLogger("MineOS Cinema").log(System.Logger.Level.WARNING,"Cannot write "+file,e); }
    }
}
