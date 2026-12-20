package pixelpc;

import static pixelpc.TvTint.*;

public class TvTintTest {
    private static byte[] solid(int pixel) {
        byte[] frame=new byte[VideoFrame.SIZE];
        for (int i=0;i<frame.length;i+=2) {
            frame[i]=(byte)(pixel>>8);
            frame[i+1]=(byte)pixel;
        }
        return frame;
    }
    public static void main(String[] args) {
        assert average(solid(0))==0;
        assert average(solid(0xffff))==0xffffff;
        assert average(solid(0xf800))==0xff0000;
        assert average(solid(0x07e0))==0x00ff00;
        assert average(solid(0x001f))==0x0000ff;
        assert average(new byte[8])==STATIC;
        var frame=solid(0xf800);
        System.arraycopy(solid(0x001f),0,frame,frame.length/2,frame.length/2);
        assert average(frame)==0x7f007f;
        var fade=new Fade();
        fade.accept(0xff0000,100);
        assert fade.value(100)==STATIC && fade.value(104)==0xff0000;
        fade.accept(0x0000ff,106);
        assert fade.value(108)==0x800080 && fade.value(110)==0x0000ff;
        assert fade.value(124)!=STATIC && fade.value(126)==STATIC;
        assert program(2,0,false)!=program(2,6,false);
        assert program(4,0,false)!=program(4,0,true);
        assert program(5,0,false)!=program(5,530,false);
        assert program(5,0,false)==program(5,600,false);
        System.out.println("TV glow: RGB565, blending, expiration and channel palettes passed");
    }
}
