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

final class Apps {
    private static final int WHITE=0xffffffff, BLUE=0xff2052c8, INK=0xff183659, VIOLET=0xff5865ed;
    private enum App { CHAT, NOTES, CALC }
    private final Minecraft mc;
    private final Font font;
    private final int station;
    private final Calculator calc=new Calculator();
    private final Notes notes=new Notes();
    private final List<Minecord.Message> messages=new ArrayList<>();
    private App current;
    private String draft="";
    private boolean joined, unread;
    private int ticks, scroll, noteScroll, cooldown, saveDelay;

    Apps(Minecraft mc, BlockPos pos) {
        this.mc=mc;
        font=mc.font;
        station=Minecord.station(pos);
    }

    private static String tr(String key) {
        return Component.translatable("gui.pixelpc."+key).getString();
    }

    private boolean available() {
        var abilities=mc.computeChatAbilities();
        return abilities.canSendMessages() && abilities.canReceivePlayerMessages()
            && ClientPlayNetworking.canSend(Minecord.Request.TYPE);
    }

    void tick() {
        ticks++;
        if (cooldown>0) cooldown--;
        if (saveDelay>0 && --saveDelay==0) notes.save();
    }

    void removed() {
        notes.save();
        if (mc.getConnection()!=null && ClientPlayNetworking.canSend(Minecord.Request.TYPE))
            ClientPlayNetworking.send(new Minecord.Request(true,""));
    }

    void receive(Minecord.Message line) {
        if (!joined || !available() || mc.isBlocked(line.sender())) return;
        if (messages.size()==Minecord.HISTORY) messages.removeFirst();
        messages.add(line);
        unread=current!=App.CHAT;
    }

    private void open(App app) {
        notes.save();
        current=app;
        if (app==App.NOTES) notes.load();
        if (app==App.CHAT) {
            unread=false;
            if (!joined && available()) {
                joined=true;
                ClientPlayNetworking.send(new Minecord.Request(false,""));
            }
        }
    }

    private void send() {
        String text=Minecord.clean(draft);
        if (!joined || !available() || cooldown>0 || text.isEmpty()) return;
        ClientPlayNetworking.send(new Minecord.Request(false,text));
        draft="";
        scroll=0;
        cooldown=10;
    }

    private String title(App app) {
        return switch(app) {
            case CHAT -> "Minecord";
            case NOTES -> tr("notes");
            case CALC -> tr("calc");
        };
    }

    void render(GuiGraphicsExtractor g,int mx,int my) {
        for (App app:App.values()) {
            int y=10+app.ordinal()*46;
            if (mx>=1 && mx<62 && my>=y && my<y+40 || current==app)
                g.fill(1,y,62,y+40,0x662755b7);
            icon(g,app,y+3);
            String label=title(app);
            g.text(font,label,31-font.width(label)/2,y+28,WHITE);
        }
        if (current==null) return;
        g.fill(64,9,315,215,0x55000000);
        g.fill(62,7,313,213,BLUE);
        g.fill(63,8,312,10,0xff75afff);
        g.text(font,title(current),69,13,WHITE);
        g.fill(295,10,310,23,0xffdb442b);
        g.text(font,"x",300,12,WHITE);
        g.fill(64,25,311,211,0xffebebdf);
        switch(current) {
            case CHAT -> chat(g);
            case NOTES -> paper(g);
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
                if (unread) g.fill(37,y,43,y+6,0xffff4433);
            }
            case NOTES -> {
                g.fill(22,y,40,y+21,0xffffed9c);
                g.fill(22,y,40,y+4,0xffed9d32);
                for (int h=7;h<19;h+=4) g.fill(25,y+h,37,y+h+1,0xffa49364);
            }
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

    private void chat(GuiGraphicsExtractor g) {
        g.fill(64,25,311,211,0xff252630);
        g.fill(64,25,311,46,0xff373846);
        g.text(font,"# "+tr("general"),72,32,WHITE,false);
        g.text(font,"PC-"+station,258,32,0xff89e9b5,false);
        if (!available()) {
            g.text(font,tr("offline"),72,58,WHITE,false);
            return;
        }
        if (messages.isEmpty()) g.text(font,tr("empty"),72,58,0xffb3b9d4,false);
        List<Row> rows=new ArrayList<>();
        for (var line:messages) {
            rows.add(new Row(line.name()+"   /   PC-"+line.station(),0xffa6afff));
            wrap(rows,line.text(),0xfff2f3fa,223);
        }
        scroll=Math.clamp(scroll,0,Math.max(0,rows.size()-13));
        int end=rows.size()-scroll;
        int y=52;
        for (int i=Math.max(0,end-13);i<end;i++,y+=10) {
            var row=rows.get(i);
            g.text(font,row.text(),72,y,row.color(),false);
        }
        if (scroll>0) g.fill(306,49,308,63,VIOLET);
        g.fill(69,186,264,206,0xff404250);
        g.text(font,font.plainSubstrByWidth(draft,177,true)+cursor(),74,192,WHITE,false);
        g.fill(266,186,306,206,cooldown>0 ? 0xff43465b : VIOLET);
        g.text(font,"Enter",272,192,WHITE,false);
    }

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
        if (x>=1 && x<62 && y>=10 && y<148 && (y-10)%46<40) open(App.values()[(int)(y-10)/46]);
        else if (x>=295 && x<310 && y>=10 && y<23) open(null);
        else if (current==App.CHAT && x>=266 && x<306 && y>=186 && y<206) send();
        else if (current==App.CALC && x>=72 && x<304 && y>=66 && y<206) {
            String keys=Calculator.KEYS[(int)(y-66)/28];
            int w=232/keys.length();
            if ((x-72)%w<w-3 && (y-66)%28<25) calc.press(keys.charAt((int)(x-72)/w));
        }
    }

    boolean scroll(double delta) {
        int lines=(int)Math.signum(delta)*3;
        if (current==App.NOTES) noteScroll+=lines;
        else if (current==App.CHAT) scroll+=lines;
        else return false;
        return true;
    }

    boolean type(String input) {
        if (current==null) return false;
        if (current==App.CALC) {
            if (input.length()==1) calc.press(input.replace('*','×').replace('/','÷').replace(',','.').charAt(0));
            return true;
        }
        boolean chat=current==App.CHAT;
        String text=chat ? draft : notes.text;
        int limit=chat ? Minecord.LIMIT : Notes.LIMIT;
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
        if (current==App.CHAT) draft=value;
        else {
            noteScroll=0;
            notes.edit(value);
            saveDelay=15;
        }
    }

    boolean key(KeyEvent e) {
        if (current==null) return false;
        int k=e.key();
        if (k==256) { open(null); return true; }
        if (k==257 || k==335) {
            if (current==App.CHAT) send();
            else if (current==App.CALC) calc.press('=');
            else type("\n");
            return true;
        }
        String value=current==App.CHAT ? draft : current==App.NOTES ? notes.text : calc.display();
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
