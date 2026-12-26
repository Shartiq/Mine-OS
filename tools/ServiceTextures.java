import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Random;
import javax.imageio.ImageIO;

// Run from the project root with java tools/ServiceTextures.java.
class ServiceTextures {
    static void save(String name, BufferedImage image) throws Exception {
        ImageIO.write(image,"png",new File("src/main/resources/assets/pixelpc/textures/"+name+".png"));
    }
    public static void main(String[] args) throws Exception {
        for (boolean prism : new boolean[]{false,true}) {
            var glass=new BufferedImage(128,128,BufferedImage.TYPE_INT_ARGB);
            for(int y=0;y<128;y++) for(int x=0;x<128;x++) {
                int u=Math.min(x,127-x),v=Math.min(y,127-y),edge=Math.min(u,v);
                int diagonal=x+y*3/4;
                int c=prism?0x151e5360:0x22152a3a;
                if(diagonal<81) c=prism?0x2556a6ad:0x25455c71;
                if(diagonal>=67 && diagonal<75 || diagonal==78) c=0x344f7888;
                if(edge==2) c=prism?0xff48858a:0xff394750;
                if(edge<2) c=0xff151b21;
                if(edge==0 && (y==0 || x==0)) c=0xff42505a;
                int d=(u-5)*(u-5)+(v-5)*(v-5);
                if(d<=5) c=d>=4?0xff10161a:v<5?0xff71818a:0xff354049;
                glass.setRGB(x,y,c);
            }
            save("block/glass_tower"+(prism?"_pro":""),glass);
        }
        var paste=new BufferedImage(32,32,BufferedImage.TYPE_INT_ARGB);
        for(int y=0;y<32;y++) for(int x=0;x<32;x++) {
            double dx=x-15.5,dy=y-16.5;
            double r=Math.hypot(dx,dy)+.85*Math.sin(Math.atan2(dy,dx)*5);
            if(r<13) paste.setRGB(x,y,r>11?0xff515966:dx+dy>7?0xff878d96:
                Math.hypot(dx+4,dy+4)<4?0xffebeff2:0xffb3bac1);
        }
        save("paste_drop",paste);
        for(boolean fan:new boolean[]{false,true}) {
            var dust=new BufferedImage(64,64,BufferedImage.TYPE_INT_ARGB);
            var rng=new Random(1103);
            for(int stage=1;stage<=3;stage++) {
                for(int i=0;i<160*stage;i++) {
                    int x=rng.nextInt(64),y=rng.nextInt(64);
                    double r=Math.hypot(x-31.5,y-31.5);
                    if(fan && (r>31 || r<21 && r>9 && rng.nextInt(4)!=0)) continue;
                    if(!fan && y%8>2 && x>5 && x<58 && rng.nextBoolean()) continue;
                    int shade=95+rng.nextInt(84);
                    int color=0xff000000 | shade<<16 | (shade-9)<<8 | (shade-24);
                    dust.setRGB(x,y,color);
                    if(x<63 && rng.nextBoolean()) dust.setRGB(x+1,y,color);
                }
                save((fan?"dust_fan":"dust_grille")+stage,dust);
            }
        }
    }
}
