package pixelpc.client.apps.minecord;

import java.util.Arrays;
import static pixelpc.VideoFrame.*;

// Pinhole camera. Coordinates are relative to the lens, in blocks.
final class CameraRaster {
    enum Quality {
        STANDARD("camStandard",2,4,3), DETAIL("camDetail",1,3,3), ECO("camEco",4,4,5);
        final String key;
        final int step,lines,interval;
        Quality(String key,int step,int lines,int interval) {
            this.key=key;
            this.step=step;
            this.lines=lines;
            this.interval=interval;
        }
        Quality next() { return values()[(ordinal()+1)%values().length]; }
    }

    final double[] dx=new double[WIDTH*HEIGHT], dy=new double[dx.length], dz=new double[dx.length];
    final double[] wall=new double[dx.length], depth=new double[dx.length];
    final int[] room=new int[dx.length], color=new int[dx.length];

    CameraRaster(double fx,double fz,double tilt) {
        double c=Math.cos(tilt), s=Math.sin(tilt);
        for (int i=0;i<dx.length;i++) {
            double u=(i%WIDTH+.5-WIDTH*.5)/62, v=(HEIGHT*.5-i/WIDTH-.5)/62;
            dx[i]=fx*(c+s*v)-fz*u;
            dy[i]=c*v-s;
            dz[i]=fz*(c+s*v)+fx*u;
        }
        Arrays.fill(wall,16);
        Arrays.fill(room,0x8bbbec);
    }

    void sampleRoom(int index,int step,int rgb,double distance) {
        for (int j=0;j<step;j++,index+=WIDTH) {
            Arrays.fill(room,index,index+step,rgb);
            Arrays.fill(wall,index,index+step,distance);
        }
    }

    void begin(boolean chromaKey) {
        System.arraycopy(wall,0,depth,0,wall.length);
        // Preserve occlusion and the live room cache when replacing the backdrop.
        if (chromaKey) Arrays.fill(color,0x00ff00);
        else System.arraycopy(room,0,color,0,room.length);
    }

    // Pose a skin cuboid around a joint. Offsets and dimensions use skin pixels.
    void part(int[] skin,int u,int v,int width,int height,int length,double inflate,
              double x,double y,double z,double yaw,double pitch,double offsetX,double offsetY) {
        double c=Math.cos(yaw),s=Math.sin(yaw),a=Math.cos(pitch),b=Math.sin(pitch);
        double ox=-(x*c+z*s)*16-offsetX;
        double oy=-(y*a+(z*c-x*s)*b)*16-offsetY;
        double oz=-((z*c-x*s)*a-y*b)*16;
        double w=width*.5+inflate,h=height*.5+inflate,l=length*.5+inflate;
        for (int i=0;i<dx.length;i++) {
            double f=dz[i]*c-dx[i]*s;
            double rx=(dx[i]*c+dz[i]*s)*16, ry=(dy[i]*a+f*b)*16, rz=(f*a-dy[i]*b)*16;
            if (rx==0) rx=1e-12;
            if (ry==0) ry=1e-12;
            if (rz==0) rz=1e-12;
            double tx=((rx>0?-w:w)-ox)/rx,ty=((ry>0?-h:h)-oy)/ry,tz=((rz>0?-l:l)-oz)/rz;
            double t=Math.max(tx,Math.max(ty,tz));
            if (t<=.01 || t>=depth[i] || t>tx+2*w/Math.abs(rx)
                    || t>ty+2*h/Math.abs(ry) || t>tz+2*l/Math.abs(rz)) continue;
            double px=.5+(ox+t*rx)/(2*w),py=.5-(oy+t*ry)/(2*h),pz=.5+(oz+t*rz)/(2*l);
            int ix,iy,light;
            if (t==tz) {
                ix=u+length+(rz<0?tex(px,width):width+length+tex(1-px,width));
                iy=v+length+tex(py,height);
                light=rz<0?255:200;
            } else if (t==tx) {
                ix=u+(rx>0?tex(pz,length):length+width+tex(1-pz,length));
                iy=v+length+tex(py,height);
                light=210;
            } else {
                ix=u+length+(ry<0?0:width)+tex(px,width);
                iy=v+tex(ry<0?pz:1-pz,length);
                light=ry<0?255:160;
            }
            int pixel=skin[iy*64+ix];
            if ((pixel>>>24)<64) continue;
            color[i]=shade(pixel,light);
            depth[i]=t;
        }
    }

    private static int tex(double p,int n) { return Math.clamp((int)(p*n),0,n-1); }
    static int shade(int rgb,int light) {
        return ((rgb>>16&255)*light/255<<16)|((rgb>>8&255)*light/255<<8)|(rgb&255)*light/255;
    }

    byte[] frame() {
        byte[] pixels=new byte[SIZE];
        for (int i=0;i<color.length;i++) {
            int rgb=color[i];
            pixels[i*2]=(byte)((rgb>>16&248)|(rgb>>13&7));
            pixels[i*2+1]=(byte)((rgb>>5&224)|(rgb>>3&31));
        }
        return pixels;
    }
}
