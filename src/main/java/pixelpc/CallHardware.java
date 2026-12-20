package pixelpc;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/** Hardware at the workstation used for the call, independent of player position. */
public final class CallHardware {
    private CallHardware() {}

    public enum Mic { NONE, BUILTIN, STUDIO, BASIC, PRO }
    private static final int RADIUS=3;

    static boolean nearby(int dx,int dy,int dz) {
        return dx*dx+dy*dy+dz*dz<=RADIUS*RADIUS;
    }

    public static Mic microphone(Level level,BlockPos origin) {
        if (level==null || !level.hasChunkAt(origin)) return Mic.NONE;
        var state=level.getBlockState(origin);
        if (!Hardware.usable(state)) return Mic.NONE;
        return best(ComputerBlock.laptop(state),pos->{
            if (!level.hasChunkAt(pos) || !(level.getBlockState(pos).getBlock() instanceof AccessoryBlock.Microphone mic))
                return Mic.NONE;
            return switch(mic.grade) {
                case BASIC -> Mic.BASIC;
                case PRO -> Mic.PRO;
                default -> Mic.STUDIO;
            };
        },origin);
    }

    static Mic find(boolean laptop,java.util.function.Predicate<BlockPos> studio,BlockPos origin) {
        return best(laptop,pos->studio.test(pos)?Mic.STUDIO:Mic.NONE,origin);
    }

    static Mic best(boolean laptop,java.util.function.Function<BlockPos,Mic> lookup,BlockPos origin) {
        Mic best=laptop?Mic.BUILTIN:Mic.NONE;
        var probe=new BlockPos.MutableBlockPos();
        for (int y=-RADIUS;y<=RADIUS;y++) for (int z=-RADIUS;z<=RADIUS;z++)
            for (int x=-RADIUS;x<=RADIUS;x++) {
                if (!nearby(x,y,z)) continue;
                var candidate=lookup.apply(probe.setWithOffset(origin,x,y,z));
                if (candidate==Mic.PRO) return candidate;
                if (candidate==Mic.STUDIO || candidate==Mic.BASIC && best!=Mic.STUDIO) best=candidate;
            }
        return best;
    }

    // Voice is signed 16-bit little endian. Pair averaging and 10-bit quantization
    // simulate a narrow-band laptop mic without changing packet size or duration.
    static byte[] transmit(Mic mic,byte[] pcm) {
        if (mic==Mic.NONE || pcm.length!=Voice.SIZE) return null;
        if (mic==Mic.PRO) return pcm;
        if (mic==Mic.STUDIO) {
            byte[] normal=pcm.clone();
            for (int i=0;i<normal.length;i+=2) normal[i]&=0xf0;
            return normal;
        }
        byte[] out=new byte[pcm.length];
        for (int i=0;i<pcm.length;i+=4) {
            int a=(pcm[i]&255)|(pcm[i+1]<<8);
            int b=(pcm[i+2]&255)|(pcm[i+3]<<8);
            int step=mic==Mic.BASIC?128:64;
            int sample=Math.round((a+b)*0.4f/step)*step;
            out[i]=out[i+2]=(byte)sample;
            out[i+1]=out[i+3]=(byte)(sample>>8);
        }
        return out;
    }

    public enum Camera {
        GO(4,5), ONE(2,4), PRO(1,3);
        public final int step, interval;
        Camera(int step,int interval) { this.step=step; this.interval=interval; }

        // Keep the RGB565 wire format. Apply the same sensor grid to avatars and terrain.
        public byte[] frame(byte[] pixels) {
            if (pixels.length!=VideoFrame.SIZE) throw new IllegalArgumentException("Invalid camera frame");
            if (step==1) return pixels;
            byte[] out=new byte[pixels.length];
            for (int y=0;y<VideoFrame.HEIGHT;y++) for (int x=0;x<VideoFrame.WIDTH;x++) {
                int source=((y-y%step)*VideoFrame.WIDTH+x-x%step)*2;
                int dest=(y*VideoFrame.WIDTH+x)*2;
                out[dest]=pixels[source];
                out[dest+1]=pixels[source+1];
            }
            return out;
        }
    }

    public static Camera camera(BlockState state) {
        if (!(state.getBlock() instanceof ComputerBlock pc) || pc.model==null) return null;
        return switch(pc.model) {
            case GO -> Camera.GO;
            case ONE -> Camera.ONE;
            case PRO -> Camera.PRO;
        };
    }
}
