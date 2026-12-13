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
    private static final int FIRST=9, ROW=32;
    private static final int[] BARS={6,12,16,8,12};
    final DesktopPreferences prefs=new DesktopPreferences(net.fabricmc.loader.api.FabricLoader
            .getInstance().getConfigDir().resolve("mine-os-desktop.properties"));
    private final Minetify music;
    final Mineium web;
    private final Minecraft mc;
    private final Font font;
    final MinecordPanel panel;
    private final Calculator calc=new Calculator();
    private final MinePanel mine;
    private final Notes notes;
    private final AppTabs<App> tabs=new AppTabs<>();
    private int ticks, noteScroll, saveDelay;

    Apps(Minecraft mc, BlockPos pos, java.util.UUID device, java.util.UUID account) {
        notes=new Notes(net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir(),device);
        this.mc=mc;
        font=mc.font;
        web=new Mineium(mc);
        music=Minetify.INSTANCE;
        music.desktop(pos);
        mine=new MinePanel(mc);
        panel=new MinecordPanel(mc,pos,account);
    }

    private static String tr(String key) {
        return Component.translatable("gui.pixelpc."+key).getString();
    }

    void tick() {
        ticks++;
        panel.tick();
        if (tabs.selected==App.WEB) web.tick();
        if (tabs.contains(App.MINE)) mine.tick();
        if (saveDelay>0 && --saveDelay==0) notes.save();
    }

    void removed() {
        web.close();
        panel.open(false);
        panel.dispose();
        notes.save();
        if (tabs.contains(App.MINE)) mine.save();
        if (mc.getConnection()!=null && ClientPlayNetworking.canSend(Minecord.Request.TYPE))
            ClientPlayNetworking.send(new Minecord.Request(true,""));
    }

    boolean browserVisible() { return tabs.selected==App.WEB; }

    private void open(App app) {
        if (app==tabs.selected) return;
        if (tabs.select(app)) {
            if (app==App.MUSIC) music.refresh();
            if (app==App.MINE) mine.open();
            if (app==App.NOTES) notes.load();
            if (app==App.CHAT) panel.open(true);
        }
        focus();
    }

    private void close(App app) {
        if (app==App.WEB) web.close();
        if (app==App.MINE) mine.save();
        if (app==App.CHAT) panel.open(false);
        if (app==App.NOTES) notes.save();
        boolean active=tabs.selected==app;
        tabs.close(app);
        if (active) focus();
    }

    private void focus() {
        panel.focus(tabs.selected==App.CHAT);
        web.focus(browserVisible());
        if (ClientPlayNetworking.canSend(Control.TYPE))
            ClientPlayNetworking.send(new Control("view",tabs.selected==null?"0":tabs.selected.preview,""));
    }

    private void strip(GuiGraphicsExtractor g,int mx,int my) {
        for (int i=0;i<tabs.size();i++) {
            App app=tabs.at(i);
            int x=tabs.left(i);
            boolean active=tabs.selected==app;
            boolean hover=mx>=x && mx<x+AppTabs.SLOT && my>=220 && my<240;
            if (active || hover) g.fill(x,221,x+28,240,hover?0xff47578b:0xff394670);
            g.pose().pushMatrix();
            g.pose().translate(x+7f,222f).scale(.65f,.65f).translate(-20f,0f);
            icon(g,app,0);
            g.pose().popMatrix();
            g.fill(x+(active?4:10),237,x+(active?24:18),239,active?0xff83cbff:0xff818fb8);
            if (hover) {
                String title=title(app);
                int w=font.width(title)+12, left=Math.max(2,x+14-w/2);
                g.fill(left,200,left+w,217,0xff12182d);
                g.text(font,title,left+6,205,WHITE,false);
            }
        }
        music.taskbar(g);
    }

    boolean tabClick(double x,double y,boolean middle) {
        if (y<220 || y>=240) return false;
        int index=tabs.hit(x);
        if (index>=0) {
            App app=tabs.at(index);
            if (middle) close(app);
            else open(tabs.selected==app?null:app);
        } else if (!middle && x>=247 && x<374) music.taskbarClick();
        return true;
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
        renderDesktop(g,mx,my);
        strip(g,mx,my);
    }

    private void smallIcon(GuiGraphicsExtractor g,App app,float center,float top,float scale) {
        g.pose().pushMatrix();
        g.pose().translate(center,top).scale(scale,scale).translate(-31,0);
        icon(g,app,0);
        g.pose().popMatrix();
    }

    void launcher(GuiGraphicsExtractor g,int mx,int my) {
        for (App app:App.values()) {
            int y=72+app.ordinal()*14;
            if (mx>=2 && mx<140 && my>=y && my<y+14) g.fill(2,y,140,y+14,BLUE);
            smallIcon(g,app,15,y+1,.52f);
            g.text(font,title(app),30,y+3,WHITE,false);
        }
    }

    void showDesktop() { open(null); }

    void launch(int index) { open(App.values()[index]); }

    private int left() {
        return switch(tabs.selected) {
            case CHAT -> 4;
            case WEB, NOTES -> 62;
            default -> 87;
        };
    }

    private int right() { return tabs.selected==App.CHAT?420:tabs.selected==App.WEB || tabs.selected==App.NOTES?418:338; }

    private void renderDesktop(GuiGraphicsExtractor g,int mx,int my) {
        if (prefs.shortcuts && tabs.selected!=App.CHAT) for (App app:App.values()) {
            int y=FIRST+app.ordinal()*ROW;
            if (mx>=3 && mx<60 && my>=y && my<y+ROW)
                g.fill(3,y,60,y+ROW-1,0x663d64b4);
            smallIcon(g,app,31,y+1,.69f);
            String label=title(app);
            g.pose().pushMatrix();
            g.pose().translate(31,y+19).scale(.84f,.84f);
            g.text(font,label,-font.width(label)/2,0,WHITE);
            g.pose().popMatrix();
        }
        if (tabs.selected==null) return;
        int l=left(),r=right();
        g.fill(l+2,7,r+2,218,0x44030a19);
        g.fill(l,4,r,216,0xff121624);
        smallIcon(g,tabs.selected,l+12,7,.52f);
        g.text(font,title(tabs.selected),l+24,9,WHITE,false);
        if (my>=4 && my<21 && mx>=r-40 && mx<r)
            g.fill(mx<r-20?r-40:r-20,4,mx<r-20?r-20:r,21,mx<r-20?0xff384466:0xffbd405a);
        g.fill(r-34,14,r-26,15,0xffbac3dd);
        g.text(font,"x",r-13,8,WHITE,false);
        if (tabs.selected==App.CHAT) {
            panel.render(g,mx,my);
            return;
        }
        g.fill(l+2,21,r-2,214,tabs.selected==App.MUSIC?0xff10181c:tabs.selected==App.MINE?0xff101829:0xffe9ecf3);
        int shift=l-62;
        g.pose().pushMatrix();
        g.pose().translate(shift,0);
        switch(tabs.selected) {
            case MUSIC -> music.render(g,mx-shift,my);
            case WEB -> web.render(g,mx,my);
            case NOTES -> paper(g);
            case MINE -> mine.render(g,mx-shift,my);
            case CALC -> keypad(g,mx-shift,my);
        }
        g.pose().popMatrix();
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
        g.fill(64,21,416,190,0xfffffce8);
        List<Row> rows=new ArrayList<>();
        for (String line:(notes.text+cursor()).split("\n",-1)) wrap(rows,line,INK,333);
        noteScroll=Math.clamp(noteScroll,0,Math.max(0,rows.size()-14));
        int end=rows.size()-noteScroll;
        int y=32;
        for (int i=Math.max(0,end-14);i<end;i++,y+=11) {
            g.fill(69,y+9,410,y+10,0xffe4e0cd);
            g.text(font,rows.get(i).text(),72,y,INK,false);
        }
        String status=notes.failed ? "error" : notes.dirty ? "saving" : "local";
        g.text(font,tr(status),70,196,notes.failed ? 0xffb22723 : INK,false);
        g.text(font,notes.text.length()+"/1024",353,196,INK,false);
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
        if (tabClick(x,y,false)) return;
        if (tabs.selected!=null && y>=4 && y<21 && x>=right()-40 && x<right()) {
            if (x>=right()-20) close(tabs.selected);
            else open(null);
        }
        else if (tabs.selected==App.CHAT) panel.click(x,y);
        else if (prefs.shortcuts && x>=3 && x<60 && y>=FIRST && y<FIRST+App.values().length*ROW)
            open(App.values()[(int)(y-FIRST)/ROW]);
        else if (tabs.selected==null || x<left() || x>=right() || y<21 || y>=216) return;
        else if (tabs.selected==App.MUSIC) music.click(x-left()+62,y);
        else if (tabs.selected==App.WEB) web.click(x,y);
        else if (tabs.selected==App.MINE) mine.click(x-left()+62,y);
        else if (tabs.selected==App.CALC && x>=97 && x<329 && y>=66 && y<206) {
            x-=25;
            String keys=Calculator.KEYS[(int)(y-66)/28];
            int w=232/keys.length();
            if ((x-72)%w<w-3 && (y-66)%28<25) calc.press(keys.charAt((int)(x-72)/w));
        }
    }

    boolean scroll(double x,double y,double delta) {
        if (tabs.hit(x)>=0 && y>=220 && y<240 && delta!=0) {
            open(tabs.cycle(delta>0?-1:1));
            return true;
        }
        if (tabs.selected==App.MUSIC) return music.scroll(delta);
        if (tabs.selected==App.WEB) return web.scroll(x,y,delta);
        int lines=(int)Math.signum(delta)*3;
        if (tabs.selected==App.NOTES) noteScroll+=lines;
        else if (tabs.selected==App.CHAT) panel.scroll(x,lines/3);
        else return false;
        return true;
    }

    boolean type(String input) {
        if (tabs.selected==null) return false;
        if (tabs.selected==App.WEB) return web.type(input);
        if (tabs.selected==App.MINE || tabs.selected==App.MUSIC) return false;
        if (tabs.selected==App.CALC) {
            if (input.length()==1) calc.press(input.replace('*','×').replace('/','÷').replace(',','.').charAt(0));
            return true;
        }
        boolean chat=tabs.selected==App.CHAT;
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
        if (tabs.selected==App.CHAT) panel.text(value);
        else {
            noteScroll=0;
            notes.edit(value);
            saveDelay=15;
        }
    }

    boolean key(KeyEvent e) {
        if ((e.modifiers()&2)!=0) {
            if (e.key()==258 && tabs.size()>0) { open(tabs.cycle((e.modifiers()&1)==0?1:-1)); return true; }
            if (e.key()==87 && tabs.selected!=null) { close(tabs.selected); return true; }
            if (e.key()==84) { open(null); return true; }
        }
        if (tabs.selected==null) return false;
        if (tabs.selected==App.WEB && web.key(e)) return true;
        int k=e.key();
        if (k==258 && tabs.selected==App.CHAT && panel.nextField()) return true;
        if (k==256) { if (tabs.selected!=App.CHAT || !panel.cancel()) open(null); return true; }
        if (tabs.selected==App.MINE || tabs.selected==App.WEB || tabs.selected==App.MUSIC) return false;
        if (k==257 || k==335) {
            if (tabs.selected==App.CHAT) panel.send();
            else if (tabs.selected==App.CALC) calc.press('=');
            else type("\n");
            return true;
        }
        String value=tabs.selected==App.CHAT ? panel.text() : tabs.selected==App.NOTES ? notes.text : calc.display();
        if (k==259) {
            if (tabs.selected==App.CALC) calc.press('<');
            else if (!value.isEmpty()) update(value.substring(0,value.offsetByCodePoints(value.length(),-1)));
            return true;
        }
        if (e.isPaste() && tabs.selected!=App.CALC) return type(mc.keyboardHandler.getClipboard());
        if (e.isCopy()) { mc.keyboardHandler.setClipboard(value); return true; }
        return false;
    }
}
