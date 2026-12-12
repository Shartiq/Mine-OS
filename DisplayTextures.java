import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

// Bake low-resolution GUI layers for the block atlas. No player data goes into a texture.
class DisplayTextures {
    static final File root=new File("src/main/resources/assets/pixelpc/textures");
    static void box(Graphics g,int color,int x,int y,int w,int h) {
        g.setColor(new Color(color));
        g.fillRect(x,y,w,h);
    }
    public static void main(String[] args) throws Exception {
        var wall=ImageIO.read(new File(root,"gui/bliss.png"));
        for (int view=0;view<=4;view++) {
            var img=new BufferedImage(256,256,BufferedImage.TYPE_INT_RGB);
            var g=img.createGraphics();
            g.scale(0.8,256.0/240);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(wall,0,0,320,240,null);
            box(g,0x2052c8,0,220,320,20);
            box(g,0x369741,0,220,58,20);
            box(g,0x0b94df,274,220,46,20);
            g.setColor(Color.WHITE);
            g.drawString("Start",12,234);
            for (int i=0;i<3;i++) {
                int y=13+46*i;
                box(g,new int[]{0x5865ed,0xffed9c,0x183659}[i],20,y,22,21);
                box(g,i==1?0xff9530:0xffffff,23,y+4,16,7);
                box(g,0xffffff,11,y+26,40,3);
            }
            if (view>0 && view<4) {
                box(g,0x2052c8,62,7,251,206);
                box(g,0xeb482d,295,10,15,13);
                g.setColor(Color.WHITE);
                g.drawString(new String[]{"","Minecord","Notepad","Calc"}[view],69,20);
                box(g,view==1?0x30313e:0xfffbe2,64,25,247,186);
                if (view==1) {
                    box(g,0x1b1d28,64,25,84,186);
                    box(g,0x5865ed,68,32,20,20);
                    for (int i=0;i<5;i++) box(g,0x767b94,94,42+18*i,44,4);
                    box(g,0x464957,154,185,150,20);
                    box(g,0x8993ff,154,32,72,7);
                } else if (view==2) {
                    for (int i=0;i<14;i++) box(g,0xd7d6bd,70,40+i*11,234,1);
                } else {
                    box(g,0xb2d5b5,71,32,233,28);
                    for (int i=0;i<20;i++) box(g,i==15?0x2052c8:0xced6df,72+i%4*58,66+i/4*28,54,24);
                }
            } else if (view==4) {
                box(g,0x030913,0,0,320,240);
                box(g,0xbd7751,144,76,32,32);
                box(g,0x85d34d,144,76,32,12);
                g.setColor(Color.WHITE);
                g.drawString("Mine-OS",136,130);
                for(int i=0;i<16;i++) box(g,i<9?0x78ffd1:0x293849,105+i*7,152,5,5);
            }
            g.dispose();
            ImageIO.write(img,"png",new File(root,"block/view"+view+".png"));
        }
    }
}
