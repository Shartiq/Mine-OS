package pixelpc.client;

import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import pixelpc.Control;
import pixelpc.DiskPacket;
import pixelpc.Drive;
import net.minecraft.network.chat.Component;
import java.util.LinkedHashMap;
import java.util.ArrayList;
import pixelpc.client.apps.minetify.Minetify;

final class Apps {
    private static final int WHITE=0xffffffff, FIRST=9, ROW=32;
    private final DesktopPreferences prefs;
    private final Font font;
    private final boolean guest,retro;
    private final AppSession session;
    final TaskManager tasks;
    private final AppTabs<DesktopApp> tabs;
    private final List<DesktopApp> catalog;
    private final UUID token,account;
    private final ShortcutGrid grid;
    private final LinkedHashMap<String,DesktopApp> icons=new LinkedHashMap<>();
    private final pixelpc.client.apps.minecord.App cord;
    private final pixelpc.client.apps.notes.App notes;
    private final pixelpc.client.apps.files.App files;
    private final Drive personal;
    private Drive desktop,portable,cloud;
    private boolean diskError;
    final NotificationLog notifications=new NotificationLog();
    private int menuX=-1,menuY;
    private WindowFrame dragging;
    private final DesktopApp[] captures=new DesktopApp[3];
    private String contextKey;
    private String[] actions={};
    private static final String BIN="@bin";

    Apps(Minecraft mc, BlockPos pos, UUID device, UUID account, DesktopPreferences prefs,boolean guest,boolean signed,UUID token,pixelpc.PcSpecs specs,pixelpc.PhoneModel phone) {
        this.token=token;
        this.account=account;
        var layouts=net.fabricmc.loader.api.FabricLoader.getInstance().getConfigDir().resolve("mine-os-layout");
        grid=new ShortcutGrid(guest?null:layouts.resolve(device+".properties"));
        this.guest=guest;
        this.retro=specs.classic();
        this.prefs=prefs;
        font=mc.font;
        var context=new DesktopApp.Context(mc,pos,device,account,phone);
        var available=guest?List.of(new pixelpc.client.apps.files.App(context),new pixelpc.client.apps.notes.App(context,true),
            new pixelpc.client.apps.calculator.App(context)):AppCatalog.create(context);
        catalog=phone==null?List.copyOf(available):available.stream()
            .filter(app->PhoneShell.supported(app)).map(DesktopApp.class::cast).toList();
        if (signed) {
            find(pixelpc.client.apps.mineium.App.class).bind(token,request->
                ClientPlayNetworking.send(new Control("bank",token.toString(),request)));
            find(pixelpc.client.apps.minebank.App.class).bind(token,request->
                ClientPlayNetworking.send(new Control("bank",token.toString(),request)));
        }
        cord=guest?null:find(pixelpc.client.apps.minecord.App.class);
        session=new AppSession(catalog,view->{
            if (ClientPlayNetworking.canSend(Control.TYPE))
                ClientPlayNetworking.send(new Control("view",Integer.toString(view),cord!=null && cord.backgroundVideo()?"pip":""));
        },new WindowLayout(guest?null:layouts.resolve(device+"-windows.properties")));
        if (signed) {
            var bank=find(pixelpc.client.apps.minebank.App.class);
            bank.onCheckout(()->session.open(bank));
            find(pixelpc.client.apps.calculator.App.class).bindBank(bank);
            find(pixelpc.client.apps.steamine.App.class).bindBank(bank);
        }
        session.hardware(specs);
        tasks=new TaskManager(session,specs,font);
        session.onDenied((app,missing)->notifications.post(app.title(),
            Component.translatable("gui.pixelpc.os.need").getString()+" "+missing,null));
        tabs=session.tabs;
        notes=find(pixelpc.client.apps.notes.App.class);
        files=find(pixelpc.client.apps.files.App.class);
        files.hardware(specs);
        if (signed) files.sharing(token,request->
            ClientPlayNetworking.send(new Control("mineDisk",token.toString(),request)));
        personal=notes.drive();
        if (signed) {
            var bank=find(pixelpc.client.apps.minebank.App.class);
            files.backups(find(pixelpc.client.apps.mine.App.class));
            files.cloudCheckout(plan->bank.buyCloud(plan,status->
                notifications.post("MineCloud",Component.translatable("gui.pixelpc.bank."+status).getString(),files)));
        }
        if (!guest) {
            find(pixelpc.client.apps.mineium.App.class).services(service->{
                if (service.equals("files")) {
                    session.open(files);
                    if (cloud==null) notifications.post("MineDisk",tr("cloudNeeded"),files);
                    else if (!files.diskReady() || notes.drive().dirty || notes.drive().failed)
                        notifications.post("MineDisk",tr("diskBusy"),files);
                    else {
                        if (notes.drive()!=cloud) volume(cloud);
                        files.openDisk();
                    }
                    return;
                }
                var target=icons.get("pixelpc.client.apps."+service+".App");
                if (target!=null) session.open(target);
            });
            cord.onMessage(()->notifications.post("Minecord",tr("newMessage"),cord));
        }
        if (guest) { desktop=personal; desktop.load(); }
        for (var app:catalog) {
            icons.put(app.getClass().getName(),app);
            app.onNotice(detail->notifications.post(app.title(),detail,app));
        }
        files.bind(personal,()->{
            notes.documentChanged();
            session.open(notes);
        });
    }

    private void checkDisk(Drive disk,String name) {
        if (disk!=null && disk.checkConnection()) notifications.post(name,tr("diskInterrupted"),files);
    }
    void tick() {
        session.tick();
        tasks.tick(files.copying());
        checkDisk(desktop,"Mine-OS");
        checkDisk(cloud,"MineCloud");
        if (portable!=null) checkDisk(portable,portable.medium().label());
        if (notifications.ticks>0) notifications.ticks--;
    }
    int memory() { return session.memory(); }
    List<DesktopApp> programs() { return List.copyOf(catalog); }
    boolean readyForRestart() {
        var disk=notes.drive();
        if (disk.dirty) disk.save();
        if (disk.dirty || files.copying()) return false;
        for (var app:catalog) if (app instanceof pixelpc.client.apps.steamine.App steam && steam.downloading()) return false;
        return (cloud==null || !cloud.pending()) && (desktop==null || !desktop.pending()) && (portable==null || !portable.pending());
    }
    Drive currentVolume() { return notes.drive(); }
    Drive nextVolume(Drive d) {
        if (guest) return personal;
        if (d==personal && desktop!=null) return desktop;
        if ((d==personal || d==desktop) && portable!=null) return portable;
        return d!=cloud && cloud!=null?cloud:personal;
    }
    boolean hasPersonal() { return !guest && (desktop!=null || portable!=null || cloud!=null); }
    String searchScope(Drive disk) {
        return disk.plan()!=null?"MineCloud":disk.medium()!=null?disk.medium().label():tr(guest?"guest":disk==personal?"private":"shared");
    }
    void index(QuickSearch search,Drive disk) {
        disk.load();
        search.rebuild(session.launchable(),disk);
    }
    void openResult(QuickSearch.Item item,Drive disk) {
        if (item.app()!=null) { session.open(item.app()); return; }
        int id=item.entry().id();
        if (disk.get(id)==null || disk.trashed(id)) return;
        if (notes.drive()!=disk) volume(disk);
        if (item.entry().folder()) { files.folder(id); session.open(files); }
        else { disk.select(id); notes.documentChanged(); session.open(notes); }
    }
    private void volume(Drive d) {
        notes.use(d);
        Drive next=nextVolume(d);
        files.volume(d,next==d?null:()->volume(next),next);
    }
    void receive(CustomPacketPayload packet) {
        // Filter delayed mail before it reaches any app or desktop notification.
        if (packet instanceof Control mail && !MailDelivery.accept(mail.action(),mail.target(),account,guest)) return;
        if (packet instanceof DiskPacket disk) {
            if (!token.equals(disk.session()) || guest) return;
            if (disk.action().matches("(r?cloud|plan)[0-3]")) {
                int tier=disk.action().charAt(disk.action().length()-1)-'0';
                var plan=pixelpc.CloudPlan.of(tier);
                if (disk.action().startsWith("plan")) {
                    if (cloud!=null && plan.capacity>cloud.capacity()) cloud.upgrade(plan);
                } else try {
                    cloud=Drive.remote(disk.data(),disk.action().startsWith("r")?null:
                        data->ClientPlayNetworking.send(new DiskPacket(token,"cwrite",data)),null,plan);
                    files.switcher(this::volume,nextVolume(notes.drive()));
                } catch (java.io.IOException bad) { notifications.post("MineCloud",tr("diskRecovery"),files); }
                return;
            }
            var model=pixelpc.Medium.fromPacket(disk.action());
            if (model!=null) {
                try {
                    boolean viewer=disk.action().startsWith("r");
                    portable=Drive.remote(disk.data(),viewer?null:
                        data->ClientPlayNetworking.send(new DiskPacket(token,"mwrite",data)),model);
                    volume(portable);
                    notifications.post(model.label(),tr(viewer?"readonly":"mounted"),files);
                } catch (java.io.IOException bad) { notifications.post("Mine-OS",tr("diskRecovery"),files); }
                return;
            }
            boolean previousError=diskError;
            switch (disk.action()) {
                case "open","readonly" -> {
                    try {
                        desktop=Drive.remote(disk.data(),disk.action().equals("readonly")?null:
                            data->ClientPlayNetworking.send(new DiskPacket(token,"write",data)));
                        volume(desktop);
                    } catch (java.io.IOException bad) { diskError=true; }
                }
                case "cok" -> { if (cloud!=null) cloud.acknowledge(); }
                case "cerror" -> {
                    if (cloud!=null) cloud.reject();
                    notifications.post("MineCloud",tr("diskRecovery"),files);
                }
                case "change","mchange","cchange" -> {
                    Drive target=disk.action().equals("cchange")?cloud:disk.action().equals("change")?desktop:portable;
                    if (target==null || !target.readOnly() || target.failed()) return;
                    int current=target.current();
                    if (!target.follow(disk.data())) {
                        target.reject();
                        if (target==desktop) diskError=true;
                        else notifications.post("Mine-OS",tr("diskRecovery"),files);
                    } else if (notes.drive()==target) {
                        files.sharedChanged();
                        if (current!=target.current()) notes.documentChanged();
                    }
                }
                case "mok" -> { if (portable!=null) portable.acknowledge(); }
                case "merror" -> {
                    if (portable!=null) portable.reject();
                    notifications.post("Mine-OS",tr("diskRecovery"),files);
                }
                case "removed" -> {
                    if (portable!=null) {
                        boolean selected=notes.drive()==portable;
                        portable.reject();
                        portable=null;
                        volume(selected?(desktop!=null?desktop:personal):notes.drive());
                        notifications.post("Mine-OS",tr("removed"),files);
                    }
                }
                case "ok" -> { if (desktop!=null) desktop.acknowledge(); }
                case "error" -> { diskError=true; if (desktop!=null) desktop.reject(); }
            }
            if (!previousError && diskError) notifications.post("Mine-OS",tr("diskRecovery"),files);
            else if (disk.action().equals("readonly")) notifications.post("Mine-OS",tr("readonly"),files);
            return;
        }
        if (!guest && packet instanceof Control cmd && cmd.action().equals("speakers"))
            notifications.post("Minetify",tr("audio_"+cmd.target()),find(pixelpc.client.apps.minetify.App.class));
        if (!guest && packet instanceof Control cmd && cmd.action().equals("bankChanged")
                && token.toString().equals(cmd.target()))
            notifications.post("MineBank",Component.translatable("gui.pixelpc.bank.incoming").getString(),
                find(pixelpc.client.apps.minebank.App.class));
        for (DesktopApp app:catalog) app.receive(packet);
    }
    DesktopApp current() { return tabs.selected; }
    DesktopApp loading() { return session.loading(); }
    int progress() { return session.progress(); }
    void closeMobile() {
        session.cancelLaunch();
        if (tabs.selected!=null) session.close(tabs.selected);
    }
    String[] fileActions(double x,double y) { return files.context(x,y); }
    void fileAction(String action) { files.invokeContext(action); }
    String fileLabel(String action) { return tr(action); }
    String captureStatus() { return cord==null?"":cord.captureStatus(); }
    List<DesktopApp> mobileApps() { return session.available(); }
    void installations(java.util.function.Predicate<DesktopApp> filter) { session.installations(filter); }
    void openNotification(DesktopApp target) { if (target!=null) session.open(target); }
    void removed() {
        session.dispose();
    }
    private <T extends DesktopApp> T find(Class<T> type) {
        return catalog.stream().filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
    }
    void gallery(Runnable show) { files.gallery(show); }
    void openFiles() { session.open(find(pixelpc.client.apps.files.App.class)); }
    void toggleDesktop() { cancelDrag(); session.toggleDesktop(); }
    void showDesktop() { cancelDrag(); session.open(null); }
    void launch(int row) { session.launch(row); }

    void icon(GuiGraphicsExtractor g,DesktopApp app,float center,float top,float scale) {
        g.pose().pushMatrix();
        g.pose().translate(center,top).scale(scale,scale).translate(-11,0);
        g.fill(2,2,23,23,0x66000000);
        app.icon(g);
        g.pose().popMatrix();
    }

    private void arrow(GuiGraphicsExtractor g,int x,int y,int mx,int my,String symbol) {
        boolean hover=mx>=x && mx<x+16 && my>=y && my<y+16;
        g.fill(x,y,x+16,y+16,hover?0xff5964db:0xdd293150);
        g.text(font,symbol,x+5,y+4,WHITE,false);
    }

    private void strip(GuiGraphicsExtractor g,int mx,int my) {
        if (tabs.overflow()) {
            arrow(g,61,222,mx,my,"<");
            arrow(g,227,222,mx,my,">");
        }
        for (int i=tabs.first();i<tabs.end();i++) {
            DesktopApp app=tabs.at(i);
            int x=tabs.left(i);
            boolean active=tabs.selected==app;
            boolean hover=mx>=x && mx<x+AppTabs.SLOT && my>=220 && my<240;
            if (retro) Retro.bar(g,x,222,x+29,239,active?0xff16459c:hover?0xff94ceff:0xff5eabff,active?0xff275bb9:0xff2163ce);
            else if (active || hover) g.fill(x,221,x+28,240,hover?0xff47578b:0xff394670);
            icon(g,app,x+14,222,.65f);
            int inset=active?4:session.windows.contains(app)?7:11;
            g.fill(x+inset,237,x+28-inset,239,active?prefs.color():0xff818fb8);
            if (hover) {
                String title=font.plainSubstrByWidth(app.windowTitle(),190);
                int w=font.width(title)+12, left=Math.max(2,x+14-w/2);
                g.fill(left,200,left+w,217,0xff12182d);
                g.text(font,title,left+6,205,WHITE,false);
            }
        }
        if (!guest) Minetify.INSTANCE.taskbar(g,mx>=247 && mx<284 && my>=220);
    }

    boolean tabClick(double x,double y,boolean middle) {
        if (y<220 || y>=240) return false;
        int index=tabs.hit(x);
        if (index>=0) {
            DesktopApp app=tabs.at(index);
            if (middle) session.close(app);
            else if (tabs.selected==app) session.minimize();
            else session.open(app);
        } else if (!middle && tabs.overflow() && x>=61 && x<243) {
            session.open(tabs.cycle(x<77?-1:1));
        } else if (!guest && !middle && x>=247 && x<284) Minetify.INSTANCE.taskbarClick();
        return true;
    }

    void launcher(GuiGraphicsExtractor g,int mx,int my) {
        if (session.pages()>1) {
            arrow(g,75,54,mx,my,"<");
            arrow(g,123,54,mx,my,">");
            String count=session.pageLabel();
            g.text(font,count,107-font.width(count)/2,58,retro?Retro.INK:WHITE,false);
        }
        for (int i=0;i<session.rows();i++) {
            DesktopApp app=session.at(i);
            int height=retro?19:14,y=72+i*height;
            boolean hover=mx>=3 && mx<140 && my>=y && my<y+height;
            if (hover) g.fill(3,y,140,y+height,retro?Retro.BLUE:0xff293150);
            icon(g,app,15,y+(retro?2:1),retro?.67f:.52f);
            g.text(font,font.plainSubstrByWidth(app.title(),107),30,y+(retro?5:3),retro && !hover?Retro.INK:WHITE,false);
        }
    }

    boolean menuPageClick(double x,double y) {
        if (session.pages()==1 || y<54 || y>=70) return false;
        if (x>=75 && x<91) session.turn(-1);
        else if (x>=123 && x<139) session.turn(1);
        else return false;
        return true;
    }

    boolean pageScroll(double delta) {
        if (delta==0 || session.pages()==1) return false;
        session.turn(delta>0?-1:1);
        return true;
    }

    private boolean shortcuts() {
        return prefs.shortcuts && (tabs.selected==null || !session.frame(tabs.selected).maximized());
    }

    private String tr(String key) { return Component.translatable("gui.pixelpc.fs."+key).getString(); }
    private boolean exposed(double x,double y) {
        return session.hit(x,y)==null;
    }
    private void arrange() {
        var keys=new ArrayList<String>();
        for (var app:session.launchable()) keys.add(app.getClass().getName());
        if (desktop!=null) {
            keys.add(BIN);
            for (var item:desktop.list(0)) keys.add("#"+item.id());
        }
        grid.arrange(keys);
    }
    private void shortcut(GuiGraphicsExtractor g,String key,int x,int y) {
        String title;
        DesktopApp app=icons.get(key);
        if (BIN.equals(key)) {
            boolean full=!desktop.list(Drive.BIN).isEmpty();
            title=tr("bin");
            g.fill(x+22,y+5,x+36,y+17,0xffb4d5e5);
            g.fill(x+23,y+6,x+35,y+16,0xff385771);
            if (full) g.fill(x+24,y+8,x+34,y+15,0xfff5db94);
            for (int i=25;i<=33;i+=4) g.fill(x+i,y+6,x+i+1,y+16,0xffa4c6db);
            g.fill(x+20,y+2,x+38,y+4,0xffe1f2ff);
            g.fill(x+26,y,x+32,y+2,0xffd3e4f8);
        } else if (app!=null) {
            icon(g,app,x+29,y+1,.69f);
            title=app.title();
        } else {
            var e=desktop.get(Integer.parseInt(key.substring(1)));
            if (e==null) return;
            title=e.name();
            if (e.folder()) {
                g.fill(x+20,y+3,x+28,y+7,0xffec963c);
                g.fill(x+20,y+6,x+38,y+16,0xffffcc5b);
                g.fill(x+21,y+7,x+37,y+9,0xffffe593);
            } else {
                g.fill(x+23,y+1,x+35,y+16,0xfff2f8ff);
                g.fill(x+23,y+1,x+35,y+4,0xff74baf8);
                for (int j=6;j<15;j+=3) g.fill(x+25,y+j,x+33,y+j+1,0xff5187be);
            }
        }
        String label=font.width(title)>65?font.plainSubstrByWidth(title,56)+"…":title;
        g.pose().pushMatrix();
        g.pose().translate(x+29,y+19).scale(.84f,.84f);
        g.text(font,label,-font.width(label)/2,0,WHITE);
        g.pose().popMatrix();
    }
    private Drive.Entry dropFolder(int slot) {
        String key=grid.at(slot);
        if (grid.group() || desktop==null || desktop.readOnly() || !grid.dragging || grid.held==null || !grid.held.startsWith("#")
                || key==null || !key.startsWith("#") || key.equals(grid.held)) return null;
        var target=desktop.get(Integer.parseInt(key.substring(1)));
        return target!=null && target.folder()?target:null;
    }
    private void shortcuts(GuiGraphicsExtractor g,int mx,int my) {
        arrange();
        grid.move(mx,my);
        int hover=grid.hit(mx,my);
        int accent=prefs.color()&0xffffff;
        boolean groupDrag=grid.dragging && grid.group();
        boolean valid=groupDrag && exposed(mx,my) && grid.canPlace(hover);
        for (int i=grid.page*ShortcutGrid.COUNT;i<(grid.page+1)*ShortcutGrid.COUNT;i++) {
            String key=grid.at(i);
            int x=ShortcutGrid.x(i),y=ShortcutGrid.y(i);
            if (key!=null && grid.selected(key)) {
                g.fill(x,y,x+58,y+31,0x99000000|accent);
                g.fill(x,y+30,x+58,y+31,WHITE);
                if (groupDrag) {
                    int dest=grid.destination(i,hover);
                    if (dest>=0) {
                        int tx=ShortcutGrid.x(dest),ty=ShortcutGrid.y(dest);
                        g.fill(tx,ty,tx+58,ty+31,valid?0x9925c595:0x99e65066);
                    }
                }
            }
            if (!grid.selecting && !groupDrag && hover==i && (key!=null || grid.dragging) && exposed(mx,my))
                g.fill(x,y,x+58,y+31,dropFolder(i)!=null?0xaa20bb94:grid.dragging?0x9961adff:0x663d64b4);
            if (key!=null && !(grid.dragging && key.equals(grid.held))) shortcut(g,key,x,y);
        }
        if (grid.selecting && grid.dragging) {
            int l=grid.left,t=grid.top,r=grid.right,b=grid.bottom;
            g.fill(l,t,r,b,0x40000000|accent);
            int line=0xff000000|accent;
            g.fill(l,t,r,t+1,line);
            g.fill(l,b-1,r,b,line);
            g.fill(l,t,l+1,b,line);
            g.fill(r-1,t,r,b,line);
        }
        if (grid.count()>0) {
            String count="× "+grid.count();
            g.fill(62,203,72+font.width(count),216,0xdd142440);
            g.text(font,count,67,206,WHITE,false);
        }
        if (grid.pages()>1) {
            arrow(g,2,202,mx,my,"<");
            arrow(g,44,202,mx,my,">");
            String count=(grid.page+1)+"/"+grid.pages();
            g.text(font,count,31-font.width(count)/2,206,WHITE);
        }
    }
    private void activate(String key) {
        if (icons.containsKey(key)) { session.open(icons.get(key)); return; }
        if (desktop==null) return;
        if (BIN.equals(key)) {
            if (notes.drive()!=desktop) volume(desktop);
            files.folder(Drive.BIN);
            session.open(files);
            return;
        }
        var e=desktop.get(Integer.parseInt(key.substring(1)));
        if (e==null || desktop.trashed(e.id())) return;
        if (notes.drive()!=desktop) volume(desktop);
        if (e.folder()) { files.folder(e.id()); session.open(files); }
        else { desktop.select(e.id()); notes.documentChanged(); session.open(notes); }
    }
    void cancelDrag() {
        menuX=-1;
        grid.cancel();
        if (dragging!=null) dragging.finish(true);
        dragging=null;
    }
    Runnable personalize=()->{};
    private boolean explorerMenu;
    private int cursor;
    private static final int MENU_WIDTH=145, ROW_HEIGHT=18;

    private void popup(double x,double y,boolean explorer) {
        explorerMenu=explorer;
        cursor=-1;
        menuX=actions.length==0?-1:Math.clamp((int)x,0,423-MENU_WIDTH);
        menuY=Math.clamp((int)y,0,215-actions.length*ROW_HEIGHT);
    }
    private int menuRow(double x,double y) {
        if (x<menuX || x>=menuX+MENU_WIDTH || y<menuY+2) return -1;
        int row=(int)(y-menuY-2)/ROW_HEIGHT;
        return row<actions.length?row:-1;
    }
    private void desktopMenu(GuiGraphicsExtractor g,int mx,int my) {
        int bottom=menuY+4+actions.length*ROW_HEIGHT;
        g.fill(menuX,menuY,menuX+MENU_WIDTH,bottom,0xff5b7193);
        g.fill(menuX+1,menuY+1,menuX+MENU_WIDTH-1,bottom-1,0xff172338);
        int selected=cursor<0?menuRow(mx,my):cursor;
        for (int i=0;i<actions.length;i++) {
            int y=menuY+2+i*ROW_HEIGHT;
            if (selected==i) g.fill(menuX+2,y,menuX+MENU_WIDTH-2,y+ROW_HEIGHT,0xff35579c);
            boolean danger=actions[i].equals("delete") || actions[i].equals("clear");
            g.text(font,tr(actions[i]),menuX+8,y+5,danger?0xffffa0ad:WHITE,false);
        }
    }
    private void choose(int index) {
        menuX=-1;
        if (index<0) return;
        String action=actions[index];
        if (explorerMenu) { files.invokeContext(action); return; }
        switch (action) {
            case "open" -> activate(contextKey);
            case "title" -> session.open(files);
            case "tasks" -> tasks.show();
            case "customize" -> personalize.run();
            case "compact" -> grid.compact();
            case "selectPage" -> grid.selectPage();
            case "hideIcons","showIcons" -> {
                grid.deselect();
                prefs.shortcuts=!prefs.shortcuts;
                if (!guest) prefs.save();
            }
            case "closeApp" -> session.close(icons.get(contextKey));
            case "minApp" -> session.minimize();
            default -> {
                if (desktop==null || files.copying()) return;
                session.open(files);
                if (notes.drive()!=desktop) volume(desktop);
                if (action.equals("clear")) { files.folder(Drive.BIN); files.invokeContext(action); }
                else files.desktopAction(contextKey==null?0:Integer.parseInt(contextKey.substring(1)),action);
            }
        }
    }

    private boolean canPreview() {
        return cord!=null && tabs.contains(cord) && tabs.selected!=cord && menuX<0 && dragging==null && !grid.captured();
    }
    boolean previewHit(double x,double y) {
        return canPreview() && cord.previewHit(x,y);
    }
    void restorePreview() {
        cord.restoreVideo();
        session.open(cord);
    }
    void drawPreview(GuiGraphicsExtractor g,int mx,int my) {
        if (canPreview()) cord.drawPreview(g,mx,my);
    }

    void render(GuiGraphicsExtractor g,int mx,int my) {
        if (shortcuts()) shortcuts(g,mx,my);
        DesktopApp hover=menuX<0 && dragging==null && !grid.captured()?session.hit(mx,my):null;
        int first=0;
        for (int i=session.windows.size()-1;i>=0;i--) {
            if (session.frame(session.windows.get(i)).maximized()) { first=i; break; }
        }
        for (int i=first;i<session.windows.size();i++) {
            var app=session.windows.get(i);
            g.nextStratum();
            var frame=session.frame(app);
            float progress=prefs.animations?frame.reveal(System.nanoTime()):1f;
            if (progress<1) {
                var b=frame.box;
                int inset=(int)((1-progress)*b.w()/5);
                g.enableScissor(b.x()+inset,b.y(),b.right()-inset,b.y()+17+(int)((b.h()-17)*progress));
            }
            window(g,app,app==hover?mx:-1,app==hover?my:-1);
            if (progress<1) g.disableScissor();
        }
        g.nextStratum();
        if (dragging!=null && dragging.preview()!=null) {
            var b=dragging.preview();
            g.fill(b.x(),b.y(),b.right(),b.bottom(),0x664082ff);
            g.fill(b.x(),b.y(),b.right(),b.y()+2,0xff80cbff);
        }
        strip(g,mx,my);
        if (session.loading()!=null) {
            int progress=session.progress();
            g.fill(94,180,330,211,0xff122039);
            g.fill(100,203,324,206,0xff405273);
            g.fill(100,203,100+224*progress/100,206,0xff78ffd1);
            g.text(font,font.plainSubstrByWidth(session.loading().title(),116),101,188,WHITE,false);
            String label=progress+"%  ·  "+session.limit()+"  ·  Esc";
            g.text(font,label,323-font.width(label),188,0xff9ce4ff,false);
        }
        if (grid.dragging && grid.held!=null) shortcut(g,grid.held,mx-29,my-10);
        if (menuX>=0) { g.nextStratum(); desktopMenu(g,mx,my); return; }
        if (diskError || grid.failed || session.layout.failed) g.text(font,tr("error"),70,205,0xffffa3a3);
        else if (desktop!=null && desktop.shared() && tabs.selected==null) {
            String status=tr(desktop.readOnly()?"readonly":"public");
            g.text(font,status,416-font.width(status),205,0xffe4ecff);
        }
    }

    private void window(GuiGraphicsExtractor g,DesktopApp app,int mx,int my) {
        var frame=session.frame(app);
        var b=frame.box;
        int l=b.x(),r=b.right(),t=b.y(),bottom=b.bottom();
        boolean active=tabs.selected==app;
        if (!frame.maximized()) g.fill(l+2,t+3,Math.min(424,r+2),Math.min(220,bottom+3),0x55030a19);
        if (retro) Retro.frame(g,l,t,r,bottom,active,mx,my);
        else {
            g.fill(l,t,r,bottom,active?0xff233658:0xff1a2132);
            g.fill(l,t,r,t+1,active?prefs.color():0xff485674);
        }
        icon(g,app,l+12,t+3,.52f);
        g.text(font,font.plainSubstrByWidth(app.windowTitle(),b.w()-88),l+24,t+5,active?WHITE:0xffa8b3ca,false);
        if (!retro && frame.title(mx,my) && mx>=r-60) {
            int left=r-60+(mx-r+60)/20*20;
            g.fill(left,t+1,left+20,t+17,left==r-20?0xffbd405a:0xff425b82);
        }
        g.fill(r-54,t+11,r-46,t+12,WHITE);
        if (frame.maximized()) {
            g.fill(r-32,t+4,r-25,t+10,WHITE);
            g.fill(r-31,t+5,r-26,t+9,0xff233658);
        }
        int shift=frame.maximized()?1:0;
        g.fill(r-34,t+5+shift,r-26,t+12+shift,WHITE);
        g.fill(r-33,t+6+shift,r-27,t+11+shift,retro?Retro.BLUE:0xff233658);
        for (int i=0;i<7;i++) {
            g.fill(r-14+i,t+5+i,r-12+i,t+6+i,WHITE);
            g.fill(r-8-i,t+5+i,r-6-i,t+6+i,WHITE);
        }
        g.fill(l+2,t+17,r-2,bottom-2,app.background());
        boolean inside=frame.content(mx,my);
        g.enableScissor(l+2,t+17,r-2,bottom-2);
        g.pose().pushMatrix();
        try {
            g.pose().translate(l+2,t+17).scale(frame.scaleX(),frame.scaleY()).translate(-frame.origin,-21);
            app.render(g,inside?(int)frame.localX(mx):-1,inside?(int)frame.localY(my):-1);
        } finally {
            g.pose().popMatrix();
            g.disableScissor();
        }
        if (!frame.maximized()) {
            int color=frame.grip(mx,my)||dragging==frame?0xff80deff:0xff7287ab;
            for (int i=0;i<3;i++) g.fill(r-8+i*2,bottom-3-i*2,r-6+i*2,bottom-1-i*2,color);
        }
    }

    void click(double x,double y,boolean twice) {
        if (menuX>=0) {
            choose(menuRow(x,y));
            return;
        }
        if (tabClick(x,y,false)) return;
        if (shortcuts() && exposed(x,y)) {
            arrange();
            if (grid.pages()>1 && y>=202 && y<218 && x>=2 && x<60) {
                if (x<18) grid.turn(-1);
                else if (x>=44) grid.turn(1);
            } else grid.press(x,y);
            return;
        }
        var app=session.hit(x,y);
        if (app==null) return;
        session.open(app);
        var f=session.frame(app);
        f.settle();
        if (f.title(x,y)) {
            int right=f.box.right();
            if (x>=right-20) session.close(app);
            else if (x>=right-40) { f.toggle(); session.remember(app); }
            else if (x>=right-60) session.minimize();
            else if (twice) { f.toggle(); session.remember(app); }
            else begin(f,WindowFrame.MOVE,x,y);
        } else if (f.grip(x,y)) begin(f,WindowFrame.SIZE,x,y);
        else if (f.content(x,y)) {
            captures[0]=app;
            app.click(f.localX(x),f.localY(y));
        }
    }
    private void begin(WindowFrame frame,int mode,double x,double y) {
        dragging=frame;
        frame.begin(mode,x,y);
    }

    boolean scroll(double x,double y,double delta) {
        if (dragging!=null || menuX>=0) return true;
        if (tabs.hit(x)>=0 && y>=220 && y<240 && delta!=0) {
            session.open(tabs.cycle(delta>0?-1:1));
            return true;
        }
        if (shortcuts() && exposed(x,y) && grid.pages()>1 && !grid.dragging) {
            grid.turn(delta>0?-1:1);
            return true;
        }
        var app=session.hit(x,y);
        if (app==null) return false;
        var f=session.frame(app);
        return f.content(x,y) && app.scroll(f.localX(x),f.localY(y),delta);
    }

    boolean press(double x,double y,int button) {
        if (button==1 && x>=0 && x<424 && exposed(x,y) && y>=0 && y<220) {
            grid.cancel();
            arrange();
            contextKey=shortcuts()?grid.at(grid.hit(x,y)):null;
            var items=new ArrayList<String>();
            boolean writable=desktop!=null && !desktop.readOnly() && !files.copying();
            if (contextKey==null) {
                if (writable) {
                    items.add("file");
                    items.add("folder");
                    if (files.hasPaste(desktop)) items.add("paste");
                }
                items.add("title");
                if (shortcuts()) items.addAll(List.of("selectPage","compact"));
                items.add(prefs.shortcuts?"hideIcons":"showIcons");
                items.add("tasks");
                items.add("customize");
            } else {
                items.add("open");
                var target=icons.get(contextKey);
                if (target!=null && tabs.contains(target)) {
                    if (tabs.selected==target) items.add("minApp");
                    items.add("closeApp");
                } else if (BIN.equals(contextKey)) {
                    if (writable && !desktop.list(Drive.BIN).isEmpty()) items.add("clear");
                } else if (contextKey.startsWith("#") && !files.copying()) {
                    var entry=desktop.get(Integer.parseInt(contextKey.substring(1)));
                    if (entry!=null && !entry.folder()) items.add("copy");
                    if (writable) items.addAll(List.of("cut","rename","delete"));
                }
            }
            actions=items.toArray(String[]::new);
            popup(x,y,false);
            return true;
        }
        menuX=-1;
        var app=session.hit(x,y);
        if (app==null || button<0 || button>=captures.length) return false;
        session.open(app);
        var f=session.frame(app);
        if (!f.content(x,y)) return true;
        if (button==1 && app==files) {
            actions=files.context(f.localX(x),f.localY(y));
            popup(x,y,true);
            return true;
        }
        if (!app.press(f.localX(x),f.localY(y),button)) return false;
        captures[button]=app;
        return true;
    }
    boolean drag(double x,double y) {
        if (grid.captured()) { grid.move(x,y); return true; }
        if (captures[0]==notes && tabs.contains(notes)) {
            var frame=session.frame(notes);
            notes.move(frame.localX(x),frame.localY(y));
            return true;
        }
        if (dragging==null) return false;
        dragging.drag(x,y);
        return true;
    }
    void move(double x,double y) {
        if (dragging!=null) { dragging.drag(x,y); return; }
        var app=session.hit(x,y);
        if (menuX>=0) { cursor=-1; return; }
        if (app==null || grid.captured()) return;
        var f=session.frame(app);
        if (f.content(x,y)) app.move(f.localX(x),f.localY(y));
    }
    void release(double x,double y,int button) {
        if (button==0 && dragging!=null) {
            dragging.drag(x,y);
            dragging.finish(false);
            session.remember(tabs.selected);
            dragging=null;
            return;
        }
        if (button==0 && grid.selecting) { grid.release(x,y); return; }
        if (button==0 && grid.held!=null) {
            if (!exposed(x,y)) { grid.cancel(); return; }
            grid.move(x,y);
            var target=dropFolder(grid.hit(x,y));
            if (target!=null) {
                int id=Integer.parseInt(grid.held.substring(1));
                grid.cancel();
                var item=desktop.get(id);
                if (item==null) return;
                desktop.save();
                String result=desktop.dirty?"error":desktop.put(id,target.id(),item.name(),item.folder());
                notifications.post("Mine-OS",result.isEmpty()?tr("moved")+" "+target.name():tr(result),files);
                return;
            }
            if (!grid.group() && grid.dragging && grid.held.startsWith("#") && BIN.equals(grid.at(grid.hit(x,y)))) {
                int id=Integer.parseInt(grid.held.substring(1));
                grid.cancel();
                if (desktop!=null && !desktop.readOnly()) {
                    session.open(files);
                    if (notes.drive()!=desktop) volume(desktop);
                    files.desktopAction(id,"delete");
                }
                return;
            }
            String key=grid.release(x,y);
            if (key!=null) activate(key);
            return;
        }
        if (button<0 || button>=captures.length) return;
        var app=captures[button];
        captures[button]=null;
        if (app!=null && tabs.contains(app)) {
            var f=session.frame(app);
            app.release(f.localX(x),f.localY(y),button);
        }
    }
    boolean type(String input) { return menuX>=0 || tabs.selected!=null && tabs.selected.type(input); }
    boolean keyUp(KeyEvent e) { return tabs.selected!=null && tabs.selected.keyUp(e); }

    boolean key(KeyEvent e) {
        if (menuX>=0) {
            switch (e.key()) {
                case 256 -> menuX=-1;
                case 264 -> cursor=(cursor+1)%actions.length;
                case 265 -> cursor=cursor<=0?actions.length-1:cursor-1;
                case 257,335 -> choose(cursor);
            }
            return true;
        }
        if (e.key()==256 && session.cancelLaunch()) return true;
        if (e.key()==256 && (menuX>=0 || grid.captured() || dragging!=null)) { cancelDrag(); return true; }
        if (e.key()==256 && grid.count()>0 && tabs.selected==null) { grid.deselect(); return true; }
        menuX=-1;
        if ((e.modifiers()&2)!=0) {
            if (session.dock(e.key())) return true;
            if (e.key()==258 && tabs.size()>0) { session.open(tabs.cycle((e.modifiers()&1)==0?1:-1)); return true; }
            if (e.key()==87 && tabs.selected!=null) { session.close(tabs.selected); return true; }
            if (e.key()==84) { showDesktop(); return true; }
        }
        if (tabs.selected==null) return false;
        if (tabs.selected.key(e)) return true;
        if (e.key()==256) { session.minimize(); return true; }
        return false;
    }
}
