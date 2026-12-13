package pixelpc.client;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

import pixelpc.Minecord;
import pixelpc.Control;

final class Apps {
    private static final int WHITE=0xffffffff, BLUE=0xff293150, INK=0xff183659, VIOLET=0xff5865ed;
    private enum App {
        CHAT(1), NOTES(2), CALC(3), MINE(5), MUSIC(6), WEB(7); // View 4 is the boot screen.
        final String preview;
        App(int id) { preview=Integer.toString(id); }
    }
    private static final int FIRST=2, ROW=36;
    private static final int[] BARS={6,12,16,8,12};
    private final Minetify music;
    final Mineium web;
    private final Minecraft mc;
    private final Font font;
    final MinecordPanel panel;
    private final Calculator calc=new Calculator();
    private final MinePanel mine;
    private final Notes notes=new Notes();
    private App current;
    private int ticks, noteScroll, saveDelay;

    Apps(Minecraft mc, BlockPos pos) {
        this.mc=mc;
        font=mc.font;
        web=new Mineium(mc);
        music=Minetify.INSTANCE;
        music.desktop(pos);
        mine=new MinePanel(mc);
        panel=new MinecordPanel(mc,Minecord.station(pos));
    }

    private static String tr(String key) {
        return Component.translatable("gui.pixelpc."+key).getString();
    }

    void tick() {
        ticks++;
        panel.tick();
        if (current==App.WEB) web.tick();
        if (current==App.MINE) mine.tick();
        if (saveDelay>0 && --saveDelay==0) notes.save();
    }

    void removed() {
        web.close();
        panel.open(false);
        notes.save();
        if (current==App.MINE) mine.save();
        if (mc.getConnection()!=null && ClientPlayNetworking.canSend(Minecord.Request.TYPE))
            ClientPlayNetworking.send(new Minecord.Request(true,""));
    }

    private void open(App app) {
        notes.save();
        if (current==App.MINE) mine.save();
        if (current==App.WEB && app!=App.WEB) web.close();
        current=app;
        if (app==App.MUSIC) music.refresh();
        if (app==App.MINE) mine.open();
        if (app==App.NOTES) notes.load();
        panel.open(app==App.CHAT);
        if (ClientPlayNetworking.canSend(Control.TYPE))
            ClientPlayNetworking.send(new Control("view",app==null?"0":app.preview,""));
    }

    private String title(App app) {
        return switch(app) {
            case MUSIC -> "Minetify";
            case WEB -> "Mineium";
            case CHAT -> "Minecord";
            case NOTES -> tr("notes");
            case MINE -> tr("mine.title");
            case CALC -> tr("calc");
        };
    }

    void render(GuiGraphicsExtractor g,int mx,int my) {
        for (App app:App.values()) {
            int y=FIRST+app.ordinal()*ROW;
            if (mx>=1 && mx<62 && my>=y && my<y+ROW-1 || current==app)
                g.fill(1,y,62,y+ROW-1,0x662755b7);
            icon(g,app,y+1);
            String label=title(app);
            g.text(font,label,31-font.width(label)/2,y+25,WHITE);
        }
        music.taskbar(g);
        if (current==null) return;
        if (current==App.CHAT) {
            g.fill(7,7,313,213,0xff161927);
            g.text(font,"Minecord",15,13,WHITE,false);
            g.fill(295,10,310,23,0xffbd435a);
            g.text(font,"x",300,12,WHITE,false);
            panel.render(g,mx,my);
            return;
        }
        g.fill(64,9,315,215,0x55000000);
        g.fill(62,7,313,213,BLUE);
        g.fill(63,8,312,10,0xff707be9);
        g.text(font,title(current),69,13,WHITE);
        g.fill(295,10,310,23,0xffdb442b);
        g.text(font,"x",300,12,WHITE);
        g.fill(64,25,311,211,0xffebebdf);
        switch(current) {

            case MUSIC -> music.render(g,mx,my);
            case WEB -> web.render(g,mx,my);
            case NOTES -> paper(g);
            case MINE -> mine.render(g,mx,my);
            case CALC -> keypad(g,mx,my);
        }
    }

    private void icon(GuiGraphicsExtractor g,App app,int y) {
        g.fill(22,y+2,43,y+23,0x66000000);
        switch(app) {
            case CHAT -> {
                g.fill(20,y,42,y+20,VIOLET);
                g.fill(23,y+5,39,y+14,WHITE);
                g.fill(26,y+14,30,y+17,WHITE);
                for (int x=26;x<=34;x+=4) g.fill(x,y+9,x+2,y+11,VIOLET);
                if (panel.unread()) g.fill(37,y,43,y+6,0xffff4433);
            }
            case NOTES -> {
                g.fill(22,y,40,y+21,0xffffed9c);
                g.fill(22,y,40,y+4,0xffed9d32);
                for (int h=7;h<19;h+=4) g.fill(25,y+h,37,y+h+1,0xffa49364);
            }
            case MUSIC -> {
                g.fill(20,y,42,y+21,0xff132f29);
                for(int i=0;i<5;i++) {
                    int h=BARS[i];
                    g.fill(22+i*4,y+11-h/2,24+i*4,y+11+h/2,0xff56ed9f);
                }
            }
            case WEB -> {
                g.fill(21,y+2,41,y+19,0xff4369de);
                g.fill(24,y,38,y+21,0xff4369de);
                g.fill(25,y+4,37,y+16,0xff77dbff);
                g.fill(22,y+9,40,y+11,WHITE);
                g.fill(30,y+2,32,y+19,WHITE);
                g.fill(34,y+13,40,y+19,0xfffcd762);
            }
            case MINE -> MinePanel.icon(g,20,y);
            case CALC -> {
                g.fill(21,y,41,y+21,INK);
                g.fill(23,y+2,39,y+7,0xffa5f2be);
                for (int i=0;i<9;i++) {
                    int x=24+i%3*5,h=y+9+i/3*4;
                    g.fill(x,h,x+4,h+3,i==8 ? 0xffff863f : WHITE);
                }
            }
        }
    }

    private record Row(String text,int color) {}

    private void wrap(List<Row> rows,String text,int color,int width) {
        do {
            String line=font.plainSubstrByWidth(text,width);
            rows.add(new Row(line,color));
            if (line.isEmpty()) break;
            text=text.substring(line.length());
        } while (!text.isEmpty());
    }

    private String cursor() { return ticks%20<12 ? "_" : " "; }

    private void paper(GuiGraphicsExtractor g) {
        g.fill(64,25,311,190,0xfffffce8);
        List<Row> rows=new ArrayList<>();
        for (String line:(notes.text+cursor()).split("\n",-1)) wrap(rows,line,INK,228);
        noteScroll=Math.clamp(noteScroll,0,Math.max(0,rows.size()-14));
        int end=rows.size()-noteScroll;
        int y=32;
        for (int i=Math.max(0,end-14);i<end;i++,y+=11) {
            g.fill(69,y+9,305,y+10,0xffe4e0cd);
            g.text(font,rows.get(i).text(),72,y,INK,false);
        }
        String status=notes.failed ? "error" : notes.dirty ? "saving" : "local";
        g.text(font,tr(status),70,196,notes.failed ? 0xffb22723 : INK,false);
        g.text(font,notes.text.length()+"/1024",248,196,INK,false);
    }

    private void keypad(GuiGraphicsExtractor g,int mx,int my) {
        g.fill(71,32,304,60,0xffc6e2cd);
        g.text(font,calc.operator(),80,42,INK,false);
        g.text(font,calc.display(),294-font.width(calc.display()),42,INK,false);
        for (int r=0;r<5;r++) {
            String keys=Calculator.KEYS[r];
            int w=232/keys.length();
            for (int i=0;i<keys.length();i++) {
                int x=72+w*i,y=66+r*28;
                char key=keys.charAt(i);
                boolean hover=mx>=x && mx<x+w-3 && my>=y && my<y+25;
                g.fill(x,y+2,x+w-3,y+26,0xffa4adbc);
                g.fill(x,y,x+w-3,y+24,hover ? 0xffcfebff : key=='=' ? BLUE : WHITE);
                g.text(font,""+key,x+w/2-5,y+8,key=='=' && !hover ? WHITE : INK,false);
            }
        }
    }

    void click(double x,double y) {
        if (y>=220 && x>=125 && x<270) music.toggle();
        else if (x>=295 && x<310 && y>=10 && y<23) open(null);
        else if (current==App.CHAT) panel.click(x,y);
        else if (x>=1 && x<62 && y>=FIRST && y<FIRST+App.values().length*ROW)
            open(App.values()[(int)(y-FIRST)/ROW]);
        else if (current==App.MUSIC) music.click(x,y);
        else if (current==App.WEB) web.click(x,y);
        else if (current==App.MINE) mine.click(x,y);
        else if (current==App.CALC && x>=72 && x<304 && y>=66 && y<206) {
            String keys=Calculator.KEYS[(int)(y-66)/28];
            int w=232/keys.length();
            if ((x-72)%w<w-3 && (y-66)%28<25) calc.press(keys.charAt((int)(x-72)/w));
        }
    }

    boolean scroll(double x,double y,double delta) {
        if (current==App.MUSIC) return music.scroll(delta);
        if (current==App.WEB) return web.scroll(x,y,delta);
        int lines=(int)Math.signum(delta)*3;
        if (current==App.NOTES) noteScroll+=lines;
        else if (current==App.CHAT) panel.scroll(x,lines/3);
        else return false;
        return true;
    }

    boolean type(String input) {
        if (current==null) return false;
        if (current==App.WEB) return web.type(input);
        if (current==App.MINE || current==App.MUSIC) return false;
        if (current==App.CALC) {
            if (input.length()==1) calc.press(input.replace('*','×').replace('/','÷').replace(',','.').charAt(0));
            return true;
        }
        boolean chat=current==App.CHAT;
        String text=chat ? panel.text() : notes.text;
        int limit=chat ? panel.limit() : Notes.LIMIT;
        StringBuilder out=new StringBuilder(text);
        for (int i=0;i<input.length() && out.length()<limit;) {
            int cp=input.codePointAt(i);
            i+=Character.charCount(cp);
            if (cp=='§' || Character.isISOControl(cp) && !(cp=='\n' && !chat)) continue;
            if (out.length()+Character.charCount(cp)>limit) break;
            out.appendCodePoint(cp);
        }
        update(out.toString());
        return true;
    }

    private void update(String value) {
        if (current==App.CHAT) panel.text(value);
        else {
            noteScroll=0;
            notes.edit(value);
            saveDelay=15;
        }
    }

    boolean key(KeyEvent e) {
        if (current==null) return false;
        if (current==App.WEB && web.key(e)) return true;
        int k=e.key();
        if (k==256) { if (current!=App.CHAT || !panel.cancel()) open(null); return true; }
        if (current==App.MINE || current==App.WEB || current==App.MUSIC) return false;
        if (k==257 || k==335) {
            if (current==App.CHAT) panel.send();
            else if (current==App.CALC) calc.press('=');
            else type("\n");
            return true;
        }
        String value=current==App.CHAT ? panel.text() : current==App.NOTES ? notes.text : calc.display();
        if (k==259) {
            if (current==App.CALC) calc.press('<');
            else if (!value.isEmpty()) update(value.substring(0,value.offsetByCodePoints(value.length(),-1)));
            return true;
        }
        if (e.isPaste() && current!=App.CALC) return type(mc.keyboardHandler.getClipboard());
        if (e.isCopy()) { mc.keyboardHandler.setClipboard(value); return true; }
        return false;
    }
}
