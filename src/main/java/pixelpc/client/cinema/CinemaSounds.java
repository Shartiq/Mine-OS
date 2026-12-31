package pixelpc.client.cinema;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;

// The fan of a running projector and its start and stop sounds, through the game's own sound engine.
final class CinemaSounds {
    private static SoundEvent event(String name) { return SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath("pixelpc",name)); }

    private static final class Fan extends AbstractTickableSoundInstance {
        private final Screening screen;
        Fan(Screening screen) {
            super(event("projector_fan"),SoundSource.BLOCKS,SoundInstance.createUnseededRandom());
            this.screen=screen;
            looping=true;
            delay=0;
            volume=.001f;
            x=screen.pos.getX()+.5;
            y=screen.pos.getY()+.4;
            z=screen.pos.getZ()+.5;
        }
        @Override public boolean canStartSilent() { return true; }
        @Override public void tick() {
            // The fan speeds up with the lamp.
            volume=.22f*screen.power;
            pitch=.75f+.25f*screen.power;
            if (screen.power<=.01f && !screen.projector.on()) stop();
        }
        void end() { stop(); }
    }
    private final Map<BlockPos,Fan> fans=new HashMap<>();
    private final Map<BlockPos,Boolean> on=new HashMap<>();

    void tick(Minecraft mc,Screening s) {
        boolean now=s.projector.on();
        var before=on.put(s.pos,now);
        var ear=mc.gameRenderer.getMainCamera().position();
        boolean near=s.pos.closerToCenterThan(ear,14);
        if (before!=null && before!=now && near)
            mc.getSoundManager().play(new SimpleSoundInstance(event(now?"projector_on":"projector_off"),SoundSource.BLOCKS,.55f,1,SoundInstance.createUnseededRandom(),s.pos));
        var fan=fans.get(s.pos);
        if (fan!=null && (fan.isStopped() || !near)) { fan.end(); fans.remove(s.pos); fan=null; }
        if (fan==null && now && near) {
            fan=new Fan(s);
            fans.put(s.pos,fan);
            mc.getSoundManager().play(fan);
        }
    }
    void forget(BlockPos pos) { var fan=fans.remove(pos); if (fan!=null) fan.end(); on.remove(pos); }
    void clear() { fans.values().forEach(Fan::end); fans.clear(); on.clear(); }
}
