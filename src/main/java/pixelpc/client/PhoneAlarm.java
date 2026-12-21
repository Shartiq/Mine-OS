package pixelpc.client;

import java.io.IOException;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.util.Properties;
import java.util.UUID;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import pixelpc.PhoneItem;

final class PhoneAlarm {
    private static final Properties data=new Properties();
    private static int ticks;
    private static boolean loaded;
    private final String key;
    int minute;
    boolean enabled;

    PhoneAlarm(UUID player,UUID serial) {
        key=player+"."+serial;
        if (!loaded) {
            loaded=true;
            var file=file();
            if (Files.exists(file)) try (var in=Files.newInputStream(file)) { data.load(in); }
            catch (IOException | IllegalArgumentException bad) { data.clear(); }
        }
        try { minute=Math.floorMod(Integer.parseInt(data.getProperty(key,"420")),1440); }
        catch (NumberFormatException bad) { minute=420; }
        enabled=Boolean.parseBoolean(data.getProperty(key+".on"));
    }

    private static java.nio.file.Path file() {
        return FabricLoader.getInstance().getConfigDir().resolve("mine-os-alarms.properties");
    }

    private static void save() {
        try (var out=Files.newOutputStream(file())) { data.store(out,"Mine-OS"); }
        catch (IOException error) { System.getLogger("Mine-OS").log(System.Logger.Level.WARNING,"Alarm",error); }
    }

    void adjust(int amount) {
        if (amount==0) enabled=!enabled;
        else minute=Math.floorMod(minute+amount,1440);
        data.setProperty(key,Integer.toString(minute));
        data.setProperty(key+".on",Boolean.toString(enabled));
        save();
    }

    static boolean due(int minute,LocalDateTime now,String last) {
        return now.getHour()*60+now.getMinute()==minute && !now.toLocalDate().toString().equals(last);
    }

    static void tick(Minecraft mc) {
        if (mc.player==null || ++ticks%20!=0) return;
        var bag=mc.player.getInventory();
        var now=LocalDateTime.now();
        for (int i=0;i<bag.getContainerSize();i++) {
            var stack=bag.getItem(i);
            var id=PhoneItem.serial(stack);
            if (id==null) continue;
            var alarm=new PhoneAlarm(mc.player.getUUID(),id);
            String stamp=alarm.key+".day";
            if (!alarm.enabled || !due(alarm.minute,now,data.getProperty(stamp))) continue;
            data.setProperty(stamp,now.toLocalDate().toString());
            save();
            mc.player.sendSystemMessage(Component.translatable("phone.pixelpc.alarm").append(" · ").append(stack.getHoverName()));
            if (!DesktopAudio.muted()) mc.getSoundManager().play(
                SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_CHIME.value(),1.5f,.8f));
        }
    }
}
