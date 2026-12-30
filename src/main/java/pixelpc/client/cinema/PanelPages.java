package pixelpc.client.cinema;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import pixelpc.cinema.Channel;
import pixelpc.cinema.CinemaMessage;
import pixelpc.cinema.CinemaServer;
import pixelpc.cinema.CinemaState;
import pixelpc.cinema.ScreenArea;
import pixelpc.client.cinema.PanelUi.Icon;
import pixelpc.client.cinema.PanelUi.Kind;
import static pixelpc.client.cinema.ProjectorScreen.t;

// The settings on the right side of the projector window. Each page is a column that grows downwards
// and scrolls when it does not fit.
final class PanelPages {
    enum Page {
        PICTURE(Icon.PICTURE,true), SCREEN(Icon.SCREEN,true), SOUND(Icon.SPEAKER,true), ACCESS(Icon.PEOPLE,true), STATUS(Icon.LIVE,false), PERSONAL(Icon.PERSON,false);
        final Icon icon;
        // Only for players who may run the projector.
        final boolean run;
        Page(Icon icon,boolean run) { this.icon=icon; this.run=run; }
        String title() { return t("page."+name().toLowerCase(Locale.ROOT)); }
    }

    private final ProjectorScreen screen;
    private final PanelUi ui;
    final PanelField invite=new PanelField(16);
    Page page=Page.PICTURE;
    private int x,y,w,left,top,width,height,content;
    double scroll;
    private long asked;
    // The speaker whose roles are open for choice.
    private BlockPos open;

    PanelPages(ProjectorScreen screen) { this.screen=screen; ui=screen.ui; }

    void go(String name) {
        page=Page.valueOf(name.toUpperCase(Locale.ROOT));
        scroll=0;
        open=null;
        if (page==Page.SCREEN || page==Page.SOUND) scan();
    }
    void wheel(double amount) { if (ui.mx>=left && ui.mx<left+width) scroll-=amount*22; }
    private void scan() {
        if (Clock.now()-asked<900) return;
        asked=Clock.now();
        CinemaClient.send(CinemaMessage.SCAN,screen.pos,b->{});
    }

    void draw(int x0,int y0,int w0,int h0) {
        boolean run=screen.mayRun();
        if (page.run && !run) page=Page.STATUS;
        ui.frame(x0,y0,w0,h0,7,PanelUi.LINE,PanelUi.CARD);
        var tabs=new ArrayList<Page>();
        for (var p:Page.values()) if (run || !p.run) tabs.add(p);
        double part=(w0-8)/(double)tabs.size();
        for (int i=0;i<tabs.size();i++) {
            var p=tabs.get(i);
            int a=(int)Math.round(x0+4+part*i),b=(int)Math.round(x0+4+part*(i+1));
            boolean on=p==page,hover=ui.hover(a,y0+4,b-a,20);
            if (on || hover) ui.round(a+1,y0+4,b-a-2,20,4,on?0xff17384a:PanelUi.RAISED);
            ui.icon(p.icon,(a+b)/2.0-6,y0+8,12,on?PanelUi.AQUA:hover?PanelUi.WHITE:PanelUi.MUTED);
            if (hover && !on) ui.tip(p.title());
            ui.zone("tab."+p.name().toLowerCase(Locale.ROOT),a,y0+4,b-a,20,()->go(p.name()));
        }
        ui.rect(x0+4,y0+27,w0-8,.6,PanelUi.LINE);
        ui.label(page.title(),x0+10,y0+33,w0-20,PanelUi.WHITE,true);
        left=x0;
        top=y0+45;
        width=w0;
        height=h0-49;
        scroll=Math.clamp(scroll,0,Math.max(0,content-height));
        x=x0+10;
        w=w0-20;
        y=top+4-(int)Math.round(scroll);
        int from=y;
        ui.clip(left+1,top,width-2,height);
        switch (page) {
            case PICTURE -> picture();
            case SCREEN -> screen();
            case SOUND -> sound();
            case ACCESS -> access();
            case STATUS -> status();
            case PERSONAL -> personal();
        }
        ui.unclip();
        content=y-from+6;
        if (content>height) {
            double size=Math.max(14,height*height/(double)content),at=(height-size)*scroll/(content-height);
            ui.round(x0+w0-5,top+at,2.5,size,1.2,ui.hover(left,top,width,height)?0xff4a5d86:0xff33425f);
        }
    }

    // ---------------------------------------------------------------- parts

    private void caption(String text) { ui.label(text,x,y,w,PanelUi.MUTED,false); y+=11; }
    private void note(String text) { y+=ui.wrap(text,x,y,w,PanelUi.NOTE)+7; }
    private void line() { y+=3; ui.rect(x,y,w,.6,PanelUi.LINE); y+=7; }
    private void button(String id,Icon icon,String text,Kind kind,boolean enabled,Runnable click) { ui.button(id,x,y,w,19,icon,text,kind,enabled,click); y+=23; }
    private void flag(String id,String text,boolean on,byte key) {
        boolean shown=ui.shown(id,on?1:0)==1;
        y+=ui.toggle(id,x,y,w,text,shown,true,()->{ ui.hold(id,shown?0:1); screen.set(key,b->b.writeBoolean(!shown)); })+1;
    }
    private void slide(String id,String text,int value,int min,int max,byte key) {
        y+=ui.slider(id,x,y,w,text,"%",value,min,max,1,true,v->screen.slowly(id,()->screen.set(key,b->b.writeByte(v))),()->screen.flush(id))+5;
    }
    private void choice(String id,String text,String[] names,int value,java.util.function.IntConsumer pick) {
        caption(text);
        y+=ui.segments(id,x,y,w,names,ui.shown(id,value),true,v->{ ui.hold(id,v); pick.accept(v); })+4;
    }
    private void row(String name,String value,int color) {
        if (ui.width(name,false)+ui.width(value,false)+8<=w) {
            ui.label(name,x,y,w,PanelUi.MUTED,false);
            ui.right(value,x+w,y,w,color,false);
            y+=13;
            return;
        }
        ui.label(name,x,y,w,PanelUi.MUTED,false);
        ui.right(value,x+w,y+10,w,color,false);
        y+=23;
    }
    private void row(String name,String value) { row(name,value,PanelUi.TEXT); }

    // ---------------------------------------------------------------- picture

    private void picture() {
        var s=screen.state();
        boolean on=screen.powered();
        y+=ui.toggle("picture.power",x,y,w,t("power"),on,true,()->screen.power(!screen.powered()))+3;
        slide("brightness",t("brightness"),s.brightness,20,150,CinemaServer.BRIGHTNESS);
        choice("quality",t("quality"),new String[]{t("quality.auto"),"480","720","1080","1440"},s.quality.ordinal(),v->screen.set(CinemaServer.QUALITY,b->b.writeByte(v)));
        note(t("quality.note"));
        choice("fit",t("fit"),new String[]{t("fit.keep"),t("fit.fill"),t("fit.stretch")},s.fit.ordinal(),v->screen.set(CinemaServer.FIT,b->b.writeByte(v)));
        flag("beam",t("beam"),s.beam,CinemaServer.BEAM);
    }

    // ---------------------------------------------------------------- screen

    private void screen() {
        var s=screen.state();
        var area=s.screen;
        ui.frame(x,y,w,33,5,PanelUi.LINE,PanelUi.RAISED);
        // A small outline with the real proportions of the screen.
        double k=area==null?1:Math.min(38.0/area.width(),23.0/area.height()),a=area==null?36:Math.max(3,area.width()*k),b=area==null?20:Math.max(3,area.height()*k);
        ui.frame(x+24-a/2,y+16.5-b/2,a,b,1,area==null?PanelUi.FAINT:PanelUi.AQUA,0xff101828);
        ui.label(area==null?t("screen.none"):t("screen.size",area.width(),area.height()),x+50,y+7,w-54,area==null?PanelUi.AMBER:PanelUi.WHITE,true);
        ui.label(area==null?t("screen.none2"):place(area.corner())+" · "+far(area),x+50,y+19,w-54,PanelUi.MUTED,false);
        y+=39;
        button("auto",Icon.MAGIC,t("auto"),Kind.PRIMARY,true,()->{ screen.set(CinemaServer.AUTO,o->{}); asked=0; scan(); });
        note(t("auto.note"));
        button("rotate",Icon.TURN,t("rotate"),Kind.NORMAL,true,()->screen.set(CinemaServer.ROTATE,o->{}));
        button("scan",Icon.SEARCH,t("scan"),Kind.NORMAL,Clock.now()-asked>900,this::scan);
        var found=screen.client.found;
        if (found==null) return;
        line();
        caption(t("found.screens"));
        if (found.screens().isEmpty()) note(t("found.noScreens"));
        int i=0;
        for (var f:found.screens()) {
            boolean used=area!=null && area.corner().equals(f.corner()),hover=!used && ui.hover(x,y,w,19);
            ui.frame(x,y,w,19,4,used?PanelUi.AQUA:PanelUi.LINE,hover?PanelUi.HOVER:PanelUi.RAISED);
            ui.icon(used?Icon.CHECK:Icon.SCREEN,x+5,y+4.5,10,used?PanelUi.AQUA:PanelUi.MUTED);
            String size=f.width()+" × "+f.height();
            ui.label(size,x+20,y+6,w-24,PanelUi.WHITE,false);
            ui.right(far(f),x+w-6,y+6,w-32-ui.width(size,false),PanelUi.MUTED,false);
            if (!used) ui.zone("found.screen."+i,x,y,w,19,()->screen.set(CinemaServer.SCREEN,o->o.writeLong(f.corner().asLong())));
            y+=22;
            i++;
        }
    }
    private static String place(BlockPos p) { return p.getX()+" "+p.getY()+" "+p.getZ(); }
    private String meters(BlockPos p) { return t("meters",Math.round(Math.sqrt(p.distSqr(screen.pos)))); }
    private String far(ScreenArea a) { return t("meters",Math.round(a.center().distanceTo(screen.pos.getCenter()))); }

    // ---------------------------------------------------------------- sound

    private void sound() {
        var s=screen.state();
        slide("volume",t("volume"),s.volume,0,100,CinemaServer.VOLUME);
        slide("bass",t("bass"),s.bass,0,200,CinemaServer.BASS);
        slide("surround",t("surround"),s.surround,0,200,CinemaServer.SURROUND);
        flag("mix",t("mix"),s.surroundMix,CinemaServer.MIX);
        note(t("mix.note"));
        line();
        ui.label(t("speakers"),x,y,w-40,PanelUi.WHITE,true);
        ui.right(s.speakers.size()+" / "+CinemaState.MAX_SPEAKERS,x+w,y,40,PanelUi.MUTED,false);
        y+=13;
        if (s.speakers.isEmpty()) note(t("speakers.none"));
        for (var one:s.speakers) speaker(one);
        var found=screen.client.found;
        var free=new ArrayList<BlockPos>();
        if (found!=null) for (var p:found.speakers()) if (s.speakers.stream().noneMatch(v->v.pos().equals(p))) free.add(p);
        if (!free.isEmpty()) {
            y+=2;
            caption(t("found.speakers"));
            for (var p:free) {
                boolean hover=ui.hover(x,y,w,18);
                ui.frame(x,y,w,18,4,PanelUi.LINE,hover?PanelUi.HOVER:PanelUi.INK);
                String at=meters(p);
                int side=ui.width(at,false);
                ui.icon(Icon.PLUS,x+5,y+4.5,9,PanelUi.AQUA);
                ui.label(name(p),x+18,y+5,w-30-side,PanelUi.TEXT,false);
                ui.right(at,x+w-6,y+5,60,PanelUi.MUTED,false);
                ui.zone("add."+place(p),x,y,w,18,()->{ screen.set(CinemaServer.SPEAKER,o->o.writeLong(p.asLong())); });
                y+=21;
            }
        }
        button("scan",Icon.SEARCH,t("scan.speakers"),Kind.NORMAL,Clock.now()-asked>900,this::scan);
    }
    private static String name(BlockPos p) {
        var level=Minecraft.getInstance().level;
        return level!=null && level.isLoaded(p) && level.getBlockState(p).getBlock() instanceof pixelpc.cinema.SpeakerBlock b?b.getName().getString():t("speaker.far");
    }
    private void speaker(CinemaState.Speaker s) {
        String id="speaker."+place(s.pos());
        boolean choose=s.pos().equals(open);
        int tall=choose?44+chips(s,false):44;
        ui.frame(x,y,w,tall,5,choose?0xff3d5078:PanelUi.LINE,PanelUi.RAISED);
        int inner=x+6,room=w-12;
        String at=meters(s.pos());
        int side=ui.width(at,false);
        ui.label(name(s.pos()),inner,y+5,room-side-24,PanelUi.WHITE,false);
        if (ui.hover(x,y,w-22,15)) ui.tip(name(s.pos())+" · "+place(s.pos()));
        ui.right(at,x+w-22,y+5,60,PanelUi.MUTED,false);
        ui.symbol(id+".remove",x+w-19,y+1,16,Icon.TRASH,t("speaker.remove"),PanelUi.MUTED,true,()->screen.set(CinemaServer.SPEAKER,b->b.writeLong(s.pos().asLong())));
        ui.button(id+".channel",inner,y+17,room,14,null,t("channel")+": "+channel(s.channel()),Kind.NORMAL,true,()->open=choose?null:s.pos());
        int next=y+32;
        if (choose) next+=chips(s,true);
        String level=ui.shown(id,s.volume())+"%";
        ui.bar(id,inner,next-1,room-34,ui.shown(id,s.volume()),0,200,5,true,v->screen.slowly(id,()->level(s.pos(),v)),()->screen.flush(id));
        ui.right(level,x+w-6,next+1,30,PanelUi.TEXT,false);
        y+=tall+4;
    }
    private void level(BlockPos p,int v) { screen.set(CinemaServer.LEVEL,b->{ b.writeLong(p.asLong()); b.writeByte(v); }); }
    static String channel(Channel c) { return t("channel."+c.key); }
    // All roles in rows, as many in a row as fit. Returns the height.
    private int chips(CinemaState.Speaker s,boolean draw) {
        int cx=x+6,cy=y+33,start=cy;
        for (var c:Channel.values()) {
            String text=channel(c);
            int size=Math.min(w-12,ui.width(text,false)+10);
            if (cx+size>x+w-6) { cx=x+6; cy+=16; }
            if (draw) {
                boolean on=c==s.channel(),hover=!on && ui.hover(cx,cy,size,14);
                ui.round(cx,cy,size,14,4,on?PanelUi.AQUA:hover?0xff3d5078:0xff33425f);
                ui.center(text,cx+size/2,cy+3,size-4,on?0xff06211f:PanelUi.WHITE,false);
                ui.zone("role."+c.key,cx,cy,size,14,()->{
                    open=null;
                    screen.set(CinemaServer.CHANNEL,b->{ b.writeLong(s.pos().asLong()); b.writeByte(c.ordinal()); });
                });
            }
            cx+=size+3;
        }
        return cy-start+18;
    }

    // ---------------------------------------------------------------- access

    private void access() {
        var s=screen.state();
        boolean manage=screen.mayManage();
        row(t("owner"),s.ownerName.isEmpty()?t("owner.none"):PanelUi.clean(s.ownerName),PanelUi.WHITE);
        y+=2;
        caption(t("access"));
        y+=ui.segments("access",x,y,w,new String[]{t("access.owner"),t("access.guests"),t("access.everyone")},ui.shown("access",s.access.ordinal()),manage,v->{ ui.hold("access",v); screen.set(CinemaServer.ACCESS,b->b.writeByte(v)); })+3;
        note(t("access.note"));
        if (!manage) note(t("access.locked"));
        line();
        ui.label(t("guests"),x,y,w-40,PanelUi.WHITE,true);
        ui.right(s.guests.size()+" / "+CinemaState.MAX_GUESTS,x+w,y,40,PanelUi.MUTED,false);
        y+=13;
        if (s.guests.isEmpty()) note(t("guests.none"));
        for (var g:s.guests.entrySet()) {
            UUID id=g.getKey();
            person(PanelUi.clean(g.getValue()),"");
            if (manage) ui.symbol("guest."+g.getValue(),x+w-18,y+1,16,Icon.CLOSE,t("guest.remove"),PanelUi.MUTED,true,()->screen.set(CinemaServer.REMOVE,b->{ b.writeLong(id.getMostSignificantBits()); b.writeLong(id.getLeastSignificantBits()); }));
            y+=21;
        }
        if (manage) invite();
        share();
        handover();
    }
    private void share() {
        var h=screen.own();
        if (h==null || !h.live()) return;
        line();
        y+=ui.toggle("access.share",x,y-3,w,t("share"),screen.shared(),true,()->screen.share(!screen.shared()));
        note(t("share.note"));
    }
    private void person(String name,String extra) {
        ui.frame(x,y,w,18,4,PanelUi.LINE,PanelUi.RAISED);
        ui.icon(Icon.PERSON,x+5,y+4,9,PanelUi.MUTED);
        int side=extra.isEmpty()?0:ui.width(extra,false)+4;
        ui.label(name,x+18,y+5,w-40-side,PanelUi.WHITE,false);
        ui.right(extra,x+w-22,y+5,side,PanelUi.MUTED,false);
    }
    private void invite() {
        boolean focus=screen.field==invite,hover=ui.hover(x,y,w-22,18);
        ui.frame(x,y,w-22,18,4,focus?PanelUi.AQUA:hover?0xff3d5078:PanelUi.LINE,PanelUi.INK);
        int text=x+6,room=w-34;
        if (focus) invite.draw(ui,text,y+5,room); else if (!invite.text().isEmpty()) ui.label(invite.text(),text,y+5,room,PanelUi.WHITE,false);
        if (invite.text().isEmpty()) ui.label(t("invite"),text+(focus?3:0),y+5,room-3,PanelUi.FAINT,false);
        ui.zone("invite",x,y,w-22,18,()->{ screen.focus(invite); invite.click(ui,ui.mx-text); });
        boolean ready=!invite.text().isBlank();
        ui.button("invite.send",x+w-19,y,19,18,Icon.PLUS,"",ready?Kind.PRIMARY:Kind.NORMAL,ready,this::send);
        y+=22;
        // Players of this server who are not invited yet.
        var connection=Minecraft.getInstance().getConnection();
        if (connection==null) return;
        String typed=invite.text().strip().toLowerCase(Locale.ROOT);
        var s=screen.state();
        var me=Minecraft.getInstance().player.getUUID();
        var names=new ArrayList<String>();
        for (var p:connection.getOnlinePlayers()) {
            var profile=p.getProfile();
            if (profile.id().equals(me) || profile.id().equals(s.owner) || s.guests.containsKey(profile.id()) || !profile.name().toLowerCase(Locale.ROOT).startsWith(typed)) continue;
            names.add(profile.name());
        }
        names.sort(String.CASE_INSENSITIVE_ORDER);
        int cx=x;
        int count=0;
        for (var name:names) {
            if (++count>12) break;
            int size=Math.min(w,ui.width(name,false)+20);
            if (cx+size>x+w) { cx=x; y+=17; }
            boolean over=ui.hover(cx,y,size,15);
            ui.round(cx,y,size,15,4,over?PanelUi.HOVER:PanelUi.RAISED);
            ui.icon(Icon.PLUS,cx+4,y+3.5,8,PanelUi.AQUA);
            ui.label(name,cx+14,y+4,size-17,PanelUi.TEXT,false);
            ui.zone("invite."+name,cx,y,size,15,()->ask(name));
            cx+=size+3;
        }
        if (count>0) y+=19;
    }
    void send() { ask(invite.text().strip()); invite.set(""); }
    private void ask(String name) { if (!name.isEmpty()) screen.set(CinemaServer.INVITE,b->CinemaMessage.text(b,name)); }

    // The show goes on in the browser of another player who agrees to it.
    private void handover() {
        var h=screen.own();
        var status=screen.client.status;
        if (h==null || !h.live()) return;
        line();
        ui.label(t("pass"),x,y,w,PanelUi.WHITE,true);
        y+=13;
        note(t("pass.note"));
        var me=Minecraft.getInstance().player.getUUID();
        List<CinemaClient.Guest> list=status==null?List.of():status.viewers().stream().filter(v->!v.id().equals(me)).toList();
        if (list.isEmpty()) note(t("pass.none"));
        for (var v:list) {
            person(PanelUi.clean(v.name()),"");
            ui.symbol("pass."+v.name(),x+w-18,y+1,16,Icon.HAND,v.mayRun()?t("pass.go"):t("pass.denied"),PanelUi.AQUA,v.mayRun(),()->{ var s=screen.own(); if (s!=null) { s.handover(v.id()); screen.say(t("pass.sent",PanelUi.clean(v.name())),false); } });
            if (!v.mayRun() && ui.hover(x+w-18,y+1,16,16)) ui.tip(t("pass.denied"));
            y+=21;
        }
    }

    // ---------------------------------------------------------------- status

    private void status() {
        var s=screen.state();
        var h=screen.own();
        var status=screen.client.status;
        boolean live=s.stream!=0;
        row(t("status.show"),live?s.paused?t("state.held"):t("state.live"):screen.screening.projector.on()?t("status.none"):t("state.off"),live?s.paused?PanelUi.AMBER:PanelUi.RED:PanelUi.TEXT);
        if (live) {
            row(t("status.host"),PanelUi.clean(s.hostName),PanelUi.WHITE);
            if (status!=null) {
                row(t("status.time"),ProjectorScreen.clock(status.seconds()));
                row(t("status.speed"),speed(status.kbps()));
            }
        }
        row(t("owner"),s.ownerName.isEmpty()?t("owner.none"):PanelUi.clean(s.ownerName));
        if (h!=null) {
            line();
            ui.label(t("status.own"),x,y,w,PanelUi.WHITE,true);
            y+=13;
            row(t("status.size"),h.surface.width()+" × "+h.surface.height());
            if (h.live()) {
                row(t("status.sent"),h.sentKbps==0?t("status.idle"):t("fps",h.sentFps)+" · "+speed(h.sentKbps));
                row(t("status.encoder"),h.encoder.isEmpty()?"—":h.encoder);
                if (h.frameMillis>0) row(t("status.frame"),String.format(Locale.ROOT,"%.1f ",h.frameMillis)+t("ms"));
                if (h.congested>0) row(t("status.slow"),Integer.toString(h.congested),PanelUi.AMBER);
            }
        }
        var viewer=screen.client.viewer(s.stream);
        if (viewer!=null) {
            line();
            ui.label(t("status.mine"),x,y,w,PanelUi.WHITE,true);
            y+=13;
            if (viewer.width>0) row(t("status.size"),viewer.width+" × "+viewer.height);
            row(t("status.got"),t("fps",viewer.fps)+" · "+speed(viewer.kbps));
            row(t("status.decoder"),switch (viewer.decoder()) { case "gpu" -> t("decoder.gpu"); case "cpu" -> t("decoder.cpu"); case "none" -> t("decoder.none"); default -> "—"; },viewer.decoder().equals("none")?PanelUi.AMBER:PanelUi.TEXT);
            row(t("status.delay"),viewer.delay()+" "+t("ms"));
        }
        line();
        ui.label(t("module"),x,y,w,PanelUi.WHITE,true);
        y+=13;
        switch (MediaRuntime.state()) {
            case READY -> row("FFmpeg",t("module.ready"),PanelUi.GREEN);
            case WORKING -> {
                double p=MediaRuntime.progress();
                row("FFmpeg",t("module.loading")+" "+Math.round(p*100)+"%",PanelUi.AQUA);
                ui.round(x,y,w,3,1.5,0xff33425f);
                ui.round(x,y,Math.max(3,w*p),3,1.5,PanelUi.AQUA);
                y+=9;
            }
            case FAILED -> {
                row("FFmpeg",t("module.failed"),PanelUi.AMBER);
                if (!MediaRuntime.problem().isEmpty()) note(PanelUi.clean(MediaRuntime.problem()));
                button("module",Icon.RELOAD,t("again"),Kind.NORMAL,true,()->{ MediaRuntime.retry(); CinemaClient.prepare(); });
            }
            default -> {
                row("FFmpeg",t("module.idle"));
                note(t("module.note"));
            }
        }
        if (!live || status==null) return;
        line();
        ui.label(t("viewers"),x,y,w-40,PanelUi.WHITE,true);
        ui.right(Integer.toString(status.count()),x+w,y,40,PanelUi.MUTED,false);
        y+=13;
        // The server tells the names only to players who may run the projector.
        if (status.viewers().isEmpty() && status.count()>0) { note(t("viewers.hidden")); return; }
        if (status.viewers().isEmpty()) note(t("viewers.none"));
        for (var v:status.viewers()) {
            String text=v.picture()?v.delay()+" "+t("ms"):t("viewer.sound");
            ui.icon(v.picture()?Icon.EYE:Icon.VOLUME,x,y,9,v.picture()?PanelUi.AQUA:PanelUi.MUTED);
            int side=ui.width(text,false);
            ui.label(PanelUi.clean(v.name()),x+13,y,w-19-side,PanelUi.TEXT,false);
            ui.right(text,x+w,y,side+2,v.picture() && v.delay()>1500?PanelUi.AMBER:PanelUi.MUTED,false);
            y+=13;
        }
        if (status.count()>status.viewers().size()) note(t("viewers.more",status.count()-status.viewers().size()));
    }
    private static String speed(int kbps) { return kbps<1000?t("kbps",kbps):t("mbps",String.format(Locale.ROOT,"%.1f",kbps/1000.0)); }

    // ---------------------------------------------------------------- personal

    private void personal() {
        var p=screen.client.prefs();
        note(t("personal.note"));
        y+=ui.slider("my.volume",x,y,w,t("myVolume"),"%",p.volume,0,150,1,!p.muted,v->p.volume=v,p::save)+5;
        own("my.mute",t("my.mute"),p.muted,()->p.muted=!p.muted);
        own("my.hidden",t("my.hidden"),p.hidden,()->p.hidden=!p.hidden);
        own("my.beam",t("my.beam"),p.beam,()->p.beam=!p.beam);
        own("my.glow",t("my.glow"),p.glow,()->p.glow=!p.glow);
        line();
        caption(t("hrtf"));
        y+=ui.segments("my.hrtf",x,y,w,new String[]{t("hrtf.game"),t("on"),t("off")},p.hrtf,true,v->{ p.hrtf=v; p.save(); })+3;
        note(t("hrtf.note"));
        caption(t("decoder"));
        y+=ui.segments("my.decoder",x,y,w,new String[]{t("decoder.auto"),t("on"),t("off")},p.hardwareDecoder,true,v->{ p.hardwareDecoder=v; p.save(); })+3;
        own("my.encoder",t("encoder"),p.hardwareEncoder,()->p.hardwareEncoder=!p.hardwareEncoder);
        note(t("hardware.note"));
        caption(t("maxHeight"));
        int[] heights={480,720,1080,1440};
        int chosen=0;
        for (int i=0;i<heights.length;i++) if (p.maxHeight>=heights[i]) chosen=i;
        y+=ui.segments("my.height",x,y,w,new String[]{"480","720","1080","1440"},chosen,true,v->{ p.maxHeight=heights[v]; p.save(); })+5;
        y+=ui.slider("my.shows",x,y,w,t("maxShows"),"",p.maxShows,1,6,1,true,v->p.maxShows=v,p::save)+5;
        y+=ui.slider("my.distance",x,y,w,t("distance"),"",p.distance,16,192,8,true,v->p.distance=v,p::save)+5;
    }
    private void own(String id,String text,boolean on,Runnable change) {
        y+=ui.toggle(id,x,y,w,text,on,true,()->{ change.run(); screen.client.prefs().save(); })+1;
    }
}
