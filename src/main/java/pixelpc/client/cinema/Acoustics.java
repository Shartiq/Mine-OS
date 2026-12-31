package pixelpc.client.cinema;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import pixelpc.cinema.ScreenBlock;
import pixelpc.cinema.SpeakerBlock;

// What the room does to the sound: walls between the ear and a speaker, and the size of the room.
// A few rays per tick are enough because the results change slowly.
final class Acoustics {
    private static final Vec3[] AROUND=new Vec3[18];
    static {
        int i=0;
        for (int k=0;k<8;k++) AROUND[i++]=new Vec3(Math.cos(k*Math.PI/4),0,Math.sin(k*Math.PI/4));
        for (int k=0;k<4;k++) AROUND[i++]=new Vec3(Math.cos(k*Math.PI/2+.4),1,Math.sin(k*Math.PI/2+.4)).normalize();
        for (int k=0;k<4;k++) AROUND[i++]=new Vec3(Math.cos(k*Math.PI/2+.4),-1,Math.sin(k*Math.PI/2+.4)).normalize();
        AROUND[i++]=new Vec3(0,1,0);
        AROUND[i]=new Vec3(0,-1,0);
    }
    private final Map<Long,Float> walls=new HashMap<>();
    private int turn,ray;
    private double distance,soft;
    private int hits;
    private float reverb,decay=.5f;

    float reverb() { return reverb; }
    float decay() { return decay; }
    float wall(long speaker) { return walls.getOrDefault(speaker,0f); }
    void clear() { walls.clear(); reverb=0; }

    private static BlockHitResult ray(ClientLevel level,Vec3 from,Vec3 to) {
        return level.clip(new ClipContext(from,to,ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,CollisionContext.empty()));
    }
    // Free line, half covered or fully behind solid blocks. Cloth and speakers let sound pass.
    private static float covered(ClientLevel level,Vec3 ear,Vec3 source) {
        float sum=0;
        for (double lift:new double[]{0,.9}) {
            var from=ear;
            var to=source.add(0,lift,0);
            float loss=0;
            for (int i=0;i<4 && loss<1;i++) {
                var hit=ray(level,from,to);
                if (hit.getType()!=HitResult.Type.BLOCK) break;
                var state=level.getBlockState(hit.getBlockPos());
                boolean thin=state.getBlock() instanceof ScreenBlock || state.getBlock() instanceof SpeakerBlock || state.getSoundType()==SoundType.WOOL;
                if (!thin) loss+=state.isSolidRender()?1:.45f;
                var way=to.subtract(from);
                double left=way.length();
                double used=hit.getLocation().distanceTo(from)+1.05;
                if (used>=left) break;
                from=from.add(way.scale(used/left));
            }
            sum+=Math.min(1,loss);
        }
        return sum/2;
    }

    void tick(ClientLevel level,Vec3 ear,java.util.List<SpeakerSystem.Speaker> speakers) {
        for (int i=0;i<Math.min(3,speakers.size());i++) {
            var s=speakers.get(Math.floorMod(turn++,speakers.size()));
            walls.put(s.id(),covered(level,ear,new Vec3(s.x(),s.y(),s.z())));
        }
        if (walls.size()>64) walls.clear();
        // The room is measured with one ray per tick, about once a second.
        var hit=ray(level,ear,ear.add(AROUND[ray].scale(28)));
        if (hit.getType()==HitResult.Type.BLOCK) {
            hits++;
            distance+=hit.getLocation().distanceTo(ear);
            var sound=level.getBlockState(hit.getBlockPos()).getSoundType();
            if (sound==SoundType.WOOL || sound==SoundType.SNOW || sound==SoundType.GRASS || sound==SoundType.MOSS_CARPET) soft++;
        }
        if (++ray<AROUND.length) return;
        double closed=hits/(double)AROUND.length,size=hits==0?28:distance/hits,damped=hits==0?1:soft/hits;
        reverb=(float)(closed<.6?0:(closed-.6)/.4*Math.clamp(size/14,.12,.55)*(1-.75*damped));
        decay=(float)Math.clamp((.25+size*.13)*(1-.6*damped),.15,3);
        ray=hits=0;
        distance=soft=0;
    }

    // True when at least one of the points can be seen through air and glass.
    static boolean visible(ClientLevel level,Vec3 eye,Vec3... points) {
        for (var p:points) {
            var hit=level.clip(new ClipContext(eye,p,ClipContext.Block.VISUAL,ClipContext.Fluid.NONE,CollisionContext.empty()));
            if (hit.getType()!=HitResult.Type.BLOCK || hit.getLocation().distanceToSqr(p)<1.6 || level.getBlockState(BlockPos.containing(hit.getLocation())).getBlock() instanceof ScreenBlock) return true;
        }
        return false;
    }
}
