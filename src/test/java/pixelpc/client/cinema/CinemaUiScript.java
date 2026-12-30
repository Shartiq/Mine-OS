package pixelpc.client.cinema;

import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import pixelpc.cinema.CinemaState;

// Opens the control panel of a running cinema, uses it with real clicks and keys, and takes a
// screenshot of every page. With -Case small the same pages are shown in a small window.
final class CinemaUiScript {
    private final CinemaWorldTest t;
    private final CinemaScripts room;
    private final CinemaClient client=CinemaClient.INSTANCE;
    private final Minecraft mc=Minecraft.getInstance();
    private final boolean small=System.getProperty("pixelpc.cinemaCase","").equals("small");

    CinemaUiScript(CinemaWorldTest t,CinemaScripts room) { this.t=t; this.room=room; net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents.END_MAIN.register(c->frames++); }

    // The game may run several ticks between two pictures. The controls exist only after a picture.
    private int frames;
    private void step(String name,int ticks,Runnable action) {
        int[] now={0,0};
        t.step(name,()->{ now[0]=ticks; now[1]=frames; action.run(); },()->--now[0]<=0 && frames>=now[1]+3,ticks+200);
    }
    private void step(String name,Runnable action,BooleanSupplier done,int limit) { t.step(name,action,done,limit); }

    // ---------------------------------------------------------------- hands

    private ProjectorScreen panel() { return (ProjectorScreen)mc.screen; }
    private CinemaState state() { return room.screen().state(); }
    private void press(double x,double y,int button) {
        var e=new MouseButtonEvent(x,y,new MouseButtonInfo(button,0));
        panel().mouseMoved(x,y);
        panel().mouseClicked(e,false);
        if (panel()!=null) panel().mouseReleased(e);
    }
    private void click(String id) { click(id,.5); }
    private void click(String id,double across) {
        var at=panel().ui.place(id,across);
        if (at==null) { t.check(false,"there is a control \""+id+"\""); return; }
        press(at[0],at[1],0);
    }
    private void type(String text) { text.codePoints().forEach(c->panel().charTyped(new CharacterEvent(c))); }
    private void key(int key,int modifiers) {
        var e=new KeyEvent(key,0,modifiers);
        panel().keyPressed(e);
        if (panel()!=null) panel().keyReleased(e);
    }
    // A place on the page, in the 1280 x 720 units of the browser.
    private void page(double x,double y) {
        var at=panel().ui.outside(panel().view.left()+panel().view.width()*x/1280,panel().view.top()+panel().view.height()*y/720);
        press(at[0],at[1],0);
    }
    private void shot(String name) { step("before "+name,3,()->{}); step("shot "+name,2,()->t.shot((small?"small-":"ui-")+name)); }
    private void wait(String what,Runnable action,BooleanSupplier done) { step(what,action,done,100); step(what+" ok",1,()->t.check(done.getAsBoolean(),what)); }
    private void tab(String name) { step("tab "+name,4,()->click("tab."+name)); }
    private void open() { step("panel",10,()->mc.setScreen(new ProjectorScreen(CinemaWorldTest.PROJECTOR))); }
    private void go(String page) {
        step("address "+page,3,()->{ key(76,2); type(t.page(page)); });
        step("enter "+page,60,()->key(257,0));
    }

    // ---------------------------------------------------------------- script

    void run() {
        room.build();
        step("no consent yet",1,()->{ client.prefs().consent=false; client.prefs().muted=false; });
        open();
        shot("01-off");
        wait("the round button turns the projector on",()->click("off.power"),()->room.screen().projector.on());
        step("warm",30,()->{});
        step("address field",3,()->{ click("address"); type("кино про космос"); });
        shot("02-start");
        step("clear",3,()->{ key(65,2); type(t.page("still")); });
        step("open page",()->key(257,0),()->room.host()!=null && room.host().surface.width()>0,400);
        step("page is private",40,()->t.check(room.host()!=null && !room.host().live() && state().stream==0,"an address from the start page opens a private page"));
        shot("03-private");
        if (small) small(); else large();
    }

    private void small() {
        step("consent",3,()->click("live"));
        shot("04-consent");
        wait("the show starts after the notice",()->click("consent.yes"),()->room.host().live());
        go("clock");
        shot("05-live");
        for (var name:List.of("screen","sound","access","status","personal")) { tab(name); step("found",12,()->{}); shot("06-"+name); }
        step("scroll",3,()->{ var at=panel().ui.place("tab.personal",.5); panel().mouseScrolled(at[0],at[1]+60,0,-30); });
        shot("07-personal-end");
        step("offer",3,()->client.offer=new CinemaClient.Offer(CinemaWorldTest.PROJECTOR,1,"Shartiq","https://www.youtube.com/watch?v=1",0,Clock.now()+30_000));
        shot("08-offer");
        step("decline",2,()->{ click("offer.no"); t.check(client.offer==null,"the offer can be declined"); });
        for (int scale:new int[]{1,2,3}) {
            step("scale "+scale,5,()->{ mc.options.guiScale().set(scale); mc.resizeGui(); });
            step("scale tab",4,()->click(scale%2==0?"tab.status":"tab.sound"));
            step("scale works",1,()->t.check(panel().pages.page==(scale%2==0?PanelPages.Page.STATUS:PanelPages.Page.SOUND),"clicks hit their target at interface scale "+scale+" (real "+mc.getWindow().getGuiScale()+")"));
        }
        shot("09-scale");
        boolean[] ready={false};
        step("ukrainian",()->{
            mc.options.languageCode="uk_ua";
            mc.getLanguageManager().setSelected("uk_ua");
            mc.reloadResourcePacks().thenRun(()->mc.execute(()->ready[0]=true));
        },()->ready[0] && mc.getOverlay()==null,600);
        for (var name:List.of("picture","screen","sound","access","status","personal")) { tab(name); step("wait",15,()->{}); shot("10-uk-"+name); }
        step("notice",3,()->{ client.prefs().consent=false; panel().goLive(); });
        shot("11-uk-consent");
        step("answered",3,()->{ click("consent.no"); client.prefs().consent=true; });
        step("end",5,()->client.closeHost());
    }

    private void large() {
        // The page: a text field, then a password.
        step("page field",10,()->page(150,253));
        step("page text",10,()->type("Привет, Mine-OS"));
        shot("04-typed");
        step("password field",20,()->page(560,253));
        step("secret",1,()->t.check(room.host().secret(),"a password field on the page is noticed"));
        step("away",20,()->page(900,600));
        step("consent",3,()->click("live"));
        shot("05-consent");
        step("not yet",1,()->t.check(!room.host().live() && !client.prefs().consent,"nothing is broadcast before the notice is accepted"));
        wait("the show starts after the notice",()->click("consent.yes"),()->room.host().live() && client.prefs().consent);
        go("clock");
        step("title",1,()->t.check(room.host().title.equals("Mine-OS cinema test"),"Ctrl+L and Enter open an address, title \""+room.host().title+"\""));
        shot("06-live");
        step("password while live",60,()->client.input(CinemaWorldTest.PROJECTOR,Input.open(t.page("still"))));
        step("focus password",20,()->page(560,253));
        shot("07-secret");
        step("back to the clock",40,()->client.input(CinemaWorldTest.PROJECTOR,Input.open(t.page("clock"))));
        wait("the picture can be hidden",()->click("hold"),()->room.host().held() && state().paused);
        shot("08-held");
        wait("the picture comes back",()->click("hold"),()->!room.host().held() && !state().paused);

        // Settings.
        wait("quality 1080",()->click("quality.3"),()->state().quality==CinemaState.Quality.HIGH);
        wait("fill",()->click("fit.1"),()->state().fit==CinemaState.Fit.FILL);
        wait("whole",()->click("fit.0"),()->state().fit==CinemaState.Fit.KEEP);
        wait("beam off",()->click("beam"),()->!state().beam);
        wait("beam on",()->click("beam"),()->state().beam);
        // A long drag: many positions, few messages, the last value counts.
        int[] last={0};
        step("drag",1,()->{
            var a=panel().ui.place("brightness",.1);
            var b=panel().ui.place("brightness",.75);
            panel().mouseClicked(new MouseButtonEvent(a[0],a[1],new MouseButtonInfo(0,0)),false);
            for (int i=0;i<=200;i++) panel().mouseDragged(new MouseButtonEvent(a[0]+(b[0]-a[0])*i/200,a[1],new MouseButtonInfo(0,0)),0,0);
            panel().mouseReleased(new MouseButtonEvent(b[0],b[1],new MouseButtonInfo(0,0)));
            last[0]=panel().ui.shown("brightness",0);
        });
        step("dragged",20,()->{});
        step("brightness",1,()->t.check(last[0]>100 && state().brightness==last[0],"brightness slider ends at "+last[0]+", server has "+state().brightness));
        step("quality auto",5,()->click("quality.0"));
        shot("09-picture");
        tab("screen");
        step("scan",15,()->{});
        step("found",1,()->t.check(client.found!=null && client.found.screens().size()==1,"the scan finds the screen"));
        shot("10-screen");
        tab("sound");
        step("scan",15,()->{});
        shot("11-sound");
        step("roles",3,()->click(speaker()+".channel"));
        shot("12-roles");
        var role=new pixelpc.cinema.Channel[1];
        wait("a channel can be chosen",()->{ role[0]=state().speakers.getFirst().channel(); click("role.mono"); },()->state().speakers.getFirst().channel()==pixelpc.cinema.Channel.MONO);
        wait("a speaker can be removed",()->click(speaker()+".remove"),()->state().speakers.size()==7);
        step("rescan",25,()->{});
        step("scroll sound",3,()->{ var at=panel().ui.place("tab.sound",.5); panel().mouseScrolled(at[0],at[1]+60,0,-40); });
        shot("13-sound-end");
        wait("a free speaker can be added",()->click(add()),()->state().speakers.size()==8);
        tab("access");
        wait("guests",()->click("access.1"),()->state().access==CinemaState.Access.GUESTS);
        step("invite",3,()->{ click("invite"); type("Nobody"); });
        shot("14-access");
        step("unknown player",10,()->key(257,0));
        shot("15-notice");
        step("address closed",1,()->t.check(panel().field==null,"Enter leaves the name field"));
        wait("the host shares the page",()->click("access.share"),()->state().shared);
        shot("15-share");
        wait("and takes it back",()->click("share"),()->!state().shared);
        wait("only me",()->click("access.0"),()->state().access==CinemaState.Access.OWNER);
        tab("status");
        step("status",25,()->{});
        shot("16-status");
        tab("personal");
        step("own volume",3,()->click("my.volume",.4));
        step("volume",1,()->t.check(client.prefs().volume>40 && client.prefs().volume<75,"own volume "+client.prefs().volume));
        shot("17-personal");
        step("volume back",3,()->{ client.prefs().volume=100; client.prefs().save(); });

        // Media buttons and full screen.
        go("film");
        step("film plays",()->{},()->room.host().hasMedia && room.host().playing,200);
        shot("18-film");
        step("format",3,()->room.host().problem="format");
        shot("18-format");
        step("format gone",3,()->room.host().problem="");
        wait("pause",()->click("play"),()->!room.host().playing);
        wait("play",()->click("play"),()->room.host().playing);
        int[] before={0};
        wait("the time bar moves the film",()->{ before[0]=room.host().second; click("seek",before[0]*2<room.host().length?.9:.1); },()->Math.abs(room.host().second-before[0])>=2);
        step("full",5,()->click("full"));
        shot("19-full");
        step("escape",3,()->{ key(256,0); t.check(panel()!=null && !panel().view.full,"Escape leaves the full screen first"); });
        step("field and escape",3,()->{ key(76,2); boolean typing=panel().field!=null; key(256,0); t.check(typing && panel()!=null && panel().field==null,"Escape leaves the address next"); });
        step("close",10,()->{ key(256,0); t.check(mc.screen==null && client.panel==null,"Escape closes the window"); });
        step("still live",1,()->t.check(room.host()!=null && room.host().live(),"closing the window does not stop the show"));
        open();
        step("big scale",5,()->{ mc.options.guiScale().set(2); mc.resizeGui(); });
        wait("a click at another interface scale",()->click("tab.sound"),()->panel().pages.page==PanelPages.Page.SOUND);
        step("scale back",5,()->{ mc.options.guiScale().set(0); mc.resizeGui(); });
        wait("the red button stops the show",()->click("stop"),()->!room.host().live() && state().stream==0);
        shot("20-stopped");
        step("offer",3,()->client.offer=new CinemaClient.Offer(CinemaWorldTest.PROJECTOR,1,"Shartiq","https://www.youtube.com/watch?v=1",0,Clock.now()+30_000));
        shot("21-offer");
        step("decline",2,()->{ click("offer.no"); t.check(client.offer==null,"the offer can be declined"); });
        wait("the page can be closed",()->click("shut"),()->room.host()==null);
        step("page again",60,()->{ click("address"); type(t.page("still")); key(257,0); });
        step("broken address",60,()->{ key(76,2); type("http://127.0.0.1:9/"); key(257,0); });
        shot("22-failed");
        step("again",60,()->click("again"));
        step("still broken",1,()->t.check(room.host().problem.startsWith("page "),"a page that fails again says so: \""+room.host().problem+"\""));
        step("good address",60,()->{ key(76,2); type(t.page("clock")); key(257,0); });
        step("good again",1,()->t.check(room.host().problem.isEmpty() && room.host().url.equals(t.page("clock")),"a good address after a broken one: \""+room.host().problem+"\" "+room.host().url));
        step("broken link",60,()->client.input(CinemaWorldTest.PROJECTOR,Input.open("http://127.0.0.1:9/")));
        step("reload",60,()->{ t.log("link: "+room.host().problem+" "+room.host().url); click("again"); });
        step("reloaded",1,()->t.log("after reload: \""+room.host().problem+"\" "+room.host().url));
        shot("22-reloaded");
        step("close it",5,()->client.closeHost());

        // The view of another player. One game cannot be two players, so its state is written by hand.
        for (var view:List.of("shared","alone","viewer","empty")) {
            boolean run=view.equals("shared") || view.equals("alone");
            Runnable stage=()->{ watch(run,view.equals("shared")); if (view.equals("empty")) state().stream=0; };
            step("stage "+view,3,stage);
            step("shot "+view,1,()->{ stage.run(); t.shot("ui-23-"+view); });
            step("rights "+view,1,()->{ stage.run(); key(76,2); boolean typing=panel().field!=null; if (typing) key(256,0);
                t.check(typing==view.equals("shared"),"view \""+view+"\": the address "+(typing?"can":"cannot")+" be changed"); });
        }
        wait("the header turns the projector off",()->{ client.status=null; panel().power(false); },()->!room.screen().projector.on());
    }
    private String speaker() { var p=state().speakers.getFirst().pos(); return "speaker."+p.getX()+" "+p.getY()+" "+p.getZ(); }
    private String add() {
        for (var p:client.found.speakers()) if (state().speakers.stream().noneMatch(s->s.pos().equals(p))) return "add."+p.getX()+" "+p.getY()+" "+p.getZ();
        return "add.none";
    }
    private void watch(boolean run,boolean shared) {
        var s=state();
        s.stream=77;
        s.shared=shared;
        s.host=new UUID(1,2);
        s.hostName="Shartiq";
        s.ownerName="Shartiq";
        client.status=new CinemaClient.Status(true,run,false,3400,754,3,!run?List.of():List.of(new CinemaClient.Guest(new UUID(1,3),"vobenq",true,240,true),
            new CinemaClient.Guest(new UUID(1,4),"marmello",true,1800,false),new CinemaClient.Guest(new UUID(1,5),"Player_with_name",false,0,false)));
    }
}
