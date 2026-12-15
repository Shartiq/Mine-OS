package pixelpc.client.apps.mineium;

import java.util.ArrayDeque;
import java.util.Locale;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.io.IOException;
import java.util.ArrayList;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.renderer.RenderPipelines;
import de.keksuccino.rinku.Rinku;
import de.keksuccino.rinku.RinkuBrowser;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

final class Mineium {
    private static final int INK=0xff1b3051, BLUE=0xff4158cc, WHITE=0xffffffff;
    private static final String[] PAGES={"home","setup","discs","music","mine","bimine"};
    final BiminePage exchange;
    private boolean bimine() { return page==5 && tab==null && !bookmarks; }
    private static final int[] COLORS={BLUE,0xff4193ed,0xff8c68db,0xff178965,0xffbd6a30};
    private final Minecraft mc;
    private final ArrayDeque<Integer> history=new ArrayDeque<>();
    private int page, ticks;
    private boolean editing;
    private String input="";

    private final Path favorites=FabricLoader.getInstance().getConfigDir().resolve("mineium.txt");
    private final ArrayList<String> links=new ArrayList<>();
    private Tab tab;
    private String status="URL / Search   •   Alt+L";
    private boolean bookmarks;

    Mineium(Minecraft mc) {
        this.mc=mc;
        exchange=new BiminePage(mc.font);
        if (Files.isRegularFile(favorites)) try (var lines=Files.lines(favorites)) {
            lines.filter(Mineium::http).limit(10).forEach(links::add);
        } catch (IOException ignored) {}
    }

    // Keep the optional Chromium classes out of the desktop's class loading path.
    private static final class Tab {
        final RinkuBrowser browser;
        Boolean muted;
        void syncMute() {
            boolean value=pixelpc.client.DesktopAudio.muted();
            if (muted!=null && muted==value || !browser.isTextureReady()) return;
            try {
                browser.setAudioMuted(value);
                muted=value;
            } catch (RuntimeException | LinkageError unsupported) { muted=value; }
        }
        Tab(String url) { browser=Rinku.createBrowser(url,false,1408,644); }
    }

    static boolean http(String s) {
        if (s==null) return false;
        try {
            URI uri=URI.create(s);
            return s.length()<=2048 && uri.getHost()!=null && uri.getUserInfo()==null
                && ("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()));
        } catch (IllegalArgumentException e) { return false; }
    }

    static String resolve(String text) {
        String q=text.strip();
        if (http(q)) return q;
        if (q.contains(".") && http("https://"+q)) return "https://"+q;
        return "https://www.google.com/search?q="+URLEncoder.encode(q,StandardCharsets.UTF_8);
    }

    void focus(boolean visible) {
        if (!visible) exchange.leave();
        if (tab!=null) tab.browser.setFocus(visible && !editing && !bookmarks);
    }

    void close() {
        exchange.leave();
        if (tab!=null) tab.browser.close();
        tab=null;
        editing=bookmarks=false;
    }

    private void saveLink() {
        String url=tab.browser.getURL();
        if (!http(url)) return;
        if (!links.remove(url)) links.addFirst(url);
        if (links.size()>10) links.removeLast();
        try { Files.write(favorites,links); }
        catch (IOException e) { status="Bookmark save failed"; }
    }

    private void browse(String url) {
        editing=bookmarks=false;
        if (!FabricLoader.getInstance().isModLoaded("rinku")) { status="Install Rinku 3.0.4"; return; }
        try {
            if (!Rinku.isInitialized()) { status="Rinku / Chromium unavailable"; return; }
            if (tab==null) tab=new Tab(url);
            else tab.browser.loadURL(url);
            tab.browser.setFocus(true);
        } catch (RuntimeException | LinkageError ex) { status="Chromium startup failed"; }
    }

    private static int px(double x) { return (int)((x-64)*4); }
    private static int py(double y) { return (int)((y-53)*4); }
    private boolean inside(double x,double y) {
        return tab!=null && !bookmarks && x>=64 && x<416 && y>=53 && y<214;
    }
    void move(double x,double y) {
        if (inside(x,y)) tab.browser.sendMouseMove(px(x),py(y));
    }
    boolean press(double x,double y,int button) {
        if (!inside(x,y) || button>2) return false;
        tab.browser.setFocus(true);
        tab.browser.sendMousePress(px(x),py(y),button);
        return true;
    }
    void release(double x,double y,int button) {
        if (tab!=null && button<=2) tab.browser.sendMouseRelease(px(x),py(y),button);
    }
    boolean scroll(double x,double y,double delta) {
        if (bimine() && y>=53) return exchange.scroll(delta);
        if (!inside(x,y)) return false;
        tab.browser.sendMouseWheel(px(x),py(y),delta,0);
        return true;
    }
    boolean keyUp(KeyEvent e) {
        if (tab==null || editing || bookmarks) return false;
        tab.browser.sendKeyRelease(e.key(),e.scancode(),e.modifiers());
        return true;
    }

    void tick(boolean visible) { exchange.tick(visible && bimine()); ticks++; if (tab!=null) tab.syncMute(); }
    private String tr(String key) { return Component.translatable("gui.pixelpc.web."+key).getString(); }

    private void visit(int next) {
        exchange.leave();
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
                close();
                visit(i);
                return;
            }
        }
        if (!address.isEmpty()) browse(resolve(input));
    }
    boolean type(String text) {
        if (!editing) {
            if (bimine()) return exchange.type(text);
            if (tab==null || bookmarks) return false;
            for (char c:text.toCharArray()) tab.browser.sendKeyTyped(c,0);
            return true;
        }
        text.codePoints().filter(c->!Character.isISOControl(c) && c!='§')
            .limit(2048-input.length()).forEach(c->{ if (input.length()+Character.charCount(c)<=2048) input+=Character.toString(c); });
        return true;
    }
    boolean key(KeyEvent e) {
        if (e.key()==76 && (e.modifiers()&4)!=0) { input=""; editing=true; return true; }
        if (e.key()==256 && bookmarks) { bookmarks=false; return true; }
        if (!editing) {
            if (bimine()) return exchange.key(e.key());
            if (tab==null || bookmarks || e.key()==256) return false;
            if (e.key()==294) tab.browser.reload();
            else tab.browser.sendKeyPress(e.key(),e.scancode(),e.modifiers());
            return true;
        }
        if (e.key()==256) editing=false;
        else if (e.key()==257 || e.key()==335) navigate();
        else if (e.key()==259 && !input.isEmpty()) input=input.substring(0,input.offsetByCodePoints(input.length(),-1));
        else if (e.isPaste()) type(mc.keyboardHandler.getClipboard());
        return true;
    }

    void click(double x,double y) {
        if (y<53) exchange.leave();
        if (y>=30 && y<48 && x>=334 && x<413) {
            if (x>=387) bookmarks=!bookmarks;
            else if (tab!=null) {
                if (x>=367) saveLink();
                else if (x>=351) tab.browser.reload();
                else tab.browser.goForward();
            }
            return;
        }
        if (y>=30 && y<48 && x>=109 && x<310) {
            if (!editing) input="";
            editing=true;
            return;
        }
        if (y>=30 && y<48 && x>=311 && x<333 && editing) { navigate(); return; }
        editing=false;
        if (y>=30 && y<48) {
            if (x>=88 && x<108) { close(); visit(0); return; }
            if (tab!=null && x>=68 && x<87) {
                if (tab.browser.canGoBack()) tab.browser.goBack(); else close();
                return;
            }
            if (x>=68 && x<87 && !history.isEmpty()) page=history.removeLast();
        }
        if (bookmarks) {
            int index=(int)(y-70)/14;
            if (x>=70 && x<414 && y>=70 && index<links.size()) browse(links.get(index));
            return;
        }
        if (tab!=null) { press(x,y,0); return; }
        if (bimine() && y>=53) { exchange.click((int)x,(int)y); return; }
        if (page==0 && x>=78 && x<402 && y>=185 && y<211) { visit(5); return; }
        if (page==0 && y>=113 && y<181 && (y-113)%36<32 && x>=78 && x<402 && (x-78)%164<160)
            visit(1+(int)(x-78)/164+2*((int)(y-113)/36));
    }

    void render(GuiGraphicsExtractor g,int mx,int my) {
        var f=mc.font;
        g.fill(64,21,416,214,0xffedf2fc);
        g.fill(64,21,416,53,0xffd6dff4);
        g.text(f,"<",74,35,tab==null && history.isEmpty()?0xff8495b3:INK,false);
        g.fill(93,37,102,44,BLUE);
        for(int i=0;i<5;i++) g.fill(97-i,32+i,98+i,33+i,BLUE);
        g.fill(109,30,310,48,WHITE);
        String value=editing?input+(ticks%20<10?"_":""):tab!=null?java.util.Objects.toString(tab.browser.getURL(),""):"mine://"+PAGES[page];
        g.text(f,f.plainSubstrByWidth(value,191,editing),114,35,INK,false);
        g.fill(311,30,333,48,BLUE);
        g.text(f,">",319,35,WHITE,false);
        g.text(f,">",339,35,INK,false);
        g.text(f,"R",356,35,INK,false);
        g.text(f,"★",371,35,tab!=null && links.contains(value)?0xffc47800:INK,false);
        g.text(f,"List",389,35,INK,false);
        if (bookmarks) {
            g.text(f,"Bookmarks  /  ★",74,57,BLUE,false);
            for (int i=0;i<links.size();i++)
                g.text(f,f.plainSubstrByWidth(links.get(i),330),74,72+i*14,INK,false);
            return;
        }
        if (tab!=null) {
            if (tab.browser.isTextureReady() && tab.browser.getTextureIdentifier()!=null)
                g.blit(RenderPipelines.GUI_TEXTURED,tab.browser.getTextureIdentifier(),64,53,0f,0f,352,161,352,161);
            else g.text(f,"Chromium...",207,124,BLUE,false);
            return;
        }
        if (bimine()) { exchange.render(g,mx,my); return; }
        if (page==0) {
            g.text(f,"Mineium",240-f.width("Mineium")/2,75,BLUE,false);
            String title=tr("home");
            g.text(f,title,240-f.width(title)/2,91,INK,false);
            for(int i=0;i<4;i++) {
                int x=78+i%2*164,y=113+i/2*36;
                g.fill(x,y,x+160,y+32,mx>=x && mx<x+160 && my>=y && my<y+32?0xffdce4ff:WHITE);
                g.fill(x,y,x+3,y+32,COLORS[i+1]);
                g.text(f,f.plainSubstrByWidth(tr(PAGES[i+1]),144),x+8,y+6,INK,false);
                g.text(f,"mine://"+PAGES[i+1],x+8,y+18,0xff597498,false);
            }
        } else {
            String name=page<0?"missing":PAGES[page];
            g.text(f,tr(name),78,72,BLUE,false);
            int y=95;
            for(var line:f.split(Component.literal(tr(name+".body")),320)) {
                if (y>177) break;
                g.text(f,line,78,y,INK,false);
                y+=12;
            }
        }
        if (page==0) {
            g.fill(78,185,402,211,0xff171b24);
            g.text(f,"BIMINE",86,194,0xffffcb42,false);
            g.text(f,"mine://bimine",158,194,WHITE,false);
            g.text(f,">",384,194,0xffffcb42,false);
        } else g.text(f,status,78,193,0xff516888,false);
    }
}
