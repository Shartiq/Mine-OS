package pixelpc.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.client.renderer.RenderPipelines;
import java.util.ArrayList;
import java.util.function.DoubleConsumer;

/** Logical portrait content, below the phone title bar. */
public final class MobileUI {
    private record Hit(int x,int y,int w,int h,Runnable action) {}
    private final ArrayList<Hit> hits=new ArrayList<>();
    public final GuiGraphicsExtractor g;
    private final Font font;
    private final int mx,my;
    public DoubleConsumer wheel;
    public boolean browser;
    public MobileUI(GuiGraphicsExtractor g,Font font,int mx,int my) {
        this.g=g; this.font=font; this.mx=mx; this.my=my;
    }
    public int mouseX() { return mx; }
    public static String tr(String key) { return Component.translatable("phone.pixelpc."+key).getString(); }
    public void hit(int x,int y,int w,int h,Runnable action) { hits.add(new Hit(x,y,w,h,action)); }
    boolean click(double x,double y) {
        for (int i=hits.size()-1;i>=0;i--) {
            var b=hits.get(i);
            if (x>=b.x && x<b.x+b.w && y>=b.y && y<b.y+b.h) { b.action.run(); return true; }
        }
        return false;
    }
    public void card(int x,int y,int w,int h,int color) {
        g.fill(x+4,y,x+w-4,y+1,color);
        g.fill(x+2,y+1,x+w-2,y+2,color);
        g.fill(x+1,y+2,x+w-1,y+4,color);
        g.fill(x,y+4,x+w,y+h-4,color);
        g.fill(x+1,y+h-4,x+w-1,y+h-2,color);
        g.fill(x+2,y+h-2,x+w-2,y+h-1,color);
        g.fill(x+4,y+h-1,x+w-4,y+h,color);
    }
    public void text(String value,int x,int y,int width,int color) {
        g.text(font,font.plainSubstrByWidth(value,width),x,y,color,false);
    }
    public void center(String value,int x,int y,int width,float size,int color) {
        size=Math.min(size,width/(float)Math.max(1,font.width(value)));
        g.pose().pushMatrix();
        g.pose().translate(x,y).scale(size,size);
        g.text(font,value,-font.width(value)/2,0,color,false);
        g.pose().popMatrix();
    }
    public void button(int x,int y,int w,int h,String title,int color,Runnable action) {
        card(x,y,w,h,color);
        if (mx>=x && mx<x+w && my>=y && my<y+h) card(x,y,w,h,0x24ffffff);
        center(title,x+w/2,y+h/2-4,w-6,1,0xffffffff);
        hit(x,y,w,h,action);
    }
    private static final java.util.List<Identifier> WALLS=DesktopPreferences.BACKGROUNDS.stream()
        .map(id->Identifier.fromNamespaceAndPath("pixelpc","textures/gui/"+id+".png")).toList();
    public static void picture(GuiGraphicsExtractor g,int index,int x,int y,int w,int h) {
        int scaled=Math.max(w,Math.round(h*16f/9));
        g.blit(RenderPipelines.GUI_TEXTURED,WALLS.get(index),x,y,(scaled-w)/2f,0,w,h,scaled,h);
    }
}
