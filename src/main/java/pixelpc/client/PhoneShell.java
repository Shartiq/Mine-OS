package pixelpc.client;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Locale;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import pixelpc.PhoneItem;

final class PhoneShell {
    private enum Page { LOCK, HOME, CALC, ALARM, LIBRARY, INSTALL, LOGIN, WALLS, APP }
    private static final Set<String> SUPPORTED=Set.of("blaster","calculator","files","mine","minebank",
        "minecord","mineium","minestudio","minetify","notes","snake","steamine");
    private static final DateTimeFormatter CLOCK=DateTimeFormatter.ofPattern("HH:mm");
    private static final int WHITE=0xfff6f9ff;
    private static String id(DesktopApp app) {
        String pkg=app.getClass().getPackageName();
        return pkg.substring(pkg.lastIndexOf('.')+1);
    }
    static boolean supported(DesktopApp app) { return SUPPORTED.contains(id(app)); }

    private record Button(int x,int y,int w,int h,Runnable action) {
        boolean hit(double px,double py) { return px>=x && px<x+w && py>=y && py<y+h; }
    }
    final PhoneItem.Held held;
    private final Minecraft mc;
    private final int accent;
    private final PhoneAlarm alarm;
    private final PhoneCalc calc=new PhoneCalc();
    private final ArrayList<Button> buttons=new ArrayList<>();
    private Page page=Page.LOCK;
    private String pending="";
    private int mx,my,offset;

    private static final Set<String> OPTIONAL=Set.of("mineium","steamine","minestudio","minetify");
    private final java.nio.file.Path file;
    private final Set<String> installed=new java.util.TreeSet<>();
    private DesktopApp installing;
    private int remaining;
    private MobileUI mobile;
    private int wallpaper;
    private void saveSettings() {
        try {
            PhoneSettings.save(file,installed,DesktopPreferences.BACKGROUNDS.get(wallpaper));
        } catch (java.io.IOException error) { warn(error); }
    }
    private final LoginPanel login;
    private final Runnable switchUser;
    private Apps apps;
    private DesktopApp shown;
    private final DesktopApp[] captures=new DesktopApp[3];
    private PhoneViewport view;
    private boolean chat,sliding;
    private int zoom=1;
    private float pan=.5f;
    private String[] actions={};

    PhoneShell(PhoneItem.Held held,Minecraft mc,java.util.UUID device,LoginPanel login,Runnable switchUser) {
        this.switchUser=switchUser;
        this.login=login;
        file=net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir()
            .resolve("mine-os-mobile").resolve(device+".txt");
        try {
            var saved=PhoneSettings.load(file,OPTIONAL);
            installed.addAll(saved.apps());
            wallpaper=Math.max(0,DesktopPreferences.BACKGROUNDS.indexOf(saved.wall()));
        } catch (java.io.IOException error) { warn(error); }
        this.held=held;
        this.mc=mc;
        accent=held.model().accent;
        alarm=new PhoneAlarm(mc.player.getUUID(),held.serial());
    }

    private void resetView() {
        for (int i=0;i<captures.length;i++) if (captures[i]!=null) {
            captures[i].release(-1,-1,i);
            captures[i]=null;
        }
        mobile=null;
        sliding=false;
        actions=new String[0];
        zoom=1;
        pan=.5f;
        view=null;
        shown=null;
        buttons.clear();
    }

    private void home() {
        resetView();
        if (apps!=null) apps.showDesktop();
        login.closeNotice();
        installing=null;
        pending="";
        page=Page.HOME;
    }

    private void launch(Apps apps,String name) {
        pending=name;
        page=Page.LOGIN;
        if (apps!=null) afterLogin(apps);
    }

    private static void warn(java.io.IOException error) {
        System.getLogger("Mine-OS").log(System.Logger.Level.WARNING,"Mobile apps",error);
    }

    boolean installed(DesktopApp app) {
        return !OPTIONAL.contains(id(app)) || installed.contains(id(app));
    }

    private void open(Apps apps,DesktopApp app) {
        resetView();
        if (id(app).equals("calculator")) { page=Page.CALC; return; }
        if (!installed(app)) {
            page=Page.INSTALL;
            installing=app;
            remaining=held.model().specs.installTicks();
        } else {
            page=Page.APP;
            chat=!apps.captureStatus().isEmpty();
            apps.openNotification(app);
        }
    }

    void tick(Apps apps) {
        if (page!=Page.INSTALL || --remaining>0) return;
        var app=installing;
        installing=null;
        if (!apps.mobileApps().contains(app)) { home(); return; }
        installed.add(id(app));
        saveSettings();
        apps.installations(this::installed);
        open(apps,app);
    }

    void afterLogin(Apps apps) {
        this.apps=apps;
        if (page!=Page.LOGIN) return;
        resetView();
        if (pending.equals("library")) { page=Page.LIBRARY; offset=0; }
        else if (!pending.isEmpty()) {
            page=Page.LIBRARY;
            for (var app:apps.mobileApps()) if (id(app).equals(pending)) {
                open(apps,app);
                break;
            }
        }
        pending="";
    }

    private static float scale(int w,int h) { return Math.min(w/215f,h/358f); }
    private DesktopApp active() {
        return page==Page.APP && apps!=null && apps.loading()==null ? apps.current():null;
    }

    boolean key(net.minecraft.client.input.KeyEvent event) {
        if (actions.length>0) {
            if (event.key()==256) actions=new String[0];
            return true;
        }
        if (event.key()==256) {
            if (page==Page.LOGIN && login.escape()) { zoom=1; pan=.5f; return true; }
            if (active()!=null && active().mobileBack()) return true;
            if (active()!=null && active().key(event)) return true;
            if (chat && active() instanceof pixelpc.client.apps.minecord.App) { chat=false; zoom=1; return true; }
            if (page==Page.HOME || page==Page.LOCK) return false;
            home();
        } else if (page==Page.LOGIN) login.key(event);
        else if (active()!=null) active().key(event);
        return true;
    }
    void keyUp(net.minecraft.client.input.KeyEvent event) {
        if (active()!=null) active().keyUp(event);
    }
    void type(String value) {
        if (page==Page.LOGIN) login.type(value);
        else if (active()!=null && actions.length==0) active().type(value);
    }

    private void slide(double x) { pan=(float)Math.clamp((x-46)/100,0,1); }
    void click(double x,double y,int w,int h,int button) {
        double px=(x-w*.5)/scale(w,h)+96, py=(y-h*.5)/scale(w,h)+161;
        if (button==0) for (var b:buttons) if (b.hit(px,py)) {
            buttons.clear();
            b.action.run();
            return;
        }
        if (actions.length>0) { actions=new String[0]; return; }
        if (button==0 && mobile!=null && mobile.click(px,py-44)) {
            if (shown instanceof pixelpc.client.apps.minecord.App cord && cord.enterChat()) chat=true;
            mobile=null;
            return;
        }
        if (button<0 || button>=captures.length || view==null) return;
        if (button==0 && view.overflow()>0 && py>=272 && py<296 && px>=37 && px<155) {
            sliding=true;
            slide(px);
            return;
        }
        if (!view.inside(px,py)) return;
        double ax=view.localX(px),ay=view.localY(py);
        if (page==Page.LOGIN) {
            if (button==0) login.click(ax,ay);
            return;
        }
        var app=active();
        if (app==null || app!=shown) return;
        if (button==1 && id(app).equals("files")) {
            actions=apps.fileActions(ax,ay);
            return;
        }
        if ((button!=0 || mobile!=null && mobile.browser) && app.press(ax,ay,button)) captures[button]=app;
        else if (button==0) {
            captures[0]=app;
            app.click(ax,ay);
            if (app instanceof pixelpc.client.apps.minecord.App cord && !chat && !cord.profileOpen()
                    && (cord.chatRequested() || ax>=42 && ax<148 && ay>=46 && ay<182)) {
                chat=true;
                zoom=1;
            }
        }
    }

    void move(double x,double y,int w,int h) {
        double px=(x-w*.5)/scale(w,h)+96, py=(y-h*.5)/scale(w,h)+161;
        if (sliding) { slide(px); return; }
        if (active()!=null && active()==shown && view!=null && actions.length==0
                && (captures[0]!=null || view.inside(px,py)))
            shown.move(view.localX(px),view.localY(py));
    }
    void release(double x,double y,int w,int h,int button) {
        if (button==0) sliding=false;
        if (button<0 || button>=captures.length || captures[button]==null) return;
        var app=captures[button];
        captures[button]=null;
        double px=(x-w*.5)/scale(w,h)+96, py=(y-h*.5)/scale(w,h)+161;
        app.release(view==null?-1:view.localX(px),view==null?-1:view.localY(py),button);
    }
    void scroll(double x,double y,int w,int h,double delta) {
        double px=(x-w*.5)/scale(w,h)+96, py=(y-h*.5)/scale(w,h)+161;
        if (mobile!=null && mobile.wheel!=null && px>=0 && px<192 && py>=44 && py<296) {
            mobile.wheel.accept(delta);
            return;
        }
        if (active()!=null && active()==shown && view!=null && actions.length==0 && view.inside(px,py))
            shown.scroll(view.localX(px),view.localY(py),delta);
    }

    private String tr(String name) { return Component.translatable("phone.pixelpc."+name).getString(); }
    private void text(GuiGraphicsExtractor g,String value,int x,int y,float size,int color) {
        g.pose().pushMatrix();
        g.pose().translate(x,y).scale(size,size);
        g.text(mc.font,value,-mc.font.width(value)/2,0,color,false);
        g.pose().popMatrix();
    }
    private static void box(GuiGraphicsExtractor g,int x,int y,int w,int h,int color) {
        g.fill(x+3,y,x+w-3,y+1,color);
        g.fill(x+1,y+1,x+w-1,y+3,color);
        g.fill(x,y+3,x+w,y+h-3,color);
        g.fill(x+1,y+h-3,x+w-1,y+h-1,color);
        g.fill(x+3,y+h-1,x+w-3,y+h,color);
    }
    private void button(GuiGraphicsExtractor g,int x,int y,int w,int h,String title,Runnable action) {
        var b=new Button(x,y,w,h,action);
        buttons.add(b);
        box(g,x,y,w,h,b.hit(mx,my)?0xff46628d:0xee182941);
        text(g,title,x+w/2,y+h/2-4,1,WHITE);
    }

    private PhoneViewport layout(DesktopApp app) {
        if (app==null) return login.showingNotice()
            ?new PhoneViewport(24,12,376,216,zoom,pan)
            :new PhoneViewport(103,10,218,221,1,0);
        if (app instanceof pixelpc.client.apps.notes.App) return new PhoneViewport(64,21,192,226,1,0);
        if (app instanceof pixelpc.client.apps.minecord.App cord && !cord.profileOpen()) {
            if (cord.chatRequested()) { chat=true; zoom=1; }
            return chat?new PhoneViewport(151,21,269,195,zoom,pan):new PhoneViewport(4,21,147,195,1,0);
        }
        var bounds=app.window();
        return new PhoneViewport(bounds.left+2,21,bounds.right-bounds.left-4,193,zoom,pan);
    }

    private void application(GuiGraphicsExtractor g) {
        var app=active();
        if (shown!=app) {
            resetView();
            shown=app;
            if (app!=null && app.window()!=DesktopApp.Window.COMPACT
                    && !id(app).equals("notes") && !id(app).equals("minecord")) {
                zoom=2;
                pan=0;
            }
        }
        g.fill(0,21,192,297,0xff101928);
        if (page==Page.APP && app==null) {
            view=null;
            var loading=apps.loading();
            if (loading!=null) {
                apps.icon(g,loading,96,110,1.8f);
                text(g,loading.title(),96,166,1,WHITE);
                g.fill(26,190,166,194,0xff293a52);
                g.fill(26,190,26+140*apps.progress()/100,194,accent);
            } else {
                var notice=apps.notifications.at(0);
                String message=notice==null?tr("apps"):notice.detail();
                int y=110;
                for (var line:mc.font.split(Component.literal(message),160)) {
                    g.text(mc.font,line,16,y,WHITE,false);
                    y+=12;
                }
                button(g,20,252,152,28,tr("apps"),()->launch(apps,"library"));
            }
            return;
        }
        view=layout(app);
        String title=app==null?"MineID":app.windowTitle();
        text(g,mc.font.plainSubstrByWidth(title,125),96,28,1,WHITE);
        button(g,3,22,25,19,"<",()->{
            if (app==null && login.escape()) { zoom=1; pan=.5f; return; }
            if (app!=null && app.mobileBack()) return;
            if (app instanceof pixelpc.client.apps.minecord.App cord && (cord.profileOpen() || cord.chatRequested())) {
                cord.dismissDialog();
                return;
            }
            if (app instanceof pixelpc.client.apps.minecord.App && chat) { chat=false; zoom=1; return; }
            if (app!=null && apps.mobileApps().contains(app)) {
                home();
                launch(apps,"library");
            } else home();
        });
        if (app!=null) button(g,164,22,25,19,"x",()->{ apps.closeMobile(); home(); });
        mobile=null;
        if (app!=null && (!(app instanceof pixelpc.client.apps.minecord.App cord)
                || !cord.profileOpen() && !cord.chatRequested())) {
            var ui=new MobileUI(g,mc.font,mx,my-44);
            g.pose().pushMatrix();
            g.pose().translate(0,44);
            g.enableScissor(0,0,192,252);
            try {
                boolean nativePage=chat && app instanceof pixelpc.client.apps.minecord.App messenger
                    ?messenger.mobileChat(ui):app.mobile(ui);
                if (nativePage) {
                    mobile=ui;
                    view=ui.browser?PhoneViewport.web():null;
                    return;
                }
            } finally { g.disableScissor(); g.pose().popMatrix(); }
        }
        int sx=(int)Math.max(0,view.x()),sy=(int)view.y();
        int ex=(int)Math.min(192,Math.ceil(view.x()+view.width()*view.scale()));
        int ey=(int)Math.ceil(view.y()+view.height()*view.scale());
        g.fill(sx,sy,ex,ey,app==null?0xff141e35:app.background());
        boolean hover=view.inside(mx,my) && actions.length==0;
        int ax=hover?(int)view.localX(mx):-1,ay=hover?(int)view.localY(my):-1;
        g.enableScissor(sx,sy,ex,ey);
        g.pose().pushMatrix();
        try {
            g.pose().translate(view.x(),view.y()).scale(view.scale(),view.scale()).translate(-view.left(),-view.top());
            if (app==null) login.render(g,ax,ay);
            else app.render(g,ax,ay);
        } finally {
            g.pose().popMatrix();
            g.disableScissor();
        }
        if (app==null && !login.showingNotice()) {
            button(g,10,273,172,21,LoginPanel.tr("noticeLink"),()->login.click(53,206));
        } else if (view.overflow()>.01f) {
            button(g,3,273,31,21,"1x",()->{ zoom=1; pan=.5f; });
            g.fill(45,282,147,285,0xff586c84);
            int center=46+Math.round(pan*100);
            box(g,center-8,277,16,13,accent);
            boolean canGrow=2f*192/view.width()<226f/view.height();
            if (canGrow) button(g,158,273,31,21,zoom==2?"+":"-",()->zoom=zoom==2?3:2);
        } else if (app instanceof pixelpc.client.apps.minecord.App cord && !cord.profileOpen()) {
            button(g,2,273,79,21,tr("channels"),()->chat=false);
            button(g,83,273,71,21,tr("chat"),()->chat=true);
            if (chat) button(g,157,273,32,21,"+",()->zoom=2);
        } else if (view.width()>192) {
            button(g,42,273,108,21,tr("zoom")+" +",()->zoom=2);
        }
        if (actions.length>0) {
            buttons.clear();
            g.fill(0,21,192,297,0xcc0b1220);
            int y=158-actions.length*14;
            for (String action:actions) {
                button(g,12,y,168,26,apps.fileLabel(action),()->{
                    actions=new String[0];
                    apps.fileAction(action);
                });
                y+=28;
            }
        }
    }

    void draw(GuiGraphicsExtractor g,int w,int h,int x,int y,Apps apps,int progress) {
        buttons.clear();
        mobile=null;
        float s=scale(w,h);
        mx=(int)((x-w*.5)/s+96);
        my=(int)((y-h*.5)/s+161);
        g.pose().pushMatrix();
        g.pose().translate((w-192*s)/2,(h-322*s)/2).scale(s,s);
        box(g,-6,-6,204,334,accent);
        box(g,-5,-5,202,332,0xff080e19);
        box(g,0,0,192,322,0xff132440);
        if (page!=Page.APP && page!=Page.LOGIN) {
            MobileUI.picture(g,wallpaper,0,0,192,322);
            g.fill(0,0,192,322,0x55050c21);
        }
        String capture=apps==null?"":apps.captureStatus();
        if (capture.isEmpty()) box(g,75,5,42,10,0xff080e19);
        else {
            box(g,67,3,58,16,0xff117958);
            text(g,capture,96,7,1,WHITE);
            buttons.add(new Button(67,3,58,16,()->{
                installing=null;
                launch(apps,"minecord");
            }));
        }
        var now=LocalDateTime.now();
        text(g,CLOCK.format(now),29,7,.9f,WHITE);
        text(g,alarm.enabled?"AL  5G":"5G",160,7,.9f,accent);
        if (page==Page.LOCK || page==Page.HOME) {
            var locale=Locale.forLanguageTag(mc.getLanguageManager().getSelected().replace('_','-'));
            var date=now.format(DateTimeFormatter.ofPattern("EEE, d MMMM yyyy",locale));
            text(g,CLOCK.format(now),96,40,3.3f,WHITE);
            text(g,date,96,79,Math.min(1f,174f/mc.font.width(date)),WHITE);
        }
        switch (page) {
            case LOCK -> {
                text(g,held.model().title,96,178,1.5f,accent);
                text(g,"Mine-OS Mobile",96,202,1,WHITE);
                if (progress<100) {
                    g.fill(36,268,156,272,0xff112038);
                    g.fill(36,268,36+progress*120/100,272,accent);
                } else button(g,20,255,152,30,tr("unlock"),this::home);
            }
            case HOME -> {
                String[] names={"Minecord","Mineium","Steamine",tr("calc"),tr("alarm"),tr("apps")};
                String[] marks={"M","@","S","+","AL","::"};
                int[] colors={0xff6364cb,0xff148e88,0xff17529a,0xffb76330,0xffb34568,0xff455576};
                for (int i=0;i<6;i++) {
                    int cx=36+i%3*60,top=113+i/3*70;
                    int index=i;
                    var b=new Button(cx-28,top,56,56,()->{
                        switch (index) {
                            case 3 -> page=Page.CALC;
                            case 4 -> page=Page.ALARM;
                            default -> launch(apps,switch (index) {
                                case 0 -> "minecord"; case 1 -> "mineium"; case 2 -> "steamine"; default -> "library";
                            });
                        }
                    });
                    buttons.add(b);
                    if (b.hit(mx,my)) box(g,cx-21,top-2,42,42,accent);
                    box(g,cx-19,top,38,38,colors[i]);
                    if (i==0) {
                        box(g,cx-12,top+9,24,17,WHITE);
                        g.fill(cx-8,top+24,cx-3,top+29,WHITE);
                        for (int k=-6;k<=6;k+=6) g.fill(cx+k-1,top+16,cx+k+2,top+19,colors[i]);
                    } else if (i==1) {
                        box(g,cx-12,top+7,24,24,WHITE);
                        box(g,cx-9,top+10,18,18,colors[i]);
                        g.fill(cx-1,top+8,cx+1,top+30,WHITE);
                        g.fill(cx-11,top+18,cx+11,top+20,WHITE);
                    } else if (i==4) {
                        box(g,cx-11,top+8,22,22,WHITE);
                        box(g,cx-8,top+11,16,16,colors[i]);
                        g.fill(cx-1,top+13,cx+1,top+20,WHITE);
                        g.fill(cx,top+18,cx+6,top+20,WHITE);
                    } else if (i==5) {
                        for (int k=0;k<4;k++) box(g,cx-11+12*(k%2),top+8+12*(k/2),10,10,WHITE);
                    } else text(g,marks[i],cx,top+11,1.8f,WHITE);
                    if (OPTIONAL.contains(names[i].toLowerCase(Locale.ROOT)) && !installed.contains(names[i].toLowerCase(Locale.ROOT)))
                        text(g,"+",cx+14,top+2,1,WHITE);
                    text(g,names[i],cx,top+44,Math.min(.9f,55f/mc.font.width(names[i])),WHITE);
                }
                button(g,8,255,82,28,tr("walls"),()->page=Page.WALLS);
                if (apps==null) button(g,94,255,90,28,"MineID",()->launch(null,"library"));
                else button(g,94,255,90,28,LoginPanel.tr("other"),()->{
                    home();
                    this.apps=null;
                    page=Page.LOCK;
                    switchUser.run();
                });
            }
            case WALLS -> {
                text(g,tr("walls"),96,26,1.2f,WHITE);
                for (int i=0;i<DesktopPreferences.BACKGROUNDS.size();i++) {
                    int left=10+i%3*59,top=46+i/3*82,index=i;
                    var tile=new Button(left,top,54,76,()->{wallpaper=index;saveSettings();home();});
                    buttons.add(tile);
                    box(g,left-2,top-2,58,80,i==wallpaper?accent:tile.hit(mx,my)?WHITE:0xff152034);
                    MobileUI.picture(g,i,left,top,54,76);
                    if (i==wallpaper) box(g,left+38,top+4,12,12,accent);
                }
            }
            case CALC -> {
                box(g,12,35,168,45,0xff0a192d);
                text(g,calc.display(),96,51,Math.min(1.6f,158f/mc.font.width(calc.display())),accent);
                for (int i=0;i<PhoneCalc.KEYS.length();i++) {
                    char key=PhoneCalc.KEYS.charAt(i);
                    int size=i<16?42:84;
                    button(g,14+i%4*size,90+i/4*41,size-4,36,String.valueOf(key),()->calc.press(key));
                }
            }
            case ALARM -> {
                text(g,tr("alarm"),96,50,1.6f,WHITE);
                text(g,String.format(Locale.ROOT,"%02d:%02d",alarm.minute/60,alarm.minute%60),96,135,3,accent);
                for (int i=0;i<4;i++) {
                    int delta=(i%2==0?60:1)*(i<2?1:-1);
                    button(g,37+i%2*67,i<2?90:176,51,28,i<2?"+":"-",()->alarm.adjust(delta));
                }
                button(g,26,232,140,34,tr(alarm.enabled?"on":"off"),()->alarm.adjust(0));
            }
            case INSTALL -> {
                apps.icon(g,installing,96,92,2);
                text(g,installing.title(),96,154,1.3f,WHITE);
                int percent=100-remaining*100/held.model().specs.installTicks();
                g.fill(26,185,166,190,0xff111c33);
                g.fill(26,185,26+140*percent/100,190,accent);
                text(g,tr("install")+"  "+percent+"%",96,206,1,WHITE);
            }
            case LIBRARY -> {
                var list=apps.mobileApps();
                if (offset>=list.size()) offset=0;
                for (int i=0;i<6 && i+offset<list.size();i++) {
                    var app=list.get(i+offset);
                    int top=27+38*i;
                    button(g,9,top,174,34,mc.font.plainSubstrByWidth(app.title(),100),()->open(apps,app));
                    if (!installed(app)) text(g,"+",166,top+10,1.5f,accent);
                    apps.icon(g,app,27,top+6,1);
                }
                if (offset>0) button(g,12,261,80,25,"<",()->offset-=6);
                if (offset+6<list.size()) button(g,100,261,80,25,">",()->offset+=6);
            }
            case LOGIN, APP -> application(g);
        }
        if (page!=Page.LOCK && actions.length==0) {
            buttons.add(new Button(35,293,122,28,this::home));
            box(g,62,305,68,6,accent);
        }
        g.pose().popMatrix();
    }
}
