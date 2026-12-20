package pixelpc.client.apps.minecord;

import java.util.Arrays;
import static pixelpc.VideoFrame.*;

public final class CameraRasterTest {
    private static void check(boolean condition) {
        if (!condition) throw new AssertionError();
    }
    public static void main(String[] args) {
        var look=new CameraLook();
        look.cursor(4,21);
        look.tick();
        double first=look.yaw;
        check(first>0 && first<Math.toRadians(32) && look.pitch<0);
        for (int i=0;i<30;i++) look.tick();
        check(look.yaw>first && look.yaw<=Math.toRadians(32));
        look.cursor(419,215);
        for (int i=0;i<30;i++) look.tick();
        check(look.yaw<0 && look.pitch>0 && look.pitch<=Math.toRadians(19));
        look.cursor(-1,-1);
        for (int i=0;i<40;i++) look.tick();
        check(Math.abs(look.yaw)+Math.abs(look.pitch)<1e-5);
        var background=new CameraRaster(0,1,0);
        var mode=CameraRaster.Quality.STANDARD;
        for (int n=0;n<3;n++,mode=mode.next()) {
            int step=mode.step;
            check(WIDTH%step==0 && HEIGHT%mode.lines==0 && mode.lines%step==0);
            check(mode.interval>=2 && mode.interval<24);
            Arrays.fill(background.room,-1);
            Arrays.fill(background.wall,-1);
            for (int y=0;y<HEIGHT;y+=step) for (int x=0;x<WIDTH;x+=step) {
                int index=y*WIDTH+x;
                background.sampleRoom(index,step,index,index+.5);
            }
            background.begin(false);
            for (int i=0;i<WIDTH*HEIGHT;i++) {
                int origin=i/WIDTH/step*step*WIDTH+i%WIDTH/step*step;
                check(background.color[i]==origin && background.depth[i]==origin+.5);
            }
            check(background.frame().length==SIZE);
        }
        check(mode==CameraRaster.Quality.STANDARD);
        int[] skin=new int[64*64];
        Arrays.fill(skin,0xff0000ff);
        for (int y=8;y<16;y++) Arrays.fill(skin,y*64+8,y*64+16,0xffff0000);
        int center=WIDTH*HEIGHT/2+WIDTH/2;
        for (int d=0;d<4;d++) {
            double yaw=d*Math.PI/2;
            int fx=(int)Math.round(Math.sin(yaw)),fz=(int)Math.round(-Math.cos(yaw));
            var camera=new CameraRaster(fx,fz,0);
            camera.begin(false);
            camera.part(skin,0,0,8,8,8,0,fx,-.25,fz,yaw,0,0,4);
            check(camera.color[center]==0xff0000);
            var bytes=camera.frame();
            check(bytes.length==SIZE && ProfileImages.argb(bytes,center)==0xffff0000);
            camera.begin(true);
            camera.part(skin,0,0,8,8,8,0,fx,-.25,fz,yaw,0,0,4);
            var keyed=camera.frame();
            for (int i=0;i<WIDTH*HEIGHT;i++) {
                int original=ProfileImages.argb(bytes,i);
                check(ProfileImages.argb(keyed,i)==(camera.depth[i]<camera.wall[i]?original:0xff00ff00));
            }
            check(ProfileImages.argb(keyed,center)==0xffff0000);
            check(ProfileImages.argb(keyed,0)==0xff00ff00);
            camera.begin(false);
            camera.part(skin,0,0,8,8,8,0,fx,-.25,fz,yaw,0,0,4);
            check(Arrays.equals(bytes,camera.frame()));
            camera.begin(false);
            camera.part(skin,0,0,8,8,8,0,fx,-.25,fz,yaw+Math.PI,0,0,4);
            check((camera.color[center]&255)>0 && camera.color[center]>>16==0);
            Arrays.fill(camera.wall,.2);
            camera.begin(false);
            camera.part(skin,0,0,8,8,8,0,fx,-.25,fz,yaw,0,0,4);
            check(Arrays.equals(camera.room,camera.color));
            camera.begin(true);
            camera.part(skin,0,0,8,8,8,0,fx,-.25,fz,yaw,0,0,4);
            for (int pixel:camera.color) check(pixel==0x00ff00);
            var seated=new CameraRaster(fx,fz,Math.atan2(.5,.92));
            seated.begin(false);
            seated.part(skin,0,0,8,8,8,0,fx*.92,-.67,fz*.92,yaw,-.12,0,4);
            check(seated.color[center]==0xff0000);
            for (int i=0;i<50;i++) {
                seated.begin(false);
                seated.part(skin,48,48,4,12,4,.25,fx,-.5,fz,i*.25,i*.15,6,-4);
            }
        }
        System.out.println("Camera faces, rotation, occlusion, chroma key, seated view and RGB565 passed");
    }
}
