package pixelpc.client.cinema;

import io.netty.buffer.ByteBuf;
import java.net.URI;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import pixelpc.cinema.CinemaMessage;
import pixelpc.cinema.CinemaServer;
import pixelpc.cinema.CinemaState;

// The control window of a projector: the page with its controls on the left, the settings on the
// right. Closing it changes nothing: the show, the page and its sound go on.
public final class ProjectorScreen extends Screen {
    // What this player sees and may do right now.
    enum Mode { OFF, EMPTY, PRIVATE, STARTING, LIVE, SUSPENDED, WATCH }
    private static final Set<String> REASONS=Set.of("stopped","off","removed","restarted","handover","hostLeft","noScreen");
    private static final double REACH=68;

    final BlockPos pos;
    final PanelUi ui=new PanelUi();
    final CinemaClient client=CinemaClient.INSTANCE;
    final PanelView view=new PanelView(this);
    final PanelPages pages=new PanelPages(this);
    Screening screening;
    Mode mode=Mode.OFF;
    // The text field that gets the keyboard, or null.
    PanelField field;
    private boolean pointer;
    private String toast="";
    private boolean bad;
    private long toastUntil,ended;
    // What happens after the player has read how a show works.
    private Runnable agreed;
    private record Slow(long sent,Runnable next) {}
    private final Map<String,Slow> slow=new LinkedHashMap<>();

    ProjectorScreen(BlockPos pos) { super(Component.translatable("block.pixelpc.projector")); this.pos=pos.immutable(); }
    static Component tr(String key) { return Component.translatable("gui.pixelpc.cinema."+key); }
    static String t(String key,Object... args) { return Notices.tr("ui."+key,args); }

    // ---------------------------------------------------------------- window

    @Override public void added() {
        super.added();
        client.panel=pos;
        client.status=null;
        client.found=null;
        screening=client.screen(pos);
        if (screening!=null) ended=screening.endedAt;
        CinemaClient.send(CinemaMessage.PANEL,pos,b->b.writeBoolean(true));
    }
    @Override public void removed() {
        for (var s:slow.values()) if (s.next!=null) s.next.run();
        slow.clear();
        view.blur();
        if (pos.equals(client.panel)) client.panel=null;
        CinemaClient.send(CinemaMessage.PANEL,pos,b->b.writeBoolean(false));
        super.removed();
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void tick() {
        screening=client.screen(pos);
        if (minecraft.player==null || screening==null || !near()) { onClose(); return; }
        if (screening.endedAt!=ended) {
            ended=screening.endedAt;
            if (REASONS.contains(screening.ended)) say(Notices.tr("ended."+screening.ended),!screening.ended.equals("stopped") && !screening.ended.equals("off") && !screening.ended.equals("handover"));
        }
        view.tick();
    }
    private boolean near() {
        var at=minecraft.player.position();
        var area=screening.area();
        return pos.closerToCenterThan(at,REACH) || area!=null && area.center().closerThan(at,REACH);
    }

    // ---------------------------------------------------------------- state

    CinemaState state() { return screening.state(); }
    HostShow own() { var h=client.hostAt(pos); return h!=null && h.opened()?h:null; }
    boolean mayRun() {
        var s=client.status;
        return s!=null?s.mayRun():state().owner==null || state().mayRun(minecraft.player.getUUID());
    }
    boolean mayManage() {
        var s=client.status;
        return s!=null?s.mayManage():state().owner==null || minecraft.player.getUUID().equals(state().owner);
    }
    // Another player shows something here now.
    boolean foreign() { return state().stream!=0 && !minecraft.player.getUUID().equals(state().host); }
    private Mode now() {
        var h=own();
        if (h!=null) return switch (h.phase()) {
            case LIVE -> Mode.LIVE;
            case STARTING -> Mode.STARTING;
            case SUSPENDED -> Mode.SUSPENDED;
            default -> Mode.PRIVATE;
        };
        if (state().stream!=0) return Mode.WATCH;
        return screening.projector.on()?Mode.EMPTY:Mode.OFF;
    }

    // ---------------------------------------------------------------- actions

    void set(byte key,Consumer<ByteBuf> value) { CinemaClient.set(pos,key,value); }
    // For sliders: at most five messages a second, and the last value always arrives.
    void slowly(String id,Runnable send) {
        long now=Clock.now();
        var old=slow.get(id);
        if (old!=null && now-old.sent<200) { slow.put(id,new Slow(old.sent,send)); return; }
        slow.put(id,new Slow(now,null));
        send.run();
    }
    void flush(String id) {
        var s=slow.get(id);
        if (s==null || s.next==null) return;
        slow.put(id,new Slow(Clock.now(),null));
        s.next.run();
    }
    void power(boolean on) {
        ui.hold("power",on?1:0);
        set(CinemaServer.POWER,b->b.writeBoolean(on));
    }
    boolean powered() { return ui.shown("power",screening.projector.on()?1:0)==1; }

    void open(String text) {
        if (text.isBlank()) return;
        String url=Address.resolve(text);
        view.ask(url);
        if (own()!=null || mode==Mode.WATCH) client.input(pos,Input.open(url));
        else {
            var error=client.openPage(pos,url,0);
            if (error!=null) notice(error); else view.address.set("");
        }
    }
    // The first broadcast of a player starts with an explanation of what the others will see.
    void consented(Runnable action) {
        if (client.prefs().consent) action.run(); else { focus(null); agreed=action; }
    }
    void goLive() { consented(()->client.goLive(pos,0)); }
    private void accept(CinemaClient.Offer offer) {
        client.offer=null;
        var error=client.openPage(offer.pos(),offer.url(),offer.second());
        if (error!=null) { notice(error); return; }
        client.goLive(offer.pos(),offer.show());
        if (!offer.pos().equals(pos)) minecraft.setScreen(new ProjectorScreen(offer.pos()));
    }

    // An answer of the server.
    void notice(String key) {
        // The show cannot start before the player has read who will see the page.
        if (key.equals("consent") && !client.prefs().consent && own()!=null) { goLive(); return; }
        say(tr(key).getString(),!key.equals("screenLinked") && !key.equals("speakerLinked"));
    }
    // The guests may use this browser until the show ends or the host changes their mind.
    void share(boolean on) {
        ui.hold("share",on?1:0);
        client.share(pos,on);
    }
    boolean shared() { return ui.shown("share",state().shared?1:0)==1; }
    void say(String text,boolean problem) {
        toast=text;
        bad=problem;
        toastUntil=Clock.now()+4500;
    }
    void focus(PanelField next) {
        if (next!=null) view.blur();
        field=next;
    }

    // ---------------------------------------------------------------- picture

    @Override public void extractBackground(GuiGraphicsExtractor g,int x,int y,float dt) {}
    @Override public void extractRenderState(GuiGraphicsExtractor g,int x,int y,float dt) {
        screening=client.screen(pos);
        if (screening==null || minecraft.player==null) return;
        if (!pointer) { ui.mouse(x,y); pointer=true; }
        for (var id:slow.keySet().toArray(String[]::new)) if (Clock.now()-slow.get(id).sent>=200) flush(id);
        screening.update(client,System.nanoTime());
        mode=now();
        ui.begin(g);
        boolean dialog=agreed!=null || client.offer!=null;
        ui.locked=dialog;
        if (view.full && (mode==Mode.OFF || mode==Mode.EMPTY)) view.full=false;
        if (view.full) view.drawFull();
        else {
            ui.rect(0,0,ui.width,ui.height,PanelUi.BACK);
            header();
            int side=Math.clamp(ui.width-24-(int)((ui.height-108)*16/9.0),190,240);
            view.draw(8,33,ui.width-24-side,ui.height-41);
            pages.draw(ui.width-8-side,33,side,ui.height-41);
        }
        toast();
        if (dialog) {
            ui.g.nextStratum();
            ui.rect(0,0,ui.width,ui.height,0xb0050812);
            ui.locked=false;
            if (agreed!=null) consent(); else offer(client.offer);
        }
        ui.end();
    }

    private void header() {
        ui.rect(0,0,ui.width,27,PanelUi.CARD);
        ui.rect(0,27,ui.width,.6,PanelUi.LINE);
        ui.icon(PanelUi.Icon.PROJECTOR,8,6,15,mode==Mode.LIVE?PanelUi.RED:PanelUi.AQUA);
        int x=ui.width-8-19;
        ui.symbol("close",x,4,19,PanelUi.Icon.CLOSE,t("close"),PanelUi.TEXT,true,this::onClose);
        x-=2;
        if (mayRun()) {
            x-=19;
            boolean on=powered();
            ui.symbol("power",x,4,19,PanelUi.Icon.POWER,on?t("powerOff"):t("powerOn"),on?PanelUi.GREEN:PanelUi.MUTED,true,()->power(!powered()));
        }
        x-=6;
        int least=8+20+130;
        var h=own();
        switch (mode) {
            case LIVE -> {
                x=action(x,least,"stop",PanelUi.Icon.CLOSE,t("stop"),PanelUi.Kind.DANGER,true,()->client.stopLive(pos));
                boolean held=h.held() && !h.secret();
                x=action(x,least,"hold",held?PanelUi.Icon.EYE:PanelUi.Icon.HIDE,held?t("unhold"):t("hold"),PanelUi.Kind.NORMAL,true,()->{ var s=own(); if (s!=null) s.hold(!(s.held() && !s.secret())); });
            }
            case PRIVATE -> {
                if (foreign()) x=action(x,least,"live",PanelUi.Icon.LIVE,t("goLive"),PanelUi.Kind.PRIMARY,false,()->{});
                else if (mayRun()) x=action(x,least,"live",PanelUi.Icon.LIVE,t("goLive"),PanelUi.Kind.PRIMARY,state().screen!=null,this::goLive);
            }
            case STARTING -> x=action(x,least,"live",PanelUi.Icon.LIVE,t("starting"),PanelUi.Kind.PRIMARY,false,()->{});
            case WATCH -> { if (mayRun()) x=action(x,least,"stop",PanelUi.Icon.CLOSE,t("stop"),PanelUi.Kind.DANGER,true,()->client.stopLive(pos)); }
            default -> {}
        }
        String title=getTitle().getString();
        int room=x-34,name=Math.min(ui.width(title,true),room);
        ui.label(title,28,10,room,PanelUi.WHITE,true);
        room-=name+8;
        var status=client.status;
        String text=switch (mode) {
            case OFF -> t("state.off");
            case EMPTY -> t("state.ready");
            case PRIVATE -> t("state.private");
            case STARTING -> t("starting");
            case SUSPENDED -> t("state.suspended");
            case LIVE -> h.held()?t("state.held"):t("state.live")+(status!=null && status.live()?" "+clock(status.seconds()):"");
            case WATCH -> t("state.watch",PanelUi.clean(state().hostName));
        };
        int color=switch (mode) { case LIVE -> h.held()?PanelUi.AMBER:PanelUi.RED; case WATCH -> PanelUi.VIOLET; case PRIVATE,STARTING,SUSPENDED -> PanelUi.AMBER; case EMPTY -> PanelUi.GREEN; default -> PanelUi.MUTED; };
        if (room<30) return;
        int w=Math.min(room,ui.width(text,false)+19),left=28+name+8;
        ui.frame(left,6,w,15,7.5,PanelUi.mix(PanelUi.CARD,color,.55),PanelUi.mix(PanelUi.CARD,color,.18));
        double pulse=mode==Mode.LIVE && !h.held()?.55+.45*Math.cos(Clock.now()%1600/1600.0*Math.PI*2):1;
        ui.round(left+6,11,5,5,2.5,PanelUi.mix(PanelUi.CARD,color,pulse));
        ui.label(text,left+14,9,w-18,PanelUi.WHITE,false);
    }
    // Places a button to the left of x. On a narrow window only its symbol remains.
    private int action(int x,int least,String id,PanelUi.Icon icon,String text,PanelUi.Kind kind,boolean enabled,Runnable click) {
        int w=ui.buttonWidth(icon,text,kind);
        if (x-w<least) { w=22; if (ui.hover(x-w,4,w,19)) ui.tip(text); text=""; }
        ui.button(id,x-w,4,w,19,icon,text,kind,enabled,click);
        return x-w-4;
    }
    static String clock(int seconds) {
        int h=seconds/3600,m=seconds/60%60,s=seconds%60;
        return (h>0?h+":"+(m<10?"0":""):"")+m+":"+(s<10?"0":"")+s;
    }

    private void toast() {
        long left=toastUntil-Clock.now();
        if (left<=0) return;
        double a=Math.min(1,left/300.0);
        int max=Math.min(360,ui.width-40),w=Math.min(max,ui.width(toast,false)+32),lines=ui.lines(toast,w-30),h=lines+11,x=(ui.width-w)/2,y=ui.height-h-4;
        ui.g.nextStratum();
        ui.frame(x,y,w,h,5,PanelUi.alpha(bad?PanelUi.RED:PanelUi.AQUA,a),PanelUi.alpha(0xff0a101d,a));
        ui.icon(bad?PanelUi.Icon.WARNING:PanelUi.Icon.CHECK,x+8,y+(h-10)/2.0,10,PanelUi.alpha(bad?0xffff8d90:PanelUi.AQUA,a));
        if (a>.1) ui.wrap(toast,x+23,y+6,w-30,PanelUi.alpha(PanelUi.WHITE,a));
    }

    // ---------------------------------------------------------------- questions

    private static final PanelUi.Icon[] POINT_ICONS={PanelUi.Icon.EYE,PanelUi.Icon.GLOBE,PanelUi.Icon.LOCK,PanelUi.Icon.CLOSE};
    private void consent() {
        String[] points={t("consent.seen"),t("consent.profile"),t("consent.passwords"),t("consent.stop")};
        int w=Math.min(360,ui.width-24),inner=w-52,h=66;
        for (var p:points) h+=ui.lines(p,inner)+7;
        int x=(ui.width-w)/2,y=Math.max(4,(ui.height-h)/2);
        ui.frame(x,y,w,h,7,PanelUi.LINE,PanelUi.CARD);
        ui.heading(t("consent.title"),ui.width/2,y+13,w-24,PanelUi.WHITE);
        int at=y+36;
        for (int i=0;i<points.length;i++) {
            ui.icon(POINT_ICONS[i],x+18,at-1,11,PanelUi.AQUA);
            at+=ui.wrap(points[i],x+38,at,inner,PanelUi.TEXT)+7;
        }
        int half=(w-36)/2;
        ui.button("consent.no",x+14,at+1,half-20,20,null,t("cancel"),PanelUi.Kind.NORMAL,true,()->agreed=null);
        ui.button("consent.yes",x+22+half-20,at+1,w-36-half+20,20,PanelUi.Icon.LIVE,t("consent.yes"),PanelUi.Kind.PRIMARY,true,()->{
            var next=agreed;
            agreed=null;
            client.prefs().consent=true;
            client.prefs().save();
            next.run();
        });
    }
    private void offer(CinemaClient.Offer offer) {
        String text=t("offer.text",host(offer.url()));
        int w=Math.min(330,ui.width-24),lines=ui.lines(text,w-40),h=lines+88,x=(ui.width-w)/2,y=(ui.height-h)/2;
        ui.frame(x,y,w,h,7,PanelUi.LINE,PanelUi.CARD);
        ui.round(x+w/2.0-12,y+10,24,24,12,0xff17384a);
        ui.icon(PanelUi.Icon.HAND,x+w/2.0-7,y+15,14,PanelUi.AQUA);
        ui.center(t("offer.title",PanelUi.clean(offer.from())),ui.width/2,y+40,w-24,PanelUi.WHITE,true);
        ui.wrapCentered(text,ui.width/2,y+54,w-40,PanelUi.TEXT);
        int half=(w-36)/2,at=y+h-28;
        long left=Math.max(0,(offer.until()-Clock.now())/1000);
        ui.button("offer.no",x+14,at,half,20,null,t("offer.no")+" · "+left,PanelUi.Kind.NORMAL,true,()->client.offer=null);
        ui.button("offer.yes",x+22+half,at,half,20,PanelUi.Icon.CHECK,t("offer.yes"),PanelUi.Kind.PRIMARY,true,()->consented(()->accept(offer)));
    }
    static String host(String url) {
        try { var h=URI.create(url).getHost(); if (h!=null) return h.startsWith("www.")?h.substring(4):h; }
        catch (IllegalArgumentException unusual) { /* Shown as it is. */ }
        return PanelUi.clean(url);
    }

    // ---------------------------------------------------------------- mouse and keyboard

    @Override public void mouseMoved(double x,double y) {
        ui.mouse(x,y);
        pointer=true;
        if (ui.sliding()) ui.drag(); else if (!busy()) view.moved();
    }
    private boolean busy() { return agreed!=null || client.offer!=null; }
    @Override public boolean mouseClicked(MouseButtonEvent e,boolean twice) {
        if (screening==null) return true;
        ui.mouse(e.x(),e.y());
        view.touched();
        var before=field;
        if (e.button()==0) {
            field=null;
            if (ui.press()) { if (field==null && before!=null && before==pages.invite) field=before; view.blurUnlessPage(); return true; }
        }
        if (busy()) return true;
        field=null;
        if (!view.press(e.button())) view.blur();
        return true;
    }
    @Override public boolean mouseDragged(MouseButtonEvent e,double dx,double dy) { mouseMoved(e.x(),e.y()); return true; }
    @Override public boolean mouseReleased(MouseButtonEvent e) {
        ui.mouse(e.x(),e.y());
        if (e.button()==0) ui.release();
        view.release(e.button());
        return true;
    }
    @Override public boolean mouseScrolled(double x,double y,double across,double amount) {
        ui.mouse(x,y);
        if (busy()) return true;
        if (!view.wheel(amount) && !view.full) pages.wheel(amount);
        return true;
    }
    @Override public boolean keyPressed(KeyEvent e) {
        if (screening==null) { onClose(); return true; }
        int key=e.key();
        if (agreed!=null || client.offer!=null) {
            if (e.isEscape()) { if (agreed!=null) agreed=null; else client.offer=null; }
            return true;
        }
        if (key==76 && e.hasControlDownWithQuirk()) { view.address(); return true; }
        if (field!=null) {
            if (e.isEscape()) { field=null; return true; }
            if (key==257 || key==335) {
                var from=field;
                field=null;
                if (from==pages.invite) pages.send(); else { open(from.text()); view.enter(); }
                return true;
            }
            field.key(e);
            return true;
        }
        if (e.isEscape()) { if (view.full) view.full=false; else onClose(); return true; }
        view.key(true,e);
        return true;
    }
    @Override public boolean keyReleased(KeyEvent e) {
        if (screening!=null && !busy() && field==null) view.key(false,e);
        return true;
    }
    @Override public boolean charTyped(CharacterEvent e) {
        if (busy() || screening==null) return true;
        if (field!=null) field.type(e.codepointAsString()); else view.type(e.codepointAsString());
        return true;
    }
}
