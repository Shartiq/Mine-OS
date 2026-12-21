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
    private static final int DIME=5, MAIL=6, BIMINE=7, MAPS=8;
    private static final String[] PAGES={"home","setup","discs","music","mine","dime","minemail","bimine","minemaps"};
    private final pixelpc.client.apps.dime.DimeSite dime;
    final Services services=new Services();
    private final MineMaps maps=new MineMaps();
    java.util.function.Consumer<String> launch=service->{};
    private boolean manage;
    private final MailSite mail;
    final MailProfileEditor profile;
    final MailNewsView news;
    private boolean nativeSite() { return tab==null && !bookmarks && (page==DIME || page==MAIL); }
    private static double localX(double x) { return 4+(x-64)*416/352; }
    private static double localY(double y) { return 21+(y-53)*195/161; }
    void receive(pixelpc.Control cmd) {
        if (cmd.action().equals("dime")) dime.receive(cmd);
        else {
            boolean created=mail.receive(cmd);
            if (manage && page==MAIL && mail.hasAddress()) profile.edit();
            manage=false;
            if (created && nativeSite() && page==MAIL
                    && !history.isEmpty() && history.getLast()==BIMINE) {
                page=history.removeLast();
                showSite();
            }
            if (nativeSite() && page==DIME) dime.registration(mail.registered());
        }
    }
    private void showSite() {
        if (page==DIME) { dime.open(); mail.refresh(false); }
        if (page==MAIL) mail.refresh(true);
    }
    final BiminePage exchange;
    private boolean bimine() { return page==BIMINE && tab==null && !bookmarks; }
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
    private int pressed,textureWait;
    private String lastUrl="",problem="";
    private boolean badBookmarks;
    java.util.function.Consumer<String> notice=s->{};
    void notices(java.util.function.Consumer<String> send) {
        notice=send;
        if (badBookmarks) notice.accept(tr("badBookmarks"));
    }

    Mineium(pixelpc.client.DesktopApp.Context ctx) {
        this.mc=ctx.mc();
        phone=ctx.phone()!=null;
        dime=new pixelpc.client.apps.dime.DimeSite(ctx);
        profile=new MailProfileEditor(ctx);
        news=new MailNewsView(ctx);
        mail=new MailSite(ctx,()->visit(MAIL),()->visit(DIME),profile,news);
        exchange=new BiminePage(mc.font,mail::hasAddress,()->visit(MAIL));
        if (Files.isRegularFile(favorites)) try (var lines=Files.lines(favorites)) {
            lines.filter(Mineium::http).limit(10).forEach(links::add);
        } catch (IOException | java.io.UncheckedIOException | SecurityException bad) {
            links.clear();
            badBookmarks=true;
        }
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
        Tab(String url,boolean phone) { browser=Rinku.createBrowser(url,false,phone?384:1408,phone?404:644); }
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
        dime.focus(visible);
        if (!visible) { exchange.leave(); services.close(); }
        if (tab!=null) browserAction(()->tab.browser.setFocus(visible && !editing && !bookmarks));
    }

    void close() {
        dime.focus(false);
        services.close();
        manage=false;
        mail.clearInput();
        exchange.leave();
        problem=lastUrl="";
        detachBrowser();
        editing=bookmarks=false;
    }

    private void detachBrowser() {
        var old=tab;
        tab=null;
        pressed=textureWait=0;
        if (old!=null) {
            try { old.browser.close(); }
            catch (RuntimeException | LinkageError ignored) { /* Already unavailable. */ }
        }
    }
    private void unavailable(String key) {
        detachBrowser();
        problem=key;
        editing=bookmarks=false;
        services.close();
        exchange.leave();
        dime.focus(false);
        page=0;
    }
    private void browserAction(Runnable action) {
        try { action.run(); }
        catch (RuntimeException | LinkageError broken) { unavailable("browserDown"); }
    }
    private void saveLink() {
        if (badBookmarks) { notice.accept(tr("badBookmarks")); return; }
        String url=tab.browser.getURL();
        if (!http(url)) return;
        if (!links.remove(url)) links.addFirst(url);
        if (links.size()>10) links.removeLast();
        try { Files.write(favorites,links); }
        catch (IOException | SecurityException e) { notice.accept(tr("badBookmarks")); }
    }

    private void browse(String url) {
        editing=bookmarks=false;
        lastUrl=url;
        textureWait=0;
        problem="";
        if (!FabricLoader.getInstance().isModLoaded("rinku")) { unavailable("noRinku"); return; }
        try {
            if (!Rinku.isInitialized()) { unavailable("browserDown"); return; }
            if (tab==null) tab=new Tab(url,phone);
            else tab.browser.loadURL(url);
            tab.browser.setFocus(true);
        } catch (RuntimeException | LinkageError ex) { unavailable("browserDown"); }
    }

    private int px(double x) { return (int)((x-64)*(phone?2:4)); }
    private int py(double y) { return (int)((y-53)*(phone?2:4)); }
    private boolean inside(double x,double y) {
        return !services.open() && tab!=null && !bookmarks && x>=64 && x<(phone?256:416) && y>=53 && y<(phone?255:214);
    }
    void move(double x,double y) {
        if (inside(x,y)) browserAction(()->tab.browser.sendMouseMove(px(x),py(y)));
    }
    boolean press(double x,double y,int button) {
        if (!inside(x,y) || button>2) return false;
        if (phone) editing=false;
        browserAction(()->{
            tab.browser.setFocus(true);
            pressed|=1<<button;
            tab.browser.sendMousePress(px(x),py(y),button);
        });
        return true;
    }
    void release(double x,double y,int button) {
        if (tab!=null && button>=0 && button<=2 && (pressed&(1<<button))!=0) {
            pressed&=~(1<<button);
            browserAction(()->tab.browser.sendMouseRelease(px(x),py(y),button));
        }
    }
    boolean scroll(double x,double y,double delta) {
        if (services.open()) { services.scroll(delta); return true; }
        if (tab==null && !bookmarks && page==MAPS && y>=53) {
            maps.zoom(-(int)Math.signum(delta));
            return true;
        }
        if (nativeSite() && page==DIME && !mail.auth && y>=53)
            return dime.scroll(localX(x),localY(y),delta);
        if (bimine() && y>=53) return exchange.scroll(delta);
        if (!inside(x,y)) return false;
        browserAction(()->tab.browser.sendMouseWheel(px(x),py(y),delta,0));
        return true;
    }
    boolean keyUp(KeyEvent e) {
        if (services.open()) return true;
        if (tab==null || editing || bookmarks) return false;
        browserAction(()->tab.browser.sendKeyRelease(e.key(),e.scancode(),e.modifiers()));
        return true;
    }

    private boolean wasVisible;
    void tick(boolean visible) {
        if (visible && !wasVisible && !nativeSite()) mail.refresh(false);
        wasVisible=visible;
        exchange.tick(visible && bimine());
        ticks++;
        mail.tick();
        dime.tick(visible && nativeSite() && page==DIME && !mail.auth);
        if (tab!=null) browserAction(()->{
            tab.syncMute();
            if (tab.browser.isTextureReady() && tab.browser.getTextureIdentifier()!=null) textureWait=0;
            else if (visible && ++textureWait>=400) unavailable("browserDown");
        });
    }
    private String tr(String key) { return Component.translatable("gui.pixelpc.web."+key).getString(); }

    private void visit(int next) {
        problem="";
        if (next!=MAIL) profile.close();
        exchange.leave();
        if (next!=page) {
            if (history.size()==32) history.removeFirst();
            history.addLast(page);
            page=next;
        }
        editing=false;
        showSite();
    }
    private final boolean phone;
    private int linkOffset;
    boolean mobileBack() {
        if (editing) { editing=false; focus(true); return true; }
        if (bookmarks) { bookmarks=false; return true; }
        if (tab!=null) {
            browserAction(()->{ if (tab.browser.canGoBack()) tab.browser.goBack(); else { close(); visit(0); } });
            return true;
        }
        if (page!=0 || !problem.isEmpty()) { close(); visit(0); return true; }
        return false;
    }

    private void searchMobile() {
        if (tab!=null) browserAction(()->tab.browser.setFocus(false));
        editing=true;
        input="";
    }

    boolean mobile(pixelpc.client.MobileUI ui) {
        if (services.open() || tab==null && page!=0 && !bookmarks) return false;
        int white=0xfff0f3ff, blue=0xff243553, grey=0xff303135;
        var g=ui.g;
        g.fill(0,0,192,252,0xff18191c);
        if (bookmarks) {
            ui.center(pixelpc.client.MobileUI.tr("saved"),96,10,170,1.3f,white);
            linkOffset=Math.clamp(linkOffset,0,Math.max(0,links.size()-7));
            ui.wheel=delta->linkOffset-=(int)Math.signum(delta);
            for (int i=0;i<7 && i+linkOffset<links.size();i++) {
                String url=links.get(i+linkOffset);
                int y=32+i*27;
                ui.card(6,y,180,24,grey);
                ui.text(url,12,y+8,168,white);
                ui.hit(6,y,180,24,()->browse(url));
            }
        } else if (tab!=null) {
            ui.browser=true;
            browserAction(()->{
                if (tab.browser.isTextureReady() && tab.browser.getTextureIdentifier()!=null)
                    g.blit(RenderPipelines.GUI_TEXTURED,tab.browser.getTextureIdentifier(),0,24,0f,0f,192,202,192,202);
                else ui.center("...",96,116,100,1,white);
                ui.text(editing?input+"_":java.util.Objects.toString(tab.browser.getURL(),""),7,8,145,white);
            });
            ui.hit(0,0,152,24,this::searchMobile);
            ui.button(154,2,35,20,editing?">":"+",blue,()->{
                if (editing) navigate(); else if (tab!=null) browserAction(this::saveLink);
            });
        } else {
            ui.center("Mineium",96,24,165,2.4f,white);
            ui.card(7,61,178,34,blue);
            String prompt=editing?input+"_":pixelpc.client.MobileUI.tr("search");
            ui.text(mc.font.plainSubstrByWidth(prompt,134,true),15,74,134,white);
            ui.hit(7,61,144,34,this::searchMobile);
            ui.button(152,66,27,24,">",0xff395582,()->{if (editing) navigate(); else searchMobile();});
            ui.button(7,103,87,23,"MineMail",blue,()->service(0));
            ui.button(98,103,87,23,"MineMaps",blue,()->service(3));
            ui.card(7,135,178,45,grey);
            String[] labels={"Files","Bank","Notes","Chat"};
            int[] ids={1,6,10,8};
            for (int i=0;i<4;i++) {
                int id=ids[i],x=10+43*i;
                ui.button(x+9,139,23,22,labels[i].substring(0,1),0xff435779,()->service(id));
                ui.center(labels[i],x+20,165,39,.85f,white);
                ui.hit(x,139,41,38,()->service(id));
            }
            if (!problem.isEmpty()) {
                ui.text(tr(problem),9,188,175,0xffffac94);
                ui.button(8,201,176,20,pixelpc.client.MobileUI.tr("retry"),blue,()->browse(lastUrl));
            } else {
                ui.card(7,188,178,33,grey);
                pixelpc.client.MobileUI.picture(g,3,140,191,41,27);
                ui.text(pixelpc.client.MobileUI.tr("saved"),14,194,122,white);
                ui.text(links.isEmpty()?"Mine-OS":links.getFirst(),14,207,122,0xff9db7d9);
                ui.hit(7,188,178,33,()->bookmarks=true);
            }
        }
        ui.button(4,229,40,20,"<",grey,this::mobileBack);
        ui.button(48,229,48,20,pixelpc.client.MobileUI.tr("home"),grey,()->{close();visit(0);});
        ui.button(100,229,88,20,pixelpc.client.MobileUI.tr("saved"),blue,()->{editing=false;bookmarks=!bookmarks;});
        return true;
    }

    private void navigate() {
        String address=input.strip().toLowerCase(Locale.ROOT);
        if (address.startsWith("mine://")) address=address.substring(7);
        if (address.endsWith("/")) address=address.substring(0,address.length()-1);
        if (address.equals("dime casino") || address.equals("dime.casino")) address="dime";
        if (address.equals("minedisk")) { editing=false; launch.accept("files"); return; }
        if (address.equals("maps") || address.equals("minemap")) address="minemaps";
        if (address.equals("mail")) address="minemail";
        if (address.endsWith("@minemail")) address="minemail";
        for(int i=0;i<PAGES.length;i++) {
            if (address.equals(PAGES[i]) || address.equals(tr(PAGES[i]).toLowerCase(Locale.ROOT))) {
                close();
                visit(i);
                return;
            }
        }
        if (input.strip().toLowerCase(Locale.ROOT).startsWith("mine://")) { status=tr("missing"); editing=false; return; }
        if (!address.isEmpty()) browse(resolve(input));
    }
    boolean type(String text) {
        if (services.open()) return true;
        if (!editing) {
            if (nativeSite()) return page==MAIL || mail.auth?mail.type(text,page==MAIL):dime.type(text);
            if (bimine()) return exchange.type(text);
            if (tab==null || bookmarks) return false;
            browserAction(()->{ for (char c:text.toCharArray()) tab.browser.sendKeyTyped(c,0); });
            return true;
        }
        text.codePoints().filter(c->!Character.isISOControl(c) && c!='§')
            .limit(2048-input.length()).forEach(c->{ if (input.length()+Character.charCount(c)<=2048) input+=Character.toString(c); });
        return true;
    }
    boolean key(KeyEvent e) {
        if (services.open()) {
            if (e.key()==256) services.close();
            else if (e.key()==264 || e.key()==265) services.scroll(e.key()==264?-1:1);
            return true;
        }
        if (!problem.isEmpty() && !editing && !bookmarks) {
            if (e.key()==294) { browse(lastUrl); return true; }
            if (e.key()==256) { close(); visit(0); return true; }
        }
        if (e.key()==76 && (e.modifiers()&4)!=0) { input=""; editing=true; return true; }
        if (e.key()==256 && bookmarks) { bookmarks=false; return true; }
        if (!editing) {
            if (nativeSite()) {
                if (e.key()==294) { mail.refresh(page==MAIL); return true; }
                if (page==MAIL || mail.auth) return mail.key(e,page==MAIL);
                return dime.key(e);
            }
            if (bimine()) return exchange.key(e.key());
            if (tab==null || bookmarks || e.key()==256) return false;
            if (e.key()==294) browserAction(()->tab.browser.reload());
            else browserAction(()->tab.browser.sendKeyPress(e.key(),e.scancode(),e.modifiers()));
            return true;
        }
        if (e.key()==256) editing=false;
        else if (e.key()==257 || e.key()==335) navigate();
        else if (e.key()==259 && !input.isEmpty()) input=input.substring(0,input.offsetByCodePoints(input.length(),-1));
        else if (e.isPaste()) type(mc.keyboardHandler.getClipboard());
        return true;
    }

    private void service(int id) {
        editing=false;
        if (id==1 || id>=6) {
            launch.accept(switch(id) {
                case 1 -> "files";
                case 6 -> "minebank";
                case 7 -> "minetify";
                case 8 -> "minecord";
                case 9 -> "steamine";
                case 10 -> "notes";
                default -> "calculator";
            });
            return;
        }
        close();
        manage=id==0 && mail.hasAddress();
        visit(switch(id) { case 3 -> MAPS; case 4 -> DIME; case 5 -> BIMINE; default -> MAIL; });
    }
    void click(double x,double y) {
        if (!problem.isEmpty() && !services.open() && !bookmarks && y>=53) {
            if (y>=152 && y<176) {
                if (x>=109 && x<229) browse(lastUrl);
                else if (x>=239 && x<367) { close(); visit(0); }
            }
            return;
        }
        if (y<53) exchange.leave();
        if (y>=26 && y<50 && x>=370 && x<416) {
            editing=false;
            dime.focus(false);
            services.toggle(x<392?Services.GRID:Services.ACCOUNT);
            return;
        }
        if (services.open()) {
            if (services.panel==Services.GRID && x>=405 && x<414 && y>=73 && y<199) {
                services.scroll(y<136?1:-1);
                return;
            }
            int target=services.hit(x,y);
            services.close();
            if (target>=0) service(target);
            return;
        }
        if (y>=28 && y<49 && x>=319 && x<370) { service(2); return; }
        if (y>=30 && y<48 && x>=253 && x<319) {
            if (x>=301) bookmarks=!bookmarks;
            else if (nativeSite() && x>=269 && x<285) mail.refresh(page==MAIL);
            else if (tab!=null) {
                if (x>=285) browserAction(this::saveLink);
                else if (x>=269) browserAction(()->tab.browser.reload());
                else browserAction(()->tab.browser.goForward());
            }
            return;
        }
        if (y>=30 && y<48 && x>=109 && x<234) {
            if (!editing) input="";
            editing=true;
            return;
        }
        if (y>=30 && y<48 && x>=234 && x<253 && editing) { navigate(); return; }
        editing=false;
        if (y>=30 && y<48) {
            if (x>=88 && x<108) { close(); visit(0); return; }
            if (tab!=null && x>=68 && x<87) {
                browserAction(()->{ if (tab.browser.canGoBack()) tab.browser.goBack(); else close(); });
                return;
            }
            if (x>=68 && x<87 && profile.open()) { profile.close(); return; }
            if (x>=68 && x<87 && page==MAIL && news.back()) return;
            if (x>=68 && x<87 && !history.isEmpty()) { page=history.removeLast(); showSite(); }
        }
        if (bookmarks) {
            int index=(int)(y-70)/14;
            if (x>=70 && x<414 && y>=70 && index<links.size()) browse(links.get(index));
            return;
        }
        if (tab!=null) { press(x,y,0); return; }
        if (nativeSite() && x>=64 && x<416 && y>=53 && y<214) {
            if (page==MAIL || mail.auth) mail.click(x,y,page==MAIL);
            else if (dime.lobby() && localX(x)>=(mail.registered()?392:326) && localX(x)<412 && localY(y)>=27 && localY(y)<45)
                mail.login();
            else if (dime.walletButton(localX(x),localY(y)) && !mail.registered()) mail.login();
            else dime.click(localX(x),localY(y));
            return;
        }
        if (page==MAPS && y>=56 && y<71 && x>=361 && x<400) { maps.zoom(x<381?1:-1); return; }
        if (bimine() && y>=53) { exchange.click((int)x,(int)y); return; }
        if (page==0) {
            int destination=homeLink(x,y);
            if (destination>=0) visit(destination);
        }
    }

    private static final int[] SERVICES={MAIL,DIME,BIMINE};
    private static final String[] NAMES={"MineMail","Dime Casino","BiMine"};
    private static final int[] TINT={0xff335dbc,0xff512e89,0xff1b2434};
    private static final int[] LIGHT={0xffa4e2ff,0xffdab4ff,0xffffc753};
    static int homeLink(double x,double y) {
        if (x<78 || x>=402) return -1;
        if (y>=75 && y<115 && (x-78)%110<104) return SERVICES[(int)(x-78)/110];
        if (y>=137 && y<207 && (y-137)%37<33 && (x-78)%164<160)
            return 1+(int)(x-78)/164+2*((int)(y-137)/37);
        return -1;
    }
    private void serviceIcon(GuiGraphicsExtractor g,int id,int x,int y) {
        int color=LIGHT[id];
        if (id==0) {
            g.fill(x,y+2,x+14,y+12,color);
            for (int i=0;i<7;i++) {
                g.fill(x+i,y+2+i,x+i+1,y+4+i,TINT[id]);
                g.fill(x+13-i,y+2+i,x+14-i,y+4+i,TINT[id]);
            }
        } else if (id==1) {
            g.fill(x,y,x+14,y+14,color);
            for (int i=0;i<5;i++) {
                int u=x+2+i%2*8,v=y+2+i/2*8;
                if (i==4) { u=x+6; v=y+6; }
                g.fill(u,v,u+2,v+2,TINT[id]);
            }
        } else {
            for (int i=0;i<3;i++) g.fill(x+i*5,y+9-i*4,x+i*5+3,y+14,color);
        }
    }

    void render(GuiGraphicsExtractor g,int mx,int my) {
        if (tab==null) renderPage(g,services.open()?-1:mx,services.open()?-1:my);
        else browserAction(()->renderPage(g,services.open()?-1:mx,services.open()?-1:my));
        if (services.open()) services.draw(g,mc.font,profile,mail,mx,my);
    }
    private void renderPage(GuiGraphicsExtractor g,int mx,int my) {
        var f=mc.font;
        g.fill(64,21,416,214,0xffedf2fc);
        g.fill(64,21,416,53,0xffd6dff4);
        int bar=0xffd6dff4;
        boolean over=my>=26 && my<50;
        g.text(f,"MineMail",322,35,over && mx>=319 && mx<370?BLUE:INK,false);
        if (services.panel==Services.GRID || over && mx>=370 && mx<392)
            Services.pill(g,371,28,20,20,10,0xffc0cdee);
        Services.dots(g,376,33,INK);
        profile.circle(g,393,28,bar);
        g.text(f,"<",74,35,tab==null && history.isEmpty()?0xff8495b3:INK,false);
        g.fill(93,37,102,44,BLUE);
        for(int i=0;i<5;i++) g.fill(97-i,32+i,98+i,33+i,BLUE);
        g.fill(109,30,233,48,WHITE);
        String value=editing?input+(ticks%20<10?"_":""):tab!=null?java.util.Objects.toString(tab.browser.getURL(),""):"mine://"+PAGES[page];
        g.text(f,f.plainSubstrByWidth(value,114,editing),114,35,INK,false);
        g.fill(234,30,252,48,BLUE);
        g.text(f,">",241,35,WHITE,false);
        g.text(f,">",258,35,INK,false);
        g.text(f,"R",274,35,INK,false);
        g.text(f,"★",289,35,tab!=null && links.contains(value)?0xffc47800:INK,false);
        for (int i=0;i<3;i++) g.fill(305,34+i*4,315,36+i*4,INK);
        if (bookmarks) {
            g.text(f,tr("bookmarks")+"  /  ★",74,57,BLUE,false);
            for (int i=0;i<links.size();i++)
                g.text(f,f.plainSubstrByWidth(links.get(i),330),74,72+i*14,INK,false);
            return;
        }
        if (!problem.isEmpty()) {
            g.fill(83,76,397,191,WHITE);
            g.fill(83,76,87,191,BLUE);
            g.text(f,"Mineium   /   Chromium",105,91,BLUE,false);
            int top=111;
            for (var line:f.split(Component.literal(tr(problem)),264)) {
                g.text(f,line,105,top,INK,false);
                top+=11;
            }
            g.fill(109,152,229,176,BLUE);
            g.fill(239,152,367,176,0xffdae4ff);
            g.text(f,tr("retryBrowser"),119,160,WHITE,false);
            g.text(f,"mine://home",257,160,INK,false);
            return;
        }
        if (tab!=null) {
            if (tab.browser.isTextureReady() && tab.browser.getTextureIdentifier()!=null)
                g.blit(RenderPipelines.GUI_TEXTURED,tab.browser.getTextureIdentifier(),64,53,0f,0f,352,161,352,161);
            else g.text(f,"Chromium...",207,124,BLUE,false);
            return;
        }
        if (nativeSite()) {
            if (page==MAIL || mail.auth) mail.draw(g,page==MAIL);
            else {
                dime.account(mail.badge());
                g.enableScissor(64,53,416,214);
                g.pose().pushMatrix();
                g.pose().translate(64,53);
                g.pose().scale(352f/416,161f/195);
                g.pose().translate(-4,-21);
                dime.render(g,(int)localX(mx),(int)localY(my));
                g.pose().popMatrix();
                g.disableScissor();
            }
            return;
        }
        if (page==MAPS) { maps.draw(g,mc,ticks); return; }
        if (bimine()) { exchange.render(g,mx,my); return; }
        if (page==0) {
            int hot=homeLink(mx,my);
            g.text(f,tr("services"),78,61,INK,false);
            for (int i=0;i<3;i++) {
                int x=78+110*i;
                g.fill(x,75,x+104,115,TINT[i]);
                if (hot==SERVICES[i]) g.fill(x,75,x+104,115,0x23ffffff);
                serviceIcon(g,i,x+7,81);
                g.text(f,NAMES[i],x+26,84,WHITE,false);
                g.text(f,"mine://"+PAGES[SERVICES[i]],x+7,101,LIGHT[i],false);
            }
            g.text(f,tr("home"),78,123,INK,false);
            for(int i=0;i<4;i++) {
                int x=78+i%2*164,y=137+i/2*37;
                g.fill(x,y,x+160,y+33,hot==i+1?0xffdce4ff:WHITE);
                g.fill(x,y,x+3,y+33,COLORS[i+1]);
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
        if (page!=0) g.text(f,status,78,193,0xff516888,false);
    }
}
