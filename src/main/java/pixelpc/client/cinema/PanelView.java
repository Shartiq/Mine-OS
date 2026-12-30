package pixelpc.client.cinema;

import net.minecraft.client.input.KeyEvent;
import pixelpc.client.cinema.PanelUi.Icon;
import pixelpc.client.cinema.PanelUi.Kind;
import static pixelpc.client.cinema.ProjectorScreen.t;

// The left part of the projector window: the browser with its address, picture and media buttons,
// or a card that explains the next step.
final class PanelView {
    private record Site(String name,String url,int color) {}
    private static final Site[] SITES={new Site("YouTube","https://www.youtube.com/",0xffff4e45),new Site("Twitch","https://www.twitch.tv/",0xff9a6bff),
        new Site("Vimeo","https://vimeo.com/watch",0xff2fc0f5),new Site("Google","https://www.google.com/",0xff5b9bff),new Site("Archive","https://archive.org/details/movies",0xfff5b84b)};

    private final ProjectorScreen screen;
    private final PanelUi ui;
    final PanelField address=new PanelField(2000);
    boolean full;
    // The page gets the keyboard.
    boolean page;
    private double left,top,width,height;
    private boolean picture;
    private int buttons;
    private double sentX=-1,sentY=-1;
    private long sentAt,active;
    private boolean moved;
    // The address that was opened last, until the page has really changed to it.
    private String asked="",before="";

    PanelView(ProjectorScreen screen) { this.screen=screen; ui=screen.ui; }

    // Players with access may use the browser of the host only while the host shares it.
    private boolean guest() { return screen.mode==ProjectorScreen.Mode.WATCH && screen.mayRun() && screen.state().shared && !screen.state().paused; }
    private boolean control() { return screen.own()!=null || guest(); }
    private void input(java.util.function.Consumer<io.netty.buffer.ByteBuf> action) { screen.client.input(screen.pos,action); }

    // ---------------------------------------------------------------- layout

    void draw(int x,int y,int w,int h) {
        picture=false;
        switch (screen.mode) {
            case OFF -> off(x,y,w,h);
            case EMPTY -> start(x,y,w,h);
            default -> {
                toolbar(x,y,w);
                int tall=Math.min(h-22-24-15,(int)Math.round(w*9/16.0));
                frame(x,y+22,w,tall);
                media(x,y+22+tall+3,w);
                footer(x,y+22+tall+27,w,h-(22+tall+27));
            }
        }
    }
    void drawFull() {
        ui.rect(0,0,ui.width,ui.height,0xff000000);
        content(0,0,ui.width,ui.height);
        if (Clock.now()-active>2600 && !ui.sliding() || page && Clock.now()-active>1200 && ui.my<ui.height-34 && ui.my>26) return;
        int w=Math.min(ui.width-16,560),x=(ui.width-w)/2,y=ui.height-30;
        ui.g.nextStratum();
        ui.frame(x,y,w,24,6,PanelUi.LINE,0xf0101828);
        media(x+4,y+2,w-8);
        if (screen.mode==ProjectorScreen.Mode.LIVE) {
            String text=t("stop");
            int b=ui.buttonWidth(Icon.CLOSE,text,Kind.DANGER);
            ui.button("stop",ui.width-8-b,6,b,19,Icon.CLOSE,text,Kind.DANGER,true,()->screen.client.stopLive(screen.pos));
        }
    }

    void ask(String url) { var h=screen.own(); asked=h==null?"":url; before=h==null?"":h.url; }
    private String url(HostShow h) {
        if (!h.url.equals(before)) asked="";
        return asked.isEmpty()?h.url:asked;
    }
    private void toolbar(int x,int y,int w) {
        var h=screen.own();
        boolean can=control();
        int at=x;
        ui.symbol("back",at,y,19,Icon.BACK,t("back"),PanelUi.TEXT,can && (h==null || h.back),()->{ asked=""; input(Input.simple(Input.BACK)); });
        at+=20;
        ui.symbol("forward",at,y,19,Icon.FORWARD,t("forward"),PanelUi.TEXT,can && (h==null || h.forward),()->{ asked=""; input(Input.simple(Input.FORWARD)); });
        at+=20;
        boolean busy=h!=null && h.busy;
        ui.symbol("reload",at,y,19,busy?Icon.CLOSE:Icon.RELOAD,busy?t("stopLoad"):t("reload"),PanelUi.TEXT,can,()->input(Input.simple(busy?Input.STOP:Input.RELOAD)));
        at+=22;
        int end=x+w;
        if (h!=null && screen.mode==ProjectorScreen.Mode.PRIVATE) {
            end-=19;
            ui.symbol("shut",end,y,19,Icon.TRASH,t("closePage"),PanelUi.TEXT,true,()->{ blur(); screen.client.closeHost(); });
            end-=2;
        }
        String url=h==null?"":PanelUi.clean(url(h));
        field(at,y,end-at,19,url,h==null?can?t("addressShared"):t("addressNone",PanelUi.clean(screen.state().hostName)):t("address"),can);
        if (busy) {
            // A short light runs along the field while the page loads.
            double run=Clock.now()%1100/1100.0,a=Math.max(0,run*1.3-.3),b=Math.min(1,run*1.3);
            ui.rect(at+4+(end-at-8)*a,y+18,(end-at-8)*(b-a),1,PanelUi.AQUA);
        }
    }
    private void field(int x,int y,int w,int h,String url,String empty,boolean enabled) {
        boolean focus=screen.field==address,hover=enabled && ui.hover(x,y,w,h);
        ui.frame(x,y,w,h,5,focus?PanelUi.AQUA:hover?0xff3d5078:PanelUi.LINE,PanelUi.INK);
        double line=y+(h-8)/2.0;
        boolean safe=url.startsWith("https://");
        ui.icon(!enabled && url.isEmpty()?Icon.LOCK:focus || url.isEmpty()?Icon.SEARCH:safe?Icon.LOCK:Icon.GLOBE,x+6,y+(h-9)/2.0,9,focus?PanelUi.AQUA:PanelUi.MUTED);
        int text=x+19,room=w-26;
        if (focus) {
            address.draw(ui,text,(int)line,room);
            if (address.text().isEmpty()) ui.label(empty,text+3,(int)line,room-3,PanelUi.FAINT,false);
        } else if (url.isEmpty()) ui.label(empty,text,(int)line,room,PanelUi.MUTED,false);
        else {
            String shown=url.replaceFirst("^https?://(www\\.)?","");
            int cut=shown.indexOf('/');
            String host=cut<0?shown:shown.substring(0,cut),rest=cut<0 || cut==shown.length()-1?"":shown.substring(cut);
            ui.label(host,text,(int)line,room,PanelUi.WHITE,false);
            int used=ui.width(host,false);
            if (used<room-20) ui.label(rest,text+used,(int)line,room-used,PanelUi.MUTED,false);
        }
        if (enabled) ui.zone("address",x,y,w,h,()->{
            if (screen.field!=address && !focus) { edit(url); } else screen.focus(address);
            if (focus) address.click(ui,ui.mx-text);
        });
    }
    private void edit(String url) {
        address.set(url);
        address.selectAll();
        screen.focus(address);
    }
    // Ctrl+L.
    void address() {
        if (screen.mode!=ProjectorScreen.Mode.EMPTY && !control() || !screen.mayRun() && screen.own()==null) return;
        full=false;
        var h=screen.own();
        edit(h==null?"":h.url);
    }

    // ---------------------------------------------------------------- picture

    private void frame(int x,int y,int w,int h) {
        boolean live=screen.mode==ProjectorScreen.Mode.LIVE;
        int edge=live?screen.own().held()?PanelUi.AMBER:PanelUi.RED:page?PanelUi.AQUA:PanelUi.LINE;
        ui.rect(x-1,y-1,w+2,h+2,edge);
        ui.rect(x,y,w,h,0xff04070e);
        content(x,y,w,h);
    }
    private void content(int x,int y,int w,int h) {
        var texture=screen.screening.preview(screen.client);
        var own=screen.own();
        String problem=own==null?"":own.problem;
        boolean broken=problem.startsWith("page ") || problem.equals("crashed");
        picture=false;
        if (texture!=null && texture.ready() && !broken) {
            double aspect=texture.width()/(double)texture.height(),pw=Math.min(w,h*aspect),ph=pw/aspect;
            left=x+(w-pw)/2;
            top=y+(h-ph)/2;
            width=pw;
            height=ph;
            // The last fraction of a unit would leave a dark line at the edge.
            if (w-pw<1.5) { left=x; width=w; }
            if (h-ph<1.5) { top=y; height=h; }
            picture=true;
            ui.image(texture.id,left,top,width,height);
            if (own!=null && own.held()) badge(x+w/2,y+6,w-20,own.secret()?Icon.LOCK:Icon.HIDE,own.secret()?t("badge.secret"):t("badge.held"),PanelUi.AMBER);
            return;
        }
        int middle=y+h/2,center=x+w/2;
        if (broken) {
            ui.icon(Icon.WARNING,center-11,middle-52,22,PanelUi.AMBER);
            ui.heading(problem.equals("crashed")?t("page.crashed"):t("page.failed"),center,middle-24,w-30,PanelUi.WHITE);
            ui.center(problem.equals("crashed")?t("page.crashed2"):PanelUi.clean(problem.substring(5)),center,middle-4,w-30,PanelUi.MUTED,false);
            int b=ui.buttonWidth(Icon.RELOAD,t("again"),Kind.PRIMARY);
            ui.button("again",center-b/2,middle+12,b,20,Icon.RELOAD,t("again"),Kind.PRIMARY,true,()->{ if (asked.isEmpty()) input(Input.simple(Input.RELOAD)); else screen.open(asked); });
            return;
        }
        if (own!=null) { waiting(center,middle,w,t("page.opening"),""); return; }
        var notice=screen.screening.notice;
        var lines=Notices.lines(screen.screening,screen.client);
        String first=lines.getFirst(),second=lines.size()>1?lines.get(1):"";
        switch (notice) {
            case CONNECTING,STARTING -> waiting(center,middle,w,first,second);
            case MODULE -> {
                waiting(center,middle-8,w,first,second);
                ui.round(center-60,middle+28,120,4,2,PanelUi.RAISED);
                ui.round(center-60,middle+28,Math.max(4,120*MediaRuntime.progress()),4,2,PanelUi.AQUA);
            }
            default -> {
                ui.icon(notice==Screening.Notice.FAILED?Icon.WARNING:notice==Screening.Notice.HELD?Icon.PAUSE:notice==Screening.Notice.HIDDEN?Icon.HIDE:Icon.PROJECTOR,center-11,middle-46,22,PanelUi.MUTED);
                ui.heading(first,center,middle-16,w-24,PanelUi.WHITE);
                ui.wrapCentered(second,center,middle+4,w-40,PanelUi.MUTED);
                boolean failed=notice==Screening.Notice.FAILED;
                if (failed || notice==Screening.Notice.HIDDEN) {
                    String text=failed?t("again"):t("showPicture");
                    int b=ui.buttonWidth(failed?Icon.RELOAD:Icon.EYE,text,Kind.PRIMARY);
                    ui.button("again",center-b/2,middle+28,b,20,failed?Icon.RELOAD:Icon.EYE,text,Kind.PRIMARY,true,()->{
                        if (failed) { MediaRuntime.retry(); CinemaClient.prepare(); }
                        else { screen.client.prefs().hidden=false; screen.client.prefs().save(); }
                    });
                }
            }
        }
    }
    private void waiting(int x,int y,int w,String first,String second) {
        for (int i=0;i<8;i++) {
            double a=i*Math.PI/4,age=((Clock.now()/110-i)%8+8)%8/8.0;
            ui.round(x+Math.cos(a)*10-1.6,y-26+Math.sin(a)*10-1.6,3.2,3.2,1.6,PanelUi.alpha(PanelUi.AQUA,1-age*.85));
        }
        ui.center(first,x,y-4,w-24,PanelUi.WHITE,true);
        ui.center(second,x,y+9,w-24,PanelUi.MUTED,false);
    }
    private void badge(int center,int y,int max,Icon icon,String text,int color) {
        int w=Math.min(max,ui.width(text,false)+24);
        ui.g.nextStratum();
        ui.frame(center-w/2.0,y,w,16,8,color,0xf0101828);
        ui.icon(icon,center-w/2.0+7,y+3.5,9,color);
        ui.label(text,center-w/2+19,y+4,w-24,PanelUi.WHITE,false);
    }

    // ---------------------------------------------------------------- media buttons

    private void media(int x,int y,int w) {
        var h=screen.own();
        var prefs=screen.client.prefs();
        boolean can=control(),media=h!=null?h.hasMedia:can;
        int at=x;
        ui.symbol("rewind",at,y,20,Icon.REWIND,t("rewind"),PanelUi.TEXT,media,()->input(Input.seek(-10)));
        at+=21;
        ui.symbol("play",at,y,20,h!=null && h.playing?Icon.PAUSE:Icon.PLAY,h==null?t("playPause"):h.playing?t("pause"):t("play"),PanelUi.WHITE,media,()->input(Input.simple(Input.PLAY)));
        at+=21;
        ui.symbol("skip",at,y,20,Icon.SKIP,t("skip"),PanelUi.TEXT,media,()->input(Input.seek(10)));
        at+=24;
        int end=x+w-20;
        ui.symbol("full",end,y,20,full?Icon.SHRINK:Icon.EXPAND,full?t("fullOff"):t("full"),PanelUi.TEXT,true,()->{ full=!full; active=Clock.now(); });
        if (can) {
            end-=19;
            ui.symbol("zoomIn",end,y+1,18,Icon.PLUS,t("zoomIn"),PanelUi.TEXT,true,()->input(Input.zoom(1)));
            end-=19;
            ui.symbol("zoom",end,y+1,18,Icon.SEARCH,t("zoom"),PanelUi.TEXT,true,()->input(Input.zoom(0)));
            end-=19;
            ui.symbol("zoomOut",end,y+1,18,Icon.MINUS,t("zoomOut"),PanelUi.TEXT,true,()->input(Input.zoom(-1)));
        }
        end-=52;
        ui.bar("own.volume",end,y+5,46,ui.shown("own.volume",prefs.volume),0,150,1,!prefs.muted,v->prefs.volume=v,prefs::save);
        if (ui.hover(end,y+4,46,12)) ui.tip(t("myVolume")+" "+prefs.volume+"%");
        end-=21;
        ui.symbol("mute",end,y,20,prefs.muted?Icon.MUTE:Icon.VOLUME,prefs.muted?t("unmute"):t("mute"),prefs.muted?PanelUi.AMBER:PanelUi.TEXT,true,()->{ prefs.muted=!prefs.muted; prefs.save(); });
        int room=end-4-at;
        if (h==null) { ui.label(can?t("shared"):t("sharedNot"),at,y+6,room,PanelUi.MUTED,false); return; }
        if (!h.hasMedia) { ui.label(t("noMedia"),at,y+6,room,PanelUi.FAINT,false); return; }
        int second=ui.shown("seek",h.second);
        String time=ProjectorScreen.clock(second)+(h.length>0?" / "+ProjectorScreen.clock(h.length):"");
        int text=ui.width(time,false);
        if (h.length>0 && room-text>40) {
            ui.bar("seek",at,y+5,room-text-8,Math.clamp(second,0,h.length),0,h.length,1,true,v->{},()->{
                var s=screen.own();
                if (s!=null) input(Input.seek(Math.clamp(ui.shown("seek",s.second)-s.second,-3600,3600)));
            });
            ui.label(time,at+room-text,y+6,text+2,PanelUi.TEXT,false);
        } else ui.label(time,at,y+6,room,PanelUi.TEXT,false);
    }

    private void footer(int x,int y,int w,int room) {
        if (room<9) return;
        var h=screen.own();
        Icon icon;
        String text;
        int color=PanelUi.MUTED;
        if (h!=null && java.util.Set.of("noEncoder","noSound","format").contains(h.problem)) {
            ui.icon(Icon.WARNING,x,y,8,PanelUi.AMBER);
            String warning=switch (h.problem) { case "noSound" -> Notices.tr("noSound"); case "format" -> Notices.tr("format"); default -> Notices.tr("noEncoder"); };
            if (room>=20) ui.wrap(warning,x+12,y,w-12,PanelUi.AMBER); else ui.label(warning,x+12,y,w-12,PanelUi.AMBER,false);
            return;
        }
        switch (screen.mode) {
            case PRIVATE -> {
                icon=screen.foreign()?Icon.WARNING:Icon.LOCK;
                text=screen.foreign()?t("foot.busy",PanelUi.clean(screen.state().hostName)):screen.state().screen==null?t("foot.noScreen"):t("foot.private");
                if (screen.foreign() || screen.state().screen==null) color=PanelUi.AMBER;
            }
            case LIVE -> { icon=Icon.EYE; text=t("foot.live",screen.client.status==null?h.viewers:screen.client.status.count()); }
            case WATCH -> {
                icon=guest()?Icon.HAND:Icon.LOCK;
                text=guest()?t("foot.shared"):screen.mayRun()?t("foot.alone",PanelUi.clean(screen.state().hostName)):t("foot.watch",owner());
                if (guest()) color=PanelUi.AQUA;
            }
            default -> { icon=Icon.LIVE; text=t("starting"); }
        }
        String title=h==null?"":PanelUi.clean(h.title);
        // A narrow window has two lines, or the title only when there is room for it.
        if (room>=20) {
            int side=0;
            if (screen.mode==ProjectorScreen.Mode.LIVE) {
                String share=t("share");
                side=Math.min(w/2,ui.width(share,false)+34);
                ui.toggle("share",x+w-side,y-4,side,share,screen.shared(),true,()->screen.share(!screen.shared()));
                if (ui.hover(x+w-side,y-4,side,16)) ui.tip(t("share.note"));
                side+=8;
            }
            ui.icon(icon,x,y,8,color);
            ui.label(text,x+12,y,w-12-side,color,false);
            if (!title.isEmpty()) ui.label(title,x,y+11,w,PanelUi.TEXT,false);
            return;
        }
        int half=title.isEmpty()?0:Math.min(ui.width(title,false),w/3);
        ui.icon(icon,x,y,8,color);
        ui.label(text,x+12,y,w-12-half-10,color,false);
        ui.right(title,x+w,y,half,PanelUi.TEXT,false);
    }

    // ---------------------------------------------------------------- cards

    private void off(int x,int y,int w,int h) {
        ui.frame(x,y,w,h,7,PanelUi.LINE,PanelUi.CARD);
        int c=x+w/2,m=y+h/2;
        boolean can=screen.mayRun(),hover=can && ui.hover(c-24,m-62,48,48);
        ui.round(c-26,m-64,52,52,26,hover?0xff2c6f74:PanelUi.LINE);
        ui.round(c-24,m-62,48,48,24,hover?0xff17384a:PanelUi.RAISED);
        ui.icon(Icon.POWER,c-12,m-50,24,can?PanelUi.AQUA:PanelUi.FAINT);
        if (can) ui.zone("off.power",c-26,m-64,52,52,()->screen.power(true));
        ui.heading(t("off.title"),c,m+2,w-30,PanelUi.WHITE);
        ui.wrapCentered(can?t("off.text"):t("off.text2",owner()),c,m+22,Math.min(300,w-40),PanelUi.MUTED);
    }
    private String owner() { var s=screen.state().ownerName; return s.isEmpty()?"—":PanelUi.clean(s); }

    private void start(int x,int y,int w,int h) {
        ui.frame(x,y,w,h,7,PanelUi.LINE,PanelUi.CARD);
        int c=x+w/2,m=y+h/2;
        if (!screen.mayRun()) {
            ui.icon(Icon.PROJECTOR,c-14,m-52,28,PanelUi.MUTED);
            ui.heading(t("empty.title"),c,m-16,w-30,PanelUi.WHITE);
            ui.wrapCentered(t("empty.text",owner()),c,m+4,Math.min(300,w-40),PanelUi.MUTED);
            return;
        }
        if (!CinemaClient.browserInstalled()) {
            ui.icon(Icon.WARNING,c-14,m-52,28,PanelUi.AMBER);
            ui.heading(t("rinku.title"),c,m-16,w-30,PanelUi.WHITE);
            ui.wrapCentered(t("rinku.text"),c,m+4,Math.min(320,w-40),PanelUi.MUTED);
            return;
        }
        int box=Math.min(340,w-32),left=c-box/2,at=m-86;
        ui.icon(Icon.GLOBE,c-13,at,26,PanelUi.AQUA);
        ui.heading(t("start.title"),c,at+34,w-30,PanelUi.WHITE);
        int text=ui.wrapCentered(t("start.text"),c,at+53,box,PanelUi.MUTED);
        at+=60+text;
        String go=t("start.go");
        int b=Math.min(box/3,ui.buttonWidth(null,go,Kind.PRIMARY)+4);
        field(left,at,box-b-4,22,address.text(),t("address"),true);
        ui.button("open",left+box-b,at,b,22,null,go,Kind.PRIMARY,true,()->{ screen.open(address.text().isBlank()?Address.HOME:address.text()); enter(); });
        at+=30;
        int tile=(box-4*(SITES.length-1))/SITES.length;
        for (int i=0;i<SITES.length;i++) {
            var s=SITES[i];
            int l=left+i*(tile+4);
            boolean hover=ui.hover(l,at,tile,38);
            ui.frame(l,at,tile,38,5,hover?s.color:PanelUi.LINE,hover?PanelUi.HOVER:PanelUi.RAISED);
            ui.round(l+tile/2.0-8,at+5,16,16,5,s.color);
            ui.text(s.name.substring(0,1),l+(tile-ui.width(s.name.substring(0,1),true))/2.0,at+9,0xffffffff,true);
            ui.center(s.name,l+tile/2,at+26,tile-4,PanelUi.TEXT,false);
            ui.zone("site."+i,l,at,tile,38,()->{ screen.open(s.url); enter(); });
        }
        at+=46;
        if (screen.state().screen==null && at<y+h-22) {
            String warn=t("start.noScreen");
            int max=Math.min(ui.width(warn,false)+14,w-20);
            ui.icon(Icon.WARNING,c-max/2.0,at,9,PanelUi.AMBER);
            ui.label(warn,c-max/2+13,at,max-13,PanelUi.AMBER,false);
            ui.zone("start.screen",c-max/2,at-2,max,13,()->screen.pages.go("screen"));
        }
    }

    // ---------------------------------------------------------------- mouse and keyboard

    private double fx() { return Math.clamp((ui.mx-left)/width,0,1); }
    private double fy() { return Math.clamp((ui.my-top)/height,0,1); }
    private boolean inside() { return picture && ui.mx>=left && ui.my>=top && ui.mx<left+width && ui.my<top+height; }
    // The place of the picture, for tests.
    double left() { return left; }
    double top() { return top; }
    double width() { return width; }
    double height() { return height; }
    void touched() { active=Clock.now(); }

    boolean press(int button) {
        if (!inside() || button>2) return false;
        if (!control()) return true;
        page=true;
        var h=screen.own();
        if (h!=null) h.focus(true);
        buttons|=1<<button;
        input(Input.button(true,button,fx(),fy()));
        return true;
    }
    void release(int button) {
        if (button>2 || (buttons&1<<button)==0) return;
        buttons&=~(1<<button);
        // The picture may be gone since the press; the page still has to learn about the release.
        if (width>0 && control()) input(Input.button(false,button,fx(),fy()));
    }
    void moved() {
        active=Clock.now();
        if ((inside() || buttons!=0) && control()) moved=true;
        // The own page follows every movement. Over the network twenty positions a second are enough.
        if (screen.own()!=null || Clock.now()-sentAt>=50) sendMove();
    }
    private void sendMove() {
        if (!moved || width<=0) return;
        moved=false;
        double x=fx(),y=fy();
        if (x==sentX && y==sentY) return;
        sentX=x;
        sentY=y;
        sentAt=Clock.now();
        input(Input.move(x,y));
    }
    void tick() { if (moved && control()) sendMove(); }
    boolean wheel(double amount) {
        if (!inside()) return false;
        var mc=net.minecraft.client.Minecraft.getInstance();
        if (control() && amount!=0) input(Input.wheel(fx(),fy(),amount,(mc.hasShiftDown()?1:0)|(mc.hasControlDown()?2:0)));
        return true;
    }
    void key(boolean down,KeyEvent e) {
        if (!control()) return;
        if (!page) {
            if (!down) return;
            if (e.key()==32) input(Input.simple(Input.PLAY));
            else if (e.key()==294) input(Input.simple(Input.RELOAD));
            else if (e.key()==70) { full=!full; active=Clock.now(); }
            return;
        }
        if (screen.own()==null && e.isPaste()) {
            // The clipboard belongs to this computer, not to the one that runs the page.
            if (!down) return;
            var text=net.minecraft.client.Minecraft.getInstance().keyboardHandler.getClipboard();
            input(Input.type(text.length()>512?text.substring(0,512):text));
            return;
        }
        if (e.key()==294) { if (down) input(Input.simple(Input.RELOAD)); return; }
        input(Input.key(down,e.key(),e.scancode(),e.modifiers()));
    }
    void type(String text) { if (page && control()) input(Input.type(text)); }

    // The page gets the keyboard after an address was opened.
    void enter() {
        page=true;
        var h=screen.own();
        if (h!=null) h.focus(true);
    }
    void blur() {
        if (!page) return;
        page=false;
        var h=screen.own();
        if (h!=null) h.focus(false);
    }
    // Buttons around the picture do not take the keyboard from the page, a text field does.
    void blurUnlessPage() { if (screen.field!=null) blur(); }
}
