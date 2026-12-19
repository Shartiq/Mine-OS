package pixelpc.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import pixelpc.Control;

final class PowerSounds {
    private final PowerChime chime=new PowerChime();
    private ClientLevel world;

    void receive(Minecraft mc,Control packet) {
        if (mc.level==null || !(packet.value().equals("on") || packet.value().equals("off"))) return;
        if (world!=mc.level) clear();
        world=mc.level;
        try {
            chime.start(Long.parseLong(packet.target()),packet.value().equals("on"));
        } catch (NumberFormatException ignored) {}
    }

    void tick(Minecraft mc) {
        if (world==null) return;
        if (world!=mc.level) { clear(); return; }
        chime.tick((position,pitch,volume)->{
            var sound=new SimpleSoundInstance(SoundEvents.NOTE_BLOCK_CHIME.value(),SoundSource.BLOCKS,
                volume,pitch,net.minecraft.client.resources.sounds.SoundInstance.createUnseededRandom(),BlockPos.of(position));
            var manager=mc.getSoundManager();
            manager.play(sound);
            return ()->manager.stop(sound);
        });
    }

    void clear() {
        chime.clear();
        world=null;
    }
}
