package pixelpc.client.apps.calculator;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import pixelpc.client.DesktopApp;

public final class App implements DesktopApp {
    public String title() { return Component.translatable("gui.pixelpc.calc").getString(); }
    public int order() { return 30; }
    public int preview() { return 3; }
    public Window window() { return Window.COMPACT; }

    private static final int INK=0xff183659, BLUE=0xff293150, WHITE=0xffffffff;
    private final Calculator calc=new Calculator();
    private final Minecraft mc;

    public App(Context c) { mc=c.mc(); }

    public boolean type(String input) {
        if (input.length()==1) calc.press(input.replace('*','×').replace('/','÷').replace(',','.').charAt(0));
        return true;
    }
    public boolean key(KeyEvent e) {
        if (e.key()==257 || e.key()==335) calc.press('=');
        else if (e.key()==259) calc.press('<');
        else if (e.isCopy()) mc.keyboardHandler.setClipboard(calc.display());
        else return false;
        return true;
    }

    public void click(double x,double y) {
        if (x<97 || x>=329 || y<66 || y>=206) return;
        String keys=Calculator.KEYS[(int)(y-66)/28];
        int w=232/keys.length();
        if ((x-97)%w<w-3 && (y-66)%28<25) calc.press(keys.charAt((int)(x-97)/w));
    }

    public void render(GuiGraphicsExtractor g,int mx,int my) {
        var font=mc.font;
        g.fill(96,32,329,60,0xffc6e2cd);
        g.text(font,calc.operator(),105,42,INK,false);
        g.text(font,calc.display(),319-font.width(calc.display()),42,INK,false);
        for (int r=0;r<5;r++) {
            String keys=Calculator.KEYS[r];
            int w=232/keys.length();
            for (int i=0;i<keys.length();i++) {
                int x=97+w*i,y=66+r*28;
                char key=keys.charAt(i);
                boolean hover=mx>=x && mx<x+w-3 && my>=y && my<y+25;
                g.fill(x,y+2,x+w-3,y+26,0xffa4adbc);
                g.fill(x,y,x+w-3,y+24,hover ? 0xffcfebff : key=='=' ? BLUE : WHITE);
                g.text(font,""+key,x+w/2-5,y+8,key=='=' && !hover ? WHITE : INK,false);
            }
        }
    }

    public void icon(GuiGraphicsExtractor g) {
        g.fill(1,0,21,21,INK);
        g.fill(3,2,19,7,0xffa5f2be);
        for (int i=0;i<9;i++) {
            int x=4+i%3*5,h=9+i/3*4;
            g.fill(x,h,x+4,h+3,i==8 ? 0xffff863f : 0xffffffff);
        }
    }
}
