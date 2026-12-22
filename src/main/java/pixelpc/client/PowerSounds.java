package pixelpc.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundSource;
import pixelpc.Control;
import pixelpc.DriveBay;
import pixelpc.ComputerBlock;
import java.util.HashMap;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientBlockEntityEvents;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;

final class PowerSounds {
    private final PowerChime chime=new PowerChime();
    private ClientLevel world;

    private static final class Fan extends AbstractTickableSoundInstance {
        private static final SoundEvent HUM=SoundEvent.createVariableRangeEvent(
            Identifier.fromNamespaceAndPath("pixelpc","fan_loop"));
        private int age;
        private final DriveBay bay;
        private float speed;
        Fan(BlockPos pos,DriveBay bay) {
            super(HUM,SoundSource.BLOCKS,SoundInstance.createUnseededRandom());
            this.bay=bay;
            speed=bay.fanSpeed();
            x=pos.getX()+.5;
            y=pos.getY()+.5;
            z=pos.getZ()+.5;
            looping=true;
            volume=.005f;
        }
        @Override public void tick() {
            if (age<42) age++;
            speed+=(bay.fanSpeed()-speed)*.10f;
            pitch=.74f+.52f*speed;
            volume=(.035f+.125f*speed)*DesktopAudio.gain()*age/42f;
        }
        void end() {
            stop();
            Minecraft.getInstance().getSoundManager().stop(this);
        }
    }

    private static final class Motor {
        int delay;
        Fan fan;
        void stop() {
            if (fan!=null) fan.end();
            fan=null;
        }
    }
    private final HashMap<BlockPos,Motor> motors=new HashMap<>();
    private void bind(ClientLevel level) {
        if (world!=level) { clear(); world=level; }
    }

    PowerSounds() {
        ClientBlockEntityEvents.BLOCK_ENTITY_LOAD.register((entity,level)->{
            if (entity instanceof DriveBay && entity.getBlockState().hasProperty(ComputerBlock.LIT)) {
                bind(level);
                motors.computeIfAbsent(entity.getBlockPos(),key->new Motor());
            }
        });
        ClientBlockEntityEvents.BLOCK_ENTITY_UNLOAD.register((entity,level)->{
            if (level==world && entity instanceof DriveBay) {
                var motor=motors.remove(entity.getBlockPos());
                if (motor!=null) motor.stop();
            }
        });
    }

    void receive(Minecraft mc,Control packet) {
        if (mc.level==null || !(packet.value().equals("on") || packet.value().equals("off"))) return;
        bind(mc.level);
        try {
            long location=Long.parseLong(packet.target());
            boolean on=packet.value().equals("on");
            var motor=motors.get(BlockPos.of(location));
            if (motor!=null) {
                motor.stop();
                motor.delay=on?96:5;
            }
            chime.start(location,on);
        } catch (NumberFormatException ignored) {}
    }

    void tick(Minecraft mc) {
        if (world==null) return;
        if (world!=mc.level) { clear(); return; }
        boolean audible=!DesktopAudio.muted() && mc.options.getFinalSoundSourceVolume(SoundSource.BLOCKS)>0;
        var listener=mc.gameRenderer.getMainCamera().position();
        motors.forEach((pos,motor)->{
            if (motor.delay>0) { motor.delay--; return; }
            if (!audible || !pos.closerToCenterThan(listener,10)
                    || !world.getBlockState(pos).getValueOrElse(ComputerBlock.LIT,false)) {
                motor.stop();
            } else if (motor.fan==null) {
                if (!(world.getBlockEntity(pos) instanceof DriveBay bay)) return;
                motor.fan=new Fan(pos,bay);
                mc.getSoundManager().play(motor.fan);
            } else if (motor.fan.age>10 && !mc.getSoundManager().isActive(motor.fan)) {
                motor.stop();
                motor.delay=20;
            }
        });
        chime.tick((position,clip,volume)->{
            var sound=new SimpleSoundInstance(SoundEvent.createVariableRangeEvent(Identifier.fromNamespaceAndPath("pixelpc",clip)),SoundSource.BLOCKS,
                volume,1f,net.minecraft.client.resources.sounds.SoundInstance.createUnseededRandom(),BlockPos.of(position));
            var manager=mc.getSoundManager();
            manager.play(sound);
            return ()->manager.stop(sound);
        });
    }

    void clear() {
        motors.values().forEach(Motor::stop);
        motors.clear();
        chime.clear();
        world=null;
    }
}
