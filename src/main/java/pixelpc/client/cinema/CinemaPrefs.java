package pixelpc.client.cinema;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import net.fabricmc.loader.api.FabricLoader;

// Personal settings of this computer, for every cinema.
public final class CinemaPrefs {
    static final CinemaPrefs INSTANCE=new CinemaPrefs(FabricLoader.getInstance().getConfigDir().resolve("mine-os-cinema.properties"));
    private final Path file;
    int volume=100;          // Own loudness of all cinemas, in percent.
    boolean muted, hidden;   // No sound, or no picture on this computer.
    boolean beam=true, glow=true;
    boolean hardwareEncoder=true;
    int hardwareDecoder;     // 0 automatic, 1 always, 2 never.
    int hrtf;                // 0 like the game, 1 on, 2 off.
    int maxHeight=1440;      // Largest picture this computer broadcasts.
    int maxShows=2;          // Pictures decoded at the same time.
    int distance=96;         // Farther screens are not drawn.
    boolean consent;         // The privacy notice has been read.

    CinemaPrefs(Path file) {
        this.file=file;
        var p=new Properties();
        try (var in=Files.newInputStream(file)) { p.load(in); }
        catch (IOException | IllegalArgumentException missing) { /* Defaults. */ }
        volume=number(p,"volume",volume,0,150);
        muted=flag(p,"muted",muted);
        hidden=flag(p,"hidden",hidden);
        beam=flag(p,"beam",beam);
        glow=flag(p,"glow",glow);
        hardwareEncoder=flag(p,"hardware-encoder",hardwareEncoder);
        hardwareDecoder=number(p,"hardware-decoder",hardwareDecoder,0,2);
        hrtf=number(p,"hrtf",hrtf,0,2);
        maxHeight=number(p,"max-height",maxHeight,480,1440);
        maxShows=number(p,"max-shows",maxShows,1,6);
        distance=number(p,"distance",distance,16,192);
        consent=flag(p,"consent",consent);
    }
    private static int number(Properties p,String key,int value,int min,int max) {
        try { return Math.clamp(Integer.parseInt(p.getProperty(key,Integer.toString(value)).strip()),min,max); }
        catch (NumberFormatException bad) { return value; }
    }
    private static boolean flag(Properties p,String key,boolean value) { return Boolean.parseBoolean(p.getProperty(key,Boolean.toString(value)).strip()); }

    void save() {
        var p=new Properties();
        p.setProperty("volume",Integer.toString(volume));
        p.setProperty("muted",Boolean.toString(muted));
        p.setProperty("hidden",Boolean.toString(hidden));
        p.setProperty("beam",Boolean.toString(beam));
        p.setProperty("glow",Boolean.toString(glow));
        p.setProperty("hardware-encoder",Boolean.toString(hardwareEncoder));
        p.setProperty("hardware-decoder",Integer.toString(hardwareDecoder));
        p.setProperty("hrtf",Integer.toString(hrtf));
        p.setProperty("max-height",Integer.toString(maxHeight));
        p.setProperty("max-shows",Integer.toString(maxShows));
        p.setProperty("distance",Integer.toString(distance));
        p.setProperty("consent",Boolean.toString(consent));
        try (var out=Files.newOutputStream(file)) { p.store(out,"Mine-OS cinema"); }
        catch (IOException e) { System.getLogger("MineOS Cinema").log(System.Logger.Level.WARNING,"Cannot save cinema settings",e); }
    }
}
