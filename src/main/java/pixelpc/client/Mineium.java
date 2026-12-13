package pixelpc.client;

import java.util.ArrayDeque;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

final class Mineium {
    private static final int INK=0xff1b3051, BLUE=0xff4158cc, WHITE=0xffffffff;
    private static final String[] PAGES={"home","setup","discs","music","mine"};
    private static final int[] COLORS={BLUE,0xff4193ed,0xff8c68db,0xff178965,0xffbd6a30};
    private final Minecraft mc;
    private final ArrayDeque<Integer> history=new ArrayDeque<>();
    private int page, ticks;
    private boolean editing;
    private String input="";

    Mineium(Minecraft mc) { this.mc=mc; }
    void tick() { ticks++; }
    private String tr(String key) { return Component.translatable("gui.pixelpc.web."+key).getString(); }

    private void visit(int next) {
        if (next!=page) {
            if (history.size()==32) history.removeFirst();
            history.addLast(page);
            page=next;
        }
        editing=false;
    }
    private void navigate() {
        String address=input.strip().toLowerCase(Locale.ROOT);
        if (address.startsWith("mine://")) address=address.substring(7);
        for(int i=0;i<PAGES.length;i++) {
            if (address.equals(PAGES[i]) || address.equals(tr(PAGES[i]).toLowerCase(Locale.ROOT))) {
                visit(i);
                return;
            }
        }
        visit(-1);
    }
    boolean type(String text) {
        if (!editing) return false;
        text.codePoints().filter(c->!Character.isISOControl(c) && c!='§')
            .limit(64-input.length()).forEach(c->{ if (input.length()+Character.charCount(c)<=64) input+=Character.toString(c); });
        return true;
    }
    boolean key(KeyEvent e) {
        if (!editing) return false;
        if (e.key()==256) editing=false;
        else if (e.key()==257 || e.key()==335) navigate();
        else if (e.key()==259 && !input.isEmpty()) input=input.substring(0,input.offsetByCodePoints(input.length(),-1));
        else if (e.isPaste()) type(mc.keyboardHandler.getClipboard());
        return true;
    }

    void click(double x,double y) {
        if (y>=30 && y<48 && x>=109 && x<280) {
            if (!editing) input="";
            editing=true;
            return;
        }
        if (y>=30 && y<48 && x>=282 && x<306 && editing) { navigate(); return; }
        editing=false;
        if (y>=30 && y<48) {
            if (x>=68 && x<87 && !history.isEmpty()) page=history.removeLast();
            if (x>=88 && x<108) visit(0);
        }
        if (page==0 && y>=113 && y<181 && (y-113)%36<32 && x>=78 && x<298 && (x-78)%112<108)
            visit(1+(int)(x-78)/112+2*((int)(y-113)/36));
    }

    void render(GuiGraphicsExtractor g,int mx,int my) {
        var f=mc.font;
        g.fill(64,25,311,211,0xffedf2fc);
        g.fill(64,25,311,53,0xffd6dff4);
        g.text(f,"<",74,35,history.isEmpty()?0xff8495b3:INK,false);
        g.fill(93,37,102,44,BLUE);
        for(int i=0;i<5;i++) g.fill(97-i,32+i,98+i,33+i,BLUE);
        g.fill(109,30,280,48,WHITE);
        String value=editing?input+(ticks%20<10?"_":""):page<0?input:"mine://"+PAGES[page];
        g.text(f,f.plainSubstrByWidth(value,160,true),114,35,INK,false);
        g.fill(282,30,306,48,BLUE);
        g.text(f,">",291,35,WHITE,false);
        if (page==0) {
            g.text(f,"Mineium",188-f.width("Mineium")/2,75,BLUE,false);
            String title=tr("home");
            g.text(f,title,188-f.width(title)/2,91,INK,false);
            for(int i=0;i<4;i++) {
                int x=78+i%2*112,y=113+i/2*36;
                g.fill(x,y,x+108,y+32,mx>=x && mx<x+108 && my>=y && my<y+32?0xffdce4ff:WHITE);
                g.fill(x,y,x+3,y+32,COLORS[i+1]);
                g.text(f,f.plainSubstrByWidth(tr(PAGES[i+1]),94),x+8,y+6,INK,false);
                g.text(f,"mine://"+PAGES[i+1],x+8,y+18,0xff597498,false);
            }
        } else {
            String name=page<0?"missing":PAGES[page];
            g.text(f,tr(name),78,72,BLUE,false);
            int y=95;
            for(var line:f.split(Component.literal(tr(name+".body")),215)) {
                if (y>177) break;
                g.text(f,line,78,y,INK,false);
                y+=12;
            }
        }
        g.text(f,tr("offline"),78,193,0xff516888,false);
    }
}
