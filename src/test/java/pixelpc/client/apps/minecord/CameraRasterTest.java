package pixelpc.client.apps.minecord;

import java.util.Arrays;
import static pixelpc.VideoFrame.*;

public final class CameraRasterTest {
    private static void check(boolean condition) {
        if (!condition) throw new AssertionError();
    }
    public static void main(String[] args) {
        int[] skin=new int[64*64];
        Arrays.fill(skin,0xff0000ff);
        for (int y=8;y<16;y++) Arrays.fill(skin,y*64+8,y*64+16,0xffff0000);
        int center=WIDTH*HEIGHT/2+WIDTH/2;
        for (int d=0;d<4;d++) {
            double yaw=d*Math.PI/2;
            int fx=(int)Math.round(Math.sin(yaw)),fz=(int)Math.round(-Math.cos(yaw));
            var camera=new CameraRaster(fx,fz,0);
            camera.begin();
            camera.part(skin,0,0,8,8,8,0,fx,-.25,fz,yaw,0,0,4);
            check(camera.color[center]==0xff0000);
            var bytes=camera.frame();
            check(bytes.length==SIZE && ProfileImages.argb(bytes,center)==0xffff0000);
            camera.begin();
            camera.part(skin,0,0,8,8,8,0,fx,-.25,fz,yaw+Math.PI,0,0,4);
            check((camera.color[center]&255)>0 && camera.color[center]>>16==0);
            Arrays.fill(camera.wall,.2);
            camera.begin();
            camera.part(skin,0,0,8,8,8,0,fx,-.25,fz,yaw,0,0,4);
            check(Arrays.equals(camera.room,camera.color));
            var seated=new CameraRaster(fx,fz,Math.atan2(.5,.92));
            seated.begin();
            seated.part(skin,0,0,8,8,8,0,fx*.92,-.67,fz*.92,yaw,-.12,0,4);
            check(seated.color[center]==0xff0000);
            for (int i=0;i<50;i++) {
                seated.begin();
                seated.part(skin,48,48,4,12,4,.25,fx,-.5,fz,i*.25,i*.15,6,-4);
            }
        }
        System.out.println("Camera faces, rotation, occlusion, seated view and RGB565 passed");
    }
}
