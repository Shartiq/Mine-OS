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
    // A single blade pitch loops seamlessly. All powered Prism V10 fans share this atlas sprite.
    static void prismFans() throws Exception {
        int size=64, frames=6;
        var strip=new BufferedImage(size,size*frames,BufferedImage.TYPE_INT_RGB);
        for (int f=0;f<frames;f++) for (int y=0;y<size;y++) for (int x=0;x<size;x++) {
            double dx=x-31.5, dy=y-31.5, r=Math.hypot(dx,dy);
            double angle=Math.atan2(dy,dx)/(2*Math.PI);
            double phase=angle*9+r*0.019-(double)f/frames;
            phase-=Math.floor(phase);
            int color=0x0a1020;
            if (r<26 && phase<0.64)
                color=phase<0.09?0x93c5ec:phase<0.35?0x536d99:0x324969;
            if (r>=26 && r<30)
                color=Color.HSBtoRGB((float)(0.62+0.14*Math.sin(angle*2*Math.PI)),0.84f,1f);
            if (r<8) color=r>6?0x77f6ff:0x1d3354;
            if (r<2) color=0xe8fdff;
            strip.setRGB(x,y+f*size,color);
        }
        ImageIO.write(strip,"png",new File(root,"block/prism_spin.png"));
    }
    public static void main(String[] args) throws Exception {
        if (args.length==0 || !args[0].equals("--wide")) prismFans();
        if (args.length==1 && args[0].equals("--fans")) return;
        var wall=ImageIO.read(new File(root,"gui/aurora.png"));
        for (boolean wide:new boolean[]{false,true}) for (int view=0;view<=7;view++) {
            if (!wide && args.length==1 && args[0].equals("--wide")) continue;
            int width=wide?427:320, size=wide?512:256;
            var img=new BufferedImage(size,size,BufferedImage.TYPE_INT_RGB);
            var g=img.createGraphics();
            g.scale((double)size/width,(double)size/240);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(wall,0,0,width,240,null);
            box(g,0x12182a,0,220,width,20);
            box(g,0x262f52,0,220,44,20);
            box(g,0x1e263b,width-36,220,36,20);
            g.setColor(Color.WHITE);
            g.drawString("Start",6,234);
            for (int i=0;i<6;i++) {
                int y=9+32*i;
                box(g,new int[]{0x5865ed,0xffed9c,0x183659,0x318a82,0x56ed9f,0x4369de}[i],16,y,14,15);
                box(g,i==1?0xff9530:0xffffff,18,y+3,10,5);
                box(g,0xffffff,8,y+19,30,3);
            }
            if (wide) g.translate((width-320)/2,0);
            if (view>0 && view<4) {
                box(g,0x191e32,62,7,251,206);
                box(g,0xeb482d,295,10,15,13);
                g.setColor(Color.WHITE);
                g.drawString(new String[]{"","Minecord","Notepad","Calc"}[view],69,20);
                box(g,view==1?0x30313e:0xfffbe2,64,25,247,186);
                if (view==1) {
                    box(g,0x121624,3,4,314,212);
                    box(g,0x101422,3,21,26,195);
                    box(g,0x181d2d,29,21,85,195);
                    box(g,0x202536,114,21,203,195);
                    box(g,0x272d41,114,21,203,23);
                    box(g,0x6975f6,8,52,17,22);
                    box(g,0x363d65,33,63,77,16);
                    for (int i=0;i<5;i++) box(g,i==4?0x60dfb4:0x949fba,40,51+17*i,43,4);
                    box(g,0x333b51,120,188,144,22);
                    box(g,0x6975f6,266,188,45,22);
                    box(g,0x8993ff,122,30,50,6);
                    g.setColor(Color.WHITE);
                    g.drawString("Minecord",12,17);
                } else if (view==2) {
                    for (int i=0;i<14;i++) box(g,0xd7d6bd,70,40+i*11,234,1);
                } else {
                    box(g,0xb2d5b5,71,32,233,28);
                    for (int i=0;i<20;i++) box(g,i==15?0x191e32:0xced6df,72+i%4*58,66+i/4*28,54,24);
                }
            } else if (view==6 || view==7) {
                boolean music=view==6;
                box(g,0x293150,62,7,251,206);
                box(g,0xeb482d,295,10,15,13);
                g.setColor(Color.WHITE);
                g.drawString(music?"Minetify":"Mineium",69,20);
                box(g,music?0x101d1b:0xedf2fc,64,25,247,186);
                if (music) {
                    box(g,0x183b34,64,25,247,53);
                    box(g,0x55dbc2,73,32,39,39);
                    for(int i=0;i<3;i++) {
                        box(g,new int[]{0x55dbc2,0xba99ff,0xffba73}[i],75,85+i*25,18,18);
                        box(g,0xa4bdb4,101,90+i*25,84,4);
                    }
                    box(g,0x56ed9f,75,166,225,3);
                    box(g,0x56ed9f,174,178,27,24);
                } else {
                    box(g,0xd6dff4,64,25,247,28);
                    box(g,0xffffff,109,30,171,18);
                    g.setColor(new Color(0x4158cc));
                    g.drawString("Mineium",162,84);
                    for(int i=0;i<4;i++) {
                        int x=78+(i%2)*112, y=113+i/2*36;
                        box(g,0xffffff,x,y,108,32);
                        box(g,0x4158cc,x,y,4,32);
                        box(g,0x7387ac,x+8,y+9,55,4);
                    }
                }
            } else if (view==5) {
                box(g,0x111726,62,7,251,206);
                g.setColor(Color.WHITE);
                g.drawString("Deep Dig",69,21);
                box(g,0x202c43,69,29,238,16);
                box(g,0x25304a,69,49,109,129);
                box(g,0x996044,70,51,107,7);
                box(g,0x536480,99,85,48,48);
                for(int i=0;i<7;i++) box(g,0x54edef,104+i*17%33,91+i*11%31,6,5);
                box(g,0x287675,69,157,109,21);
                for(int i=0;i<4;i++) {
                    box(g,0x324361,182,49+i*32,125,29);
                    box(g,0x62f4ca,182,49+i*32,4,29);
                    box(g,0xffce60,270,66+i*32,28,5);
                }
                box(g,0x8871ff,69,201,155,5);
            } else if (view==4) {
                box(g,0x030913,-(width-320)/2,0,width,240);
                box(g,0xbd7751,144,76,32,32);
                box(g,0x85d34d,144,76,32,12);
                g.setColor(Color.WHITE);
                g.drawString("Mine-OS",136,130);
                for(int i=0;i<16;i++) box(g,i<9?0x78ffd1:0x293849,105+i*7,152,5,5);
            }
            g.dispose();
            ImageIO.write(img,"png",new File(root,(wide?"block/wide_view":"block/view")+view+".png"));
        }
    }
}
