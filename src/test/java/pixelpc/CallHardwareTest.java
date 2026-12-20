package pixelpc;

import java.util.Arrays;
import net.minecraft.core.BlockPos;
import static pixelpc.CallHardware.Mic.*;

public final class CallHardwareTest {
    public static void main(String[] args) {
        var origin=new BlockPos(-17,68,31);
        for (int x=-4;x<=4;x++) for (int y=-4;y<=4;y++) for (int z=-4;z<=4;z++) {
            var mic=origin.offset(x,y,z);
            boolean inside=origin.distSqr(mic)<=9;
            assert CallHardware.find(false,mic::equals,origin)==(inside?STUDIO:NONE);
            assert CallHardware.find(true,mic::equals,origin)==(inside?STUDIO:BUILTIN);
        }
        var nearby=origin.offset(2,2,1);
        assert CallHardware.find(true,nearby::equals,origin)==STUDIO;
        assert CallHardware.find(true,pos->false,origin)==BUILTIN;
        assert CallHardware.find(false,pos->false,origin)==NONE;
        byte[] pcm=new byte[Voice.SIZE];
        for (int i=0;i<pcm.length;i+=4) {
            pcm[i+1]=64;
            pcm[i+3]=-64;
        }
        assert CallHardware.transmit(NONE,pcm)==null;
        assert CallHardware.transmit(PRO,pcm)==pcm;
        assert Arrays.equals(CallHardware.transmit(STUDIO,pcm),pcm);
        assert CallHardware.best(false,p->p.equals(origin)?PRO:BASIC,origin)==PRO;
        assert CallHardware.best(true,p->BASIC,origin)==BASIC;
        assert CallHardware.best(true,p->p.equals(origin)?STUDIO:BASIC,origin)==STUDIO;
        assert Arrays.equals(CallHardware.transmit(BUILTIN,pcm),new byte[pcm.length]);
        for (int i=0;i<pcm.length;i+=4) pcm[i+3]=64;
        var filtered=CallHardware.transmit(BUILTIN,pcm);
        assert filtered[1]>0 && filtered[1]<64 && pcm[1]==64;
        assert CallHardware.transmit(STUDIO,new byte[1])==null;

        byte[] rgb=new byte[VideoFrame.SIZE];
        for (int i=0;i<rgb.length/2;i++) { rgb[2*i]=(byte)(i>>8); rgb[2*i+1]=(byte)i; }
        for (var camera:CallHardware.Camera.values()) {
            var pixels=camera.frame(rgb);
            var unique=new java.util.HashSet<Integer>();
            for (int i=0;i<pixels.length;i+=2) unique.add((pixels[i]&255)*256+(pixels[i+1]&255));
            int count=switch(camera) {case GO->32*18; case ONE->64*36; case PRO->128*72;};
            assert unique.size()==count;
            assert Arrays.equals(pixels,camera.frame(pixels));
            assert pixels.length==VideoFrame.SIZE;
        }
        System.out.println("PASS: 729 mic positions per device, fallback, PCM filter, 3 camera resolutions");
    }
}
