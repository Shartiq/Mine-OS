package pixelpc.client.apps.steamine;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import pixelpc.client.apps.minecord.ProfileTextures;

// Profile cosmetics: preset avatars, frames, backgrounds, colour themes and the points shop.
final class Looks {
    private Looks() {}

    enum Kind { FRAME, BACKGROUND }

    record Item(String id,Kind kind,int index,String key,int cost) {}

    static final int FRAMES=5, BACKGROUNDS=6, CUSTOM_BACKGROUND=5, AVATARS=6, THEMES=4;

    private static final String[] FRAME_KEYS={"frameNone","frameNeon","frameFire","frameEmerald","frameGold"};
    private static final int[] FRAME_COSTS={0,0,300,300,600};
    private static final String[] BACKGROUND_KEYS={"bgDefault","bgShaft","bgSpace","bgSunset","bgRetro","bgCustom"};
    private static final int[] BACKGROUND_COSTS={0,0,400,400,500,0};
    private static final String[] AVATAR_KEYS={"faceCat","faceRobot","faceSlime","faceCrystal","faceMiner","faceGhost"};

    static Item frame(int index) {
        return new Item("frame"+index,Kind.FRAME,index,FRAME_KEYS[index],FRAME_COSTS[index]);
    }

    static Item background(int index) {
        return new Item("bg"+index,Kind.BACKGROUND,index,BACKGROUND_KEYS[index],BACKGROUND_COSTS[index]);
    }

    static String avatarKey(int index) { return AVATAR_KEYS[index]; }

    // Paid items, in shop order.
    static final Item[] SHOP={frame(2),frame(3),frame(4),background(2),background(3),background(4)};

    static Item item(String id) {
        for (int i=0;i<FRAMES;i++) if (frame(i).id().equals(id)) return frame(i);
        for (int i=0;i<BACKGROUNDS;i++) if (background(i).id().equals(id)) return background(i);
        return null;
    }

    // ---------------------------------------------------------------- themes

    record Theme(String key,int panel,int side,int accent,int swatch) {}

    static final Theme[] THEME={
        new Theme("themeDefault",0x1d1f24,0x17191d,0xff66c0f4,0xff2c3138),
        new Theme("themeSummer",0x3a2a14,0x2c200f,0xffffb84d,0xffc9861d),
        new Theme("themeMidnight",0x0e1022,0x0a0b18,0xff8d97ff,0xff0b0d26),
        new Theme("themePurple",0x2a1238,0x200d2b,0xffd27dff,0xff7a2c8f)};

    static Theme theme(int index) { return THEME[Math.floorMod(index,THEMES)]; }

    // ---------------------------------------------------------------- avatars

    private static final String[][] FACES={
        {"o......o","oo....oo","oooooooo","ogwoowgo","oooooooo","oooppooo","owoooowo",".oooooo."},
        {"...aa...","...aa...","mmmmmmmm","mccmmccm","mccmmccm","mmmmmmmm","mrrrrrrm","mmmmmmmm"},
        {"........",".ssssss.","ssssssss","skksskks","ssssssss","sssddsss","ssssssss",".ssssss."},
        {"...cc...","..cwcc..",".ccwccc.","cccccccc",".cccccb.","..cccb..","...cb...","....b..."},
        {"..yyyy..",".yyLyyy.","hhhhhhhh","ffffffff","feffffef","ffffffff","fbbbbbbf",".bbbbbb."},
        {"..wwww..",".wwwwww.","wwkwwkww","wwkwwkww","wwwwwwww","wwwkkwww","wwwwwwww","ww.ww.ww"}};
    private static final int[] FACE_BG={0xff2b3f5c,0xff1d2a3a,0xff16261a,0xff0f1e32,0xff2a2a2a,0xff241a33};

    private static int faceColor(char c) {
        return switch (c) {
            case 'o' -> 0xffe08a3c; case 'g' -> 0xff7cd35a; case 'w' -> 0xffffffff; case 'p' -> 0xffff8fb1;
            case 'a' -> 0xffff5a5a; case 'm' -> 0xff9aa7b8; case 'c' -> 0xff66c0f4; case 'r' -> 0xff2c3440;
            case 's' -> 0xff6fd36a; case 'k' -> 0xff1b3a1d; case 'd' -> 0xff2f6b2c; case 'b' -> 0xff3775c8;
            case 'y' -> 0xffffcc33; case 'L' -> 0xffffffff; case 'h' -> 0xffb8860b; case 'f' -> 0xffe7b48f;
            case 'e' -> 0xff222222;
            default -> 0;
        };
    }

    static void avatar(GuiGraphicsExtractor g,ProfileTextures textures,String custom,int preset,int x,int y,int size) {
        if (!custom.isEmpty() && textures!=null) {
            textures.draw(g,custom,x,y,size,size);
            return;
        }
        int index=Math.floorMod(preset,AVATARS);
        g.fill(x,y,x+size,y+size,FACE_BG[index]);
        g.pose().pushMatrix();
        g.pose().translate(x,y);
        g.pose().scale(size/8f,size/8f);
        String[] rows=FACES[index];
        for (int row=0;row<8;row++) for (int col=0;col<8 && col<rows[row].length();col++) {
            char c=rows[row].charAt(col);
            if (index==5 && c=='k') { g.fill(col,row,col+1,row+1,0xff2a1f3d); continue; }
            if (index==2 && c=='k') { g.fill(col,row,col+1,row+1,0xff1b3a1d); continue; }
            if (index==3 && c=='b') { g.fill(col,row,col+1,row+1,0xff3775c8); continue; }
            if (index==4 && c=='b') { g.fill(col,row,col+1,row+1,0xff6b4226); continue; }
            int color=faceColor(c);
            if (color!=0) g.fill(col,row,col+1,row+1,color);
        }
        g.pose().popMatrix();
    }

    // ---------------------------------------------------------------- frames

    private static void band(GuiGraphicsExtractor g,int x,int y,int size,int thick,int offset,int a,int b) {
        int l=x-offset, t=y-offset, r=x+size+offset, bot=y+size+offset;
        Ui.horizontal(g,l,t,r,t+thick,a,b);
        Ui.horizontal(g,l,bot-thick,r,bot,b,a);
        Ui.vertical(g,l,t,l+thick,bot,a,b);
        Ui.vertical(g,r-thick,t,r,bot,b,a);
    }

    private static void glow(GuiGraphicsExtractor g,int x,int y,int size,int offset,int color) {
        int l=x-offset, t=y-offset, r=x+size+offset, b=y+size+offset;
        g.fill(l,t,r,t+1,color); g.fill(l,b-1,r,b,color);
        g.fill(l,t+1,l+1,b-1,color); g.fill(r-1,t+1,r,b-1,color);
    }

    static void frame(GuiGraphicsExtractor g,int frame,int x,int y,int size) {
        long now=System.currentTimeMillis();
        int thick=size>=24?2:1;
        switch (frame) {
            case 1 -> {
                glow(g,x,y,size,thick+1,0x604fc3ff);
                band(g,x,y,size,thick,thick,0xff4fc3ff,0xffd65cff);
            }
            case 2 -> {
                glow(g,x,y,size,thick+1,0x70ff4a1a);
                band(g,x,y,size,thick,thick,0xffff6a1a,0xffffd04a);
                for (int i=0;i<6;i++) {
                    long s=(now/120+i*37L)*2654435761L;
                    int side=(int)(s>>>8&3), pos=(int)((s>>>12)%Math.max(1,size));
                    int px=side==0?x+pos:side==1?x+size+thick:side==2?x+pos:x-thick-1;
                    int py=side==0?y-thick-1:side==1?y+pos:side==2?y+size+thick:y+pos;
                    g.fill(px,py,px+1,py+1,(i&1)==0?0xffffe08a:0xffff7b2e);
                }
            }
            case 3 -> {
                glow(g,x,y,size,thick+2,0x3022ff55);
                glow(g,x,y,size,thick+1,0x7022ff55);
                band(g,x,y,size,thick,thick,0xff2bff6a,0xff14c24a);
            }
            case 4 -> {
                band(g,x,y,size,thick,thick,0xffffe9a0,0xffb8860b);
                int d=thick+1;
                for (int[] c:new int[][]{{x-d,y-d},{x+size+d-2,y-d},{x-d,y+size+d-2},{x+size+d-2,y+size+d-2}})
                    g.fill(c[0],c[1],c[0]+2,c[1]+2,(now/300)%2==0?0xffffffff:0xffffd86b);
            }
            default -> {}
        }
    }

    // ---------------------------------------------------------------- backgrounds

    private static void disc(GuiGraphicsExtractor g,int cx,int cy,int r,int color) {
        for (int dy=-r;dy<=r;dy++) {
            int half=(int)Math.round(Math.sqrt(r*r-dy*dy));
            g.fill(cx-half,cy+dy,cx+half,cy+dy+1,color);
        }
    }

    // Scenes are painted at one reference size, then scaled and clipped to the target box.
    static final int SCENE_W=412, SCENE_H=156;

    static void background(GuiGraphicsExtractor g,ProfileTextures textures,int bg,String image,int x,int y,int w,int h) {
        if (w<=0 || h<=0) return;
        g.enableScissor(x,y,x+w,y+h);
        g.pose().pushMatrix();
        g.pose().translate(x,y);
        g.pose().scale(w/(float)SCENE_W,h/(float)SCENE_H);
        scene(g,textures,bg,image);
        g.pose().popMatrix();
        g.disableScissor();
    }

    private static void scene(GuiGraphicsExtractor g,ProfileTextures textures,int bg,String image) {
        int x=0, y=0, w=SCENE_W, h=SCENE_H, r=w, b=h;
        switch (bg) {
            case 1 -> {
                Ui.vertical(g,x,y,r,b,0xff10203a,0xff070b12);
                for (int i=0;i*10<h;i++) {
                    int band=10+(i*13)%34;
                    g.fill(x,y+i*10,x+band,y+i*10+10,0xff17304c);
                    g.fill(r-band,y+i*10+4,r,y+i*10+14>b?b:y+i*10+14,0xff142a44);
                }
                g.fill(x,b-12,r,b,0xff1f3a58);
                for (int cx=x+30;cx<r-20;cx+=70) {
                    g.fill(cx,b-20,cx+10,b-10,0xff239aa6);
                    g.fill(cx+3,b-27,cx+8,b-16,0xff66c0f4);
                    g.fill(cx+3,b-27,cx+6,b-23,0xffffffff);
                }
            }
            case 2 -> {
                Ui.vertical(g,x,y,r,b,0xff05060f,0xff141a3a);
                long seed=42;
                for (int i=0;i<90;i++) {
                    seed=seed*6364136223846793005L+1442695040888963407L;
                    int sx=x+(int)((seed>>>33)%w), sy=y+(int)((seed>>>17)%h);
                    g.fill(sx,sy,sx+1,sy+1,i%7==0?0xffffffff:0xff8fa3d9);
                }
                disc(g,r-70,y+50,30,0xff6b3fa0);
                disc(g,r-76,y+44,22,0xff8a5cc4);
                g.fill(r-118,y+52,r-22,y+54,0x80c9b6ff);
            }
            case 3 -> {
                Ui.vertical(g,x,y,r,y+h*2/3,0xffff9a3c,0xff5b2a86);
                g.fill(x,y+h*2/3,r,b,0xff2a1640);
                disc(g,x+w/2,y+h*2/3,34,0xffffd27a);
                for (int i=0;i<4;i++) g.fill(x+w/2-40,y+h*2/3-6-i*7,x+w/2+40,y+h*2/3-4-i*7,0xffef7a4a);
                for (int i=0;i<w;i+=4) {
                    int hill=(int)(10+8*Math.sin(i/23.0)+5*Math.sin(i/9.0));
                    g.fill(x+i,b-hill-20,x+i+4,b,0xff1d0f2e);
                }
            }
            case 4 -> {
                Ui.vertical(g,x,y,r,y+h/2,0xff120a2e,0xff3a0f5e);
                g.fill(x,y+h/2,r,b,0xff0b0620);
                disc(g,x+w/2,y+h/2,30,0xffff5fa2);
                for (int i=0;i<5;i++) g.fill(x+w/2-31,y+h/2-4-i*6,x+w/2+31,y+h/2-2-i*6,0xff3a0f5e);
                for (int i=0;i<=8;i++) g.fill(x,y+h/2+i*i+1,r,y+h/2+i*i+2,0xffb84dff);
                for (int i=-10;i<=10;i++) {
                    int top=x+w/2+i*8, bottom=x+w/2+i*40;
                    for (int step=0;step<h/2;step+=2)
                        g.fill(top+(bottom-top)*step/(h/2),y+h/2+step,top+(bottom-top)*step/(h/2)+1,y+h/2+step+2,0x90b84dff);
                }
            }
            case 5 -> {
                if (!image.isEmpty() && textures!=null) textures.draw(g,image,x,y,w,h);
                else Ui.vertical(g,x,y,r,b,0xff1f2b3a,0xff0b0e13);
            }
            default -> Ui.vertical(g,x,y,r,b,0xff1f2b3a,0xff0b0e13);
        }
    }
}
