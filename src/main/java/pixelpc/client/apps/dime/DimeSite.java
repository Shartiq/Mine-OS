package pixelpc.client.apps.dime;

import java.io.IOException;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import pixelpc.client.DesktopApp;
import pixelpc.client.DesktopAudio;

import static pixelpc.client.apps.dime.Lobby.*;
import static pixelpc.client.apps.dime.DimeMoney.*;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import pixelpc.Control;
import pixelpc.Slots;
import pixelpc.Crash;
import pixelpc.Plinko;
import pixelpc.Roulette;

public final class DimeSite {
    private boolean wallet,linked,confirm,withdraw;
    private final DimeProfile profile=new DimeProfile(this);
    private String amount="",notice="";
    private int waiting,offset;
    private long revision=-1,bank,balance;
    private final RoundEffects effects=new RoundEffects();
    private boolean visible;
    private final Flight flight=new Flight();
    private long nextLaunch;
    private final AutoSpin auto=new AutoSpin();
    private final Reels reels=new Reels();
    private final PlinkoBoard pins=new PlinkoBoard();
    private final CardTable cards=new CardTable();
    private final PrivatePoker rooms=new PrivatePoker(this,this::sendPoker);
    private final PokerTable poker=new PokerTable(this,this::sendPoker);
    private final PokerReview review=new PokerReview(this,poker,this::sendPoker);
    private final Wheel wheel=new Wheel();
    private final String[] bets={"0.50","0.50","0.50","0.50","0.50"};
    private boolean editingBet;
    private String draft="";
    private record Entry(String date,long delta,String amount,String after,long stake,Slots result,int crash,int stop,Plinko ball,CardTable.View hand,int number,boolean poker) {}
    private long stake() { return bet(bets[ui.game]); }

    private void setStake(long cents) {
        if (cents<1 || cents>999_999_999_999_999_999L) {
            notice=cents<1?"low":"limit";
            return;
        }
        bets[ui.game]=format(cents).split(" ")[0];
        notice="";
    }

    private void editBet(String value) {
        if (value.matches("[0-9]{0,16}([.,][0-9]{0,2})?")) draft=value;
    }

    private boolean finishBet() {
        if (!editingBet) return true;
        editingBet=false;
        if (draft.isEmpty()) return true;
        long cents=bet(draft);
        if (cents==0) { notice="invalid"; return false; }
        setStake(cents);
        return true;
    }

    private void drawBet(GuiGraphicsExtractor g,int x,boolean locked) {
        box(g,x,183,277-x,28,NAV);
        if (flight.active()) {
            text(g,tr("bet")+" "+format(flight.stake),x+5,193,267-x,WHITE);
            return;
        }
        boolean all=available()>0 && stake()==available();
        box(g,x,183,176-x,28,editingBet?0xff423875:hover(x,183,176-x,28)?HOVER:TILE);
        text(g,tr("bet"),x+4,186,168-x,SUB);
        text(g,editingBet?draft+"_":format(stake()),x+4,198,168-x,all?GOLD:WHITE);
        button(g,179,183,25,28,"÷2",TILE,locked?SUB:WHITE);
        button(g,207,183,25,28,"×2",TILE,locked?SUB:WHITE);
        button(g,235,183,42,28,tr("allIn"),all?0xff534024:TILE,locked?SUB:GOLD);
    }

    private void tone(float pitch) {
        if (visible && ui.sound && !DesktopAudio.muted()) ctx.mc().getSoundManager().play(
            SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_CHIME.value(),pitch,.11f*DesktopAudio.gain()));
    }
    private void spin() {
        if (waiting>0 || reels.running() || !linked) return;
        if (revision<0) { request("sync"); return; }
        if (balance<stake()) { notice="low"; return; }
        request("spin "+revision+" "+stake()+" "+reels.width());
    }
    private java.util.List<Entry> entries=java.util.List.of();
    private static final java.time.format.DateTimeFormatter DATE=java.time.format.DateTimeFormatter
        .ofPattern("dd.MM HH:mm").withZone(java.time.ZoneId.systemDefault());

    public void registration(boolean registered) {
        if (!registered) auto.stop();
        linked=registered;
        if (linked) request(profile.visible?"profile":"sync");
        else {
            wallet=confirm=false;
            revision=-1;
            effects.clear();
            profile.close();
            entries=java.util.List.of();
            cards.reset();
            review.close();
            poker.reset();
            rooms.reset();
            wheel.clear();
            flight.clear();
        }
    }
    private int activeGame() { return !visible || wallet || profile.visible || !linked?-1:ui.game; }
    public void tick(boolean visible) {
        this.visible=visible;
        review.tick();
        if (waiting>0 && --waiting==0) failed();
        if (linked && waiting==0 && revision>=0 && flight.check() && ClientPlayNetworking.canSend(Control.TYPE))
            ClientPlayNetworking.send(new Control("dime",ctx.account().toString(),"watch "+flight.id));
        float cuePoker=rooms.online?rooms.tick(activeGame()==5,ui.animations):poker.tick(activeGame()==5 && !review.visible,ui.animations);
        if (cuePoker>0) tone(cuePoker);
        float click=wheel.tick();
        if (click>0 && ui.game==4 && !wallet) tone(click);
        float sound=cards.tick();
        if (sound>0 && ui.game==3 && !wallet) tone(sound);
        float pitch=pins.tick();
        if (pitch>0 && ui.game==2 && !wallet) tone(pitch);
        int stop=reels.tick();
        boolean slotsVisible=activeGame()==0 && !cards.open() && !flight.active() && !pins.moving() && !wheel.moving();
        if ((auto.choosing || auto.running()) && auto.next(slotsVisible,waiting>0 || reels.running(),revision,bet(bets[0]),balance)) spin();
        if (stop>0 && ui.game==0 && !wallet)
            tone(.65f+stop*.2f);
        boolean moving=switch (ui.game) {
            case 0 -> reels.running();
            case 2 -> pins.moving();
            case 3 -> cards.moving();
            case 4 -> wheel.moving();
            default -> false;
        };
        float cue=effects.tick(activeGame(),moving,balance,System.nanoTime());
        if (cue>0 && ui.sound && !DesktopAudio.muted())
            ctx.mc().getSoundManager().play(SimpleSoundInstance.forUI(
                (cue<.6f?SoundEvents.NOTE_BLOCK_BASS:SoundEvents.NOTE_BLOCK_BELL).value(),cue,.16f*DesktopAudio.gain()));
    }
    private void failed() {
        auto.stop();
        revision=-1;
        effects.clear();
        notice="unavailable";
        confirm=false;
    }
    private void request(String value) {
        if (!linked || waiting>0) return;
        if (!ClientPlayNetworking.canSend(Control.TYPE)) { failed(); return; }
        confirm=false;
        waiting=160;
        notice="loading";
        ClientPlayNetworking.send(new Control("dime",ctx.account().toString(),value));
    }
    private void sendPoker(String command) {
        if (linked && ClientPlayNetworking.canSend(Control.TYPE))
            ClientPlayNetworking.send(new Control("dime",ctx.account().toString(),command));
    }
    public void receive(Control cmd) {
        if (!linked || !cmd.target().equals(ctx.account().toString())) return;
        if (cmd.value().startsWith("h ")) { review.receive(cmd.value()); return; }
        if (cmd.value().startsWith("m ")) {
            boolean playing=rooms.playing();
            boolean result=cmd.value().startsWith("m end ") && !rooms.finished();
            rooms.receive(cmd.value(),ui.animations);
            if (rooms.online && rooms.playing() && !rooms.finished()) review.close();
            if ((result || !playing && rooms.playing()) && waiting==0) request("sync");
            return;
        }
        if (cmd.value().startsWith("p ")) {
            poker.receive(cmd.value(),ui.animations);
            return;
        }
        if (cmd.value().startsWith("flight ")) {
            String[] fields=cmd.value().split(" ");
            try {
                if (fields.length==4 && flight.active() && fields[1].equals(Long.toString(flight.id)))
                    flight.sync(flight.id,Long.parseLong(fields[2]),Long.parseLong(fields[3]));
            } catch (NumberFormatException bad) { failed(); }
            return;
        }
        waiting=0;
        confirm=false;
        String response=cmd.value();
        boolean snapshot=response.startsWith("profile\n");
        if (snapshot) {
            int split=response.indexOf("\n--\n");
            if (split<0) { failed(); return; }
            try {
                var stats=pixelpc.DimeStats.decode(response.substring(8,split));
                if (profile.visible) profile.load(stats);
            } catch (RuntimeException bad) { failed(); return; }
            response=response.substring(split+4);
        }
        String[] lines=response.split("\n");
        String[] header=lines[0].split(" ");
        boolean playing=header.length==8 && header[4].equals("bj");
        if (header.length!=(playing?8:header[0].equals("active")?7:4) || lines.length>51) { failed(); return; }
        try {
            var rows=new java.util.ArrayList<Entry>();
            for (int i=1;i<lines.length;i++) {
                String[] fields=lines[i].split(" ");
                Plinko ball=fields.length==8 && fields[4].equals("plinko")?
                    new Plinko(Integer.parseInt(fields[5]),Integer.parseInt(fields[6]),Integer.parseInt(fields[7])):null;
                CardTable.View hand=fields.length==8 && fields[4].equals("bj")?
                    new CardTable.View(Long.parseLong(fields[3]),fields[5],fields[6],fields[7]):null;
                int number=fields.length==6 && fields[4].equals("wheel")?Integer.parseInt(fields[5]):-1;
                boolean pokerRow=fields.length==6 && fields[4].equals("poker");
                boolean rocket=(fields.length==6 || fields.length==7) && fields[4].equals("crash");
                int cash=rocket?Integer.parseInt(fields[5]):0;
                int stop=rocket && fields.length==7?Integer.parseInt(fields[6]):0;
                if (number>36) { failed(); return; }
                if (!pokerRow && number<0 && hand==null && ball==null && fields.length!=3 && fields.length!=5 && !rocket) { failed(); return; }
                long delta=Long.parseLong(fields[1]);
                Slots result=fields.length==5?new Slots(Integer.parseInt(fields[4])):null;
                rows.add(new Entry(DATE.format(java.time.Instant.ofEpochSecond(Long.parseLong(fields[0]))),delta,
                    (delta<0?"-":"+")+format(Math.abs(delta)),format(Long.parseLong(fields[2])),
                    fields.length==3?0:Long.parseLong(fields[3]),result,cash,stop,ball,hand,number,pokerRow));
            }
            long before=balance;
            long nextRevision=Long.parseLong(header[1]);
            boolean freshRound=revision>=0 && nextRevision>revision && !snapshot;
            if (revision!=nextRevision) wheel.clear();
            revision=nextRevision;
            bank=Long.parseLong(header[2]);
            balance=Long.parseLong(header[3]);
            entries=rows;
            auto.receive(header[0],revision,rows.isEmpty() || rows.getFirst().result==null?0:rows.getFirst().stake);
            offset=0;
            notice=header[0].equals("ok") || header[0].equals("spun") && wallet?"":header[0];
            if (notice.equals("rolled")) {
                if (entries.isEmpty() || entries.getFirst().number<0) { failed(); return; }
                wheel.begin(entries.getFirst().number,ui.animations && ui.game==4 && !wallet);
                notice="";
            }
            boolean dealt=notice.equals("dealt") || notice.equals("settled");
            CardTable.View table=playing?new CardTable.View(Long.parseLong(header[5]),header[6],header[7],"turn"):
                entries.isEmpty()?null:entries.getFirst().hand;
            cards.update(table,dealt && ui.animations);
            if (dealt) notice="";
            if (header.length==7) {
                flight.sync(Long.parseLong(header[4]),Long.parseLong(header[5]),Long.parseLong(header[6]));
                notice="active";
            } else {
                if (flight.active()) nextLaunch=System.nanoTime()+800_000_000L;
                flight.clear();
            }
            if (notice.equals("cashed") || notice.equals("bust")) notice="";
            if (!entries.isEmpty() && entries.getFirst().result!=null) {
                boolean fresh=notice.equals("spun");
                if (fresh || revision==0 || !selectedWidth)
                    reels.start(entries.getFirst().result,fresh && ui.animations);
            }
            if (notice.equals("dropped")) {
                notice="";
                if (entries.isEmpty() || entries.getFirst().ball==null) { failed(); return; }
                pins.begin(entries.getFirst().ball,ui.animations);
            }
            if (notice.equals("done") || notice.equals("withdrawn")) { amount=""; feedback(); }
            if (freshRound && activeGame()>=0) {
                int game=RoundEffects.gameFor(header[0]);
                if (game==ui.game && !rows.isEmpty()) {
                    Entry last=rows.getFirst();
                    effects.begin(game,before,balance,last.stake,last.delta,ui.animations,System.nanoTime());
                } else if ((playing && ui.game==3 || flight.active() && ui.game==1) && balance!=before) {
                    effects.begin(ui.game,before,balance,0,0,ui.animations,System.nanoTime());
                } else effects.clear();
            }
            if (profile.visible && !snapshot) request("profile");
        } catch (IllegalArgumentException | java.time.DateTimeException e) { failed(); }
    }
    public boolean walletButton(double x,double y) {
        if (!wallet && ui.game==5) return !linked && x>=285 && x<412 && y>=183 && y<211;
        if (!wallet && (ui.game>=0 && ui.game<=4))
            return (x>=282 && x<382 && y>=27 && y<45) ||
                (!linked && x>=285 && x<412 && y>=183 && y<211);
        return lobby() && x>=227 && x<322 && y>=27 && y<45;
    }
    private void transfer() {
        if (flight.active() || cards.open()) return;
        if (waiting>0 || revision<0) return;
        long sum=parse(amount);
        if (sum==0) notice="invalid";
        else if (withdraw && sum>balance) notice="shortfall";
        else if (!withdraw && sum>bank) notice="funds";
        else if (confirm) request((withdraw?"withdraw ":"")+revision+" "+sum);
        else { confirm=true; notice=""; }
    }
    private void change(String value) {
        if (waiting!=0 || !value.matches("[0-9]{0,8}([.,][0-9]{0,2})?")) return;
        amount=value;
        confirm=false;
        notice="";
    }
    private void walletClick(int x,int y) {
        if (y>=27 && y<45) {
            if (x<edge()+85) wallet=false;
            else if (x>=382) request("sync");
            else if (waiting==0 && x>=edge()+89 && x<378) {
                withdraw=x>=edge()+190;
                change("");
            }
        } else if (y>=89 && y<109) {
            if (cards.open()) { wallet=false; show(3); return; }
            if (flight.active()) { wallet=false; show(1); return; }
            if (x>=305 && x<412) transfer();
            else if (x>=200 && x<302 && waiting==0 && revision>=0) {
                if (!withdraw) change(new String[]{"1","5","10"}[(x-200)/34]);
                else {
                    change("");
                    if (balance==0) notice="shortfall";
                    else if (balance>9_999_999_999L) notice="bankLimit";
                    else {
                        change(java.math.BigDecimal.valueOf(balance,2).toPlainString());
                        transfer();
                    }
                }
            }
            else if (x<200) change("");
        }
    }
    private void drawWallet(GuiGraphicsExtractor g,int x) {
        button(g,x,27,77,18,"< "+tr("back"),TILE,WHITE);
        button(g,x+81,27,97,18,tr("deposit"),withdraw?TILE:BLUE,WHITE);
        button(g,x+182,27,378-x-182,18,tr("withdraw"),withdraw?BLUE:TILE,WHITE);
        button(g,382,27,30,18,"R",TILE,WHITE);
        int w=(408-x)/2;
        for (int i=0;i<2;i++) {
            int left=x+i*(w+4);
            box(g,left,50,w,34,i==0?0xff392f64:TILE);
            text(g,i==0?"Dime Casino":"MineBank",left+7,55,w-12,SUB);
            text(g,revision<0?"—":format(i==0?balance:bank),left+7,69,w-12,i==0?GOLD:WHITE);
        }
        box(g,x,89,196-x,20,TILE);
        text(g,amount.isEmpty()?"0.00 Ɛ":amount+(confirm?" Ɛ":"_"),x+5,95,188-x,WHITE);
        if (withdraw) button(g,200,89,102,20,tr("withdrawAll"),TILE,GOLD);
        else for (int i=0;i<3;i++) button(g,200+i*34,89,32,20,(i==0?"1":i==1?"5":"10")+" Ɛ",TILE,GOLD);
        button(g,305,89,107,20,cards.open()?"Blackjack":flight.active()?"Crash":tr(confirm?"confirm":withdraw?"withdraw":"deposit"),waiting>0?TILE:BLUE,WHITE);
        String direction=withdraw?"Dime → MineBank":"MineBank → Dime";
        boolean success=notice.equals("done") || notice.equals("withdrawn");
        text(g,notice.isEmpty()?direction:tr(notice),x,114,412-x,success?ACCENT[3]:confirm?GOLD:SUB);
        text(g,tr("journal"),x,130,202,WHITE);
        text(g,tr("after"),320,130,92,SUB);
        if (entries.isEmpty()) text(g,tr("empty"),x,153,280,SUB);
        for (int i=0;i<4 && offset+i<entries.size();i++) {
            Entry row=entries.get(offset+i);
            int y=142+i*18;
            box(g,x,y,408-x,16,TILE);
            text(g,row.date,x+4,y+4,69,SUB);
            if (row.poker) text(g,"Poker",x+79,y+4,34,GOLD);
            else if (row.number>=0) text(g,"R "+row.number,x+79,y+4,34,GOLD);
            else if (row.hand!=null) text(g,"BJ",x+84,y+4,24,GOLD);
            else if (row.ball!=null) text(g,"P "+row.ball.label(row.ball.column(row.ball.rows()))+"×",x+77,y+4,36,ACCENT[2]);
            else if (row.crash!=0) text(g,Crash.label(Math.abs(row.crash)),x+77,y+4,36,row.crash>0?ACCENT[3]:ACCENT[1]);
            else if (row.result==null) text(g,row.amount.startsWith("-")?"→ MB":"← MB",x+78,y+4,34,ACCENT[4]);
            else for (int j=0;j<row.result.width();j++) Reels.icon(g,row.result.symbol(j),x+74+j*10,y+3,1);
            text(g,row.amount,222,y+4,94,row.amount.startsWith("-")?ACCENT[1]:ACCENT[3]);
            text(g,row.after,320,y+4,87,WHITE);
        }
        if (entries.size()>4) {
            int y=142+offset*60/(entries.size()-4);
            g.fill(410,y,413,y+10,BLUE);
        }
    }

    private String account="";
    public void account(String label) { account=label; }
    private static final int BG=0xff10151f, NAV=0xff181f2b, TILE=0xff232d3c, HOVER=0xff344357,
        WHITE=0xfff4f7ff, SUB=0xffb3c4da, GOLD=0xffffcc64, BLUE=0xff8965fb;
    private static final int[] ACCENT={0xffffbb55,0xffff709a,0xffbc98ff,0xff58ecc5,0xff7ac4ff,0xffffd380};
    private static final String[] PAGES={"home","favorites","recent","settings"};
    private static Identifier texture(String name) {
        return Identifier.fromNamespaceAndPath("pixelpc","textures/gui/dime/"+name+".png");
    }
    private static final Identifier LOGO=texture("logo"), ICON=texture("icon");
    private static final Identifier[] COVER=new Identifier[5], HERO=new Identifier[5];
    static {
        for (int i=0;i<5;i++) { COVER[i]=texture("game"+i); HERO[i]=texture("hero"+i); }
    }
    private final DesktopApp.Context ctx;
    private final Lobby ui=new Lobby();
    private final Path prefs;
    private boolean loaded,saveError;
    private int mx,my;
    private long transition;
    public DimeSite(DesktopApp.Context ctx) {
        this.ctx=ctx;
        prefs=FabricLoader.getInstance().getConfigDir().resolve("dime").resolve(ctx.account()+".properties");
    }
    public String title() { return "Dime Casino"; }
    public int order() { return 53; }

    public int background() { return BG; }
    public void open() {
        auto.stop();
        if (!loaded) {
            try { ui.load(prefs); } catch (IOException | IllegalArgumentException ex) { saveError=true; }
            loaded=true;
        }
        review.close();
        poker.level=ui.botLevel;
        poker.settings=false;
        profile.close();
        effects.clear();
        editingBet=false;
        wallet=confirm=false;
        amount="";
        ui.go(HOME);
        feedback();
    }
    public void focus(boolean active) { if (!active) { ui.search=false; auto.stop(); } }
    private void save() {
        try { ui.save(prefs); saveError=false; } catch (IOException ex) { saveError=true; }
    }
    private void feedback() {
        transition=System.nanoTime();
        if (visible && ui.sound && !DesktopAudio.muted()) ctx.mc().getSoundManager().play(
            SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_CHIME.value(),1.62f,.09f*DesktopAudio.gain()));
    }
    String tr(String id) { return Component.translatable("gui.pixelpc.dime."+id).getString(); }
    private void art(GuiGraphicsExtractor g,Identifier id,int x,int y,int w,int h) {
        g.blit(RenderPipelines.GUI_TEXTURED,id,x,y,0f,0f,w,h,w,h);
    }
    public void icon(GuiGraphicsExtractor g) { art(g,ICON,0,0,21,21); }
    void text(GuiGraphicsExtractor g,String s,int x,int y,int width,int color) {
        var font=ctx.mc().font;
        if (font.width(s)>width && (s.contains("Ɛ") || s.endsWith("×") || s.endsWith("_"))) {
            g.pose().pushMatrix();
            g.pose().translate(x,y);
            g.pose().scale(width/(float)font.width(s),1f);
            g.text(font,s,0,0,color,false);
            g.pose().popMatrix();
        } else g.text(font,font.plainSubstrByWidth(s,width),x,y,color,false);
    }
    void box(GuiGraphicsExtractor g,int x,int y,int w,int h,int color) {
        g.fill(x+1,y,x+w-1,y+h,color);
        g.fill(x,y+1,x+1,y+h-1,color);
        g.fill(x+w-1,y+1,x+w,y+h-1,color);
    }
    boolean hover(int x,int y,int w,int h) {
        return mx>=x && mx<x+w && my>=y && my<y+h;
    }
    void button(GuiGraphicsExtractor g,int x,int y,int w,int h,String label,int bg,int fg) {
        box(g,x,y,w,h,hover(x,y,w,h)?HOVER:bg);
        var font=ctx.mc().font;
        if (label.contains("Ɛ") && font.width(label)>w-5) {
            text(g,label,x+2,y+(h-8)/2,w-5,fg);
            return;
        }
        String fit=font.plainSubstrByWidth(label,w-3);
        g.text(font,fit,x+(w-font.width(fit))/2,y+(h-8)/2,fg,false);
    }
    public boolean lobby() { return !profile.visible && !wallet && ui.game<0 && ui.section!=SETTINGS; }
    private int edge() { return ui.compact?30:88; }
    private static final int[] STAR={16,16,56,511,254,124,124,238,130};
    private void starIcon(GuiGraphicsExtractor g,int x,int y,int color) {
        for (int i=0;i<STAR.length;i++) for (int j=0;j<9;j++)
            if ((STAR[i] & (1<<j))!=0) g.fill(x+j,y+i,x+j+1,y+i+1,color);
    }
    private void navIcon(GuiGraphicsExtractor g,int page,int y,int color) {
        int x=16;
        y+=8;
        if (page==0) {
            for (int i=0;i<5;i++) g.fill(x-i,y-5+i,x+i+1,y-4+i,color);
            g.fill(x-3,y,x+4,y+4,color);
            g.fill(x,y+1,x+2,y+4,NAV);
        } else if (page==1) {
            starIcon(g,12,y-5,color);
        } else if (page==2) {
            box(g,x-4,y-5,10,10,color);
            box(g,x-3,y-4,8,8,NAV);
            g.fill(x,y-3,x+1,y+1,color);
            g.fill(x,y,x+3,y+1,color);
        } else {
            for (int i=0;i<3;i++) {
                int yy=y-4+4*i,xx=x+(i==1?2:-2);
                g.fill(x-4,yy,x+6,yy+1,color);
                g.fill(xx,yy-1,xx+2,yy+2,color);
            }
        }
    }
    private void sidebar(GuiGraphicsExtractor g) {
        int e=edge();
        g.fill(4,21,e,216,NAV);
        if (!ui.compact) art(g,LOGO,10,28,52,16);
        button(g,e-21,27,17,16,ui.compact?">":"<",TILE,WHITE);
        for (int i=0;i<4;i++) {
            int y=i==3?196:50+18*i;
            boolean on=ui.game<0 && ui.section==i;
            if (on || hover(7,y,e-10,16)) box(g,7,y,e-10,16,on?0xff423875:HOVER);
            navIcon(g,i,y,on?GOLD:SUB);
            if (!ui.compact) text(g,tr(PAGES[i]),26,y+4,e-30,on?WHITE:SUB);
        }
        g.fill(10,106,e-6,107,TILE);
        for (int i=0;i<TITLES.length;i++) {
            int y=110+14*i;
            if (ui.game==i || hover(7,y,e-10,14)) box(g,7,y,e-10,14,ui.game==i?HOVER:TILE);
            if (i==5) poker.cover(g,11,y+1,11,13);
            else art(g,COVER[i],11,y+1,11,13);
            if (!ui.compact) text(g,TITLES[i],26,y+4,57,ui.game==i?WHITE:SUB);
        }
    }
    private void settings(GuiGraphicsExtractor g,int x) {
        text(g,tr("settings"),x,36,240,GOLD);
        for (int i=0;i<2;i++) {
            int y=58+i*34;
            boolean on=i==0?ui.sound:ui.animations;
            box(g,x,y,410-x,28,TILE);
            text(g,tr(i==0?"sound":"animations"),x+9,y+10,205,WHITE);
            button(g,345,y+5,57,18,tr(on?"yes":"no"),on?BLUE:BG,WHITE);
        }
        text(g,tr(saveError?"error":"local"),x,137,410-x,saveError?0xffff8383:SUB);
    }
    public void render(GuiGraphicsExtractor g,int mx,int my) {
        this.mx=mx; this.my=my;
        g.fill(4,21,420,216,BG);
        sidebar(g);
        int x=edge()+8;
        if (review.visible) review.draw(g,x);
        else if (profile.visible) profile.draw(g,x,account,balance,waiting>0,revision<0);
        else if (wallet) drawWallet(g,x);
        else if (ui.section==SETTINGS && ui.game<0) settings(g,x);
        else content(g,x);
    }
    public void click(double dx,double dy) {
        int x=(int)dx,y=(int)dy;
        if (auto.choosing) {
            auto.stop();
            if (y>=112 && y<137 && x>=159 && x<369 && (x-159)%70<66 && activeGame()==0)
                auto.start((x-159)/70,stake());
            return;
        }
        if (auto.running()) {
            if (x>=285 && x<412 && y>=183 && y<211) { auto.stop(); return; }
            if (x>=edge() && y>=45) return;
            auto.stop();
        }
        if (review.visible) {
            if (x>=edge()) { review.click(x,y,edge()+8); return; }
            review.close();
        }
        if (!finishBet()) return;
        if (profile.visible) {
            if (x>=edge()) {
                if (profile.click(x,y,edge()+8)) request("profile");
                return;
            }
            profile.close();
        }
        if (linked && lobby() && x>=326 && x<390 && y>=27 && y<45) {
            ui.search=false;
            profile.open();
            if (waiting==0) request("profile");
            return;
        }
        if (walletButton(x,y) && linked) {
            effects.clear();
            wallet=true;
            withdraw=confirm=false;
            ui.search=false;
            amount="";
            request("sync");
            return;
        }
        if (wallet && x>=edge()) { walletClick(x,y); return; }
        if (x<edge()) {
            wallet=confirm=false;
            if (y>=27 && y<43 && x>=edge()-21) { ui.compact=!ui.compact; save(); }
            else if (y>=50 && y<104) ui.go((y-50)/18);
            else if (y>=110 && y<194) ui.view((y-110)/14);
            else if (y>=196 && y<212) ui.go(SETTINGS);
            else return;
            feedback();
        } else if (ui.section==SETTINGS && ui.game<0) {
            if (x<345 || x>=402) return;
            if (y>=63 && y<81) ui.sound=!ui.sound;
            else if (y>=97 && y<115) ui.animations=!ui.animations;
            else return;
            save(); feedback();
        } else select(x,y);
    }
    private int cardWidth() { return (416-edge()-8)/TITLES.length-4; }
    private int top(int i) { return 216+i*26; }
    private int limit() {
        if (ui.section==SETTINGS || ui.game>=0 || ui.games().length==0) return 0;
        return Math.max(0,top(ui.games().length)+4-216);
    }
    private void content(GuiGraphicsExtractor g,int x) {
        int w=412-x;
        if (ui.game>=0) {
            detail(g,x,w);
            return;
        }
        box(g,x,27,222-x,18,ui.search?0xff394263:TILE);
        if (ui.search) g.fill(x+2,44,222,45,BLUE);
        text(g,ui.query.isEmpty() && !ui.search?tr("search"):ui.query+(ui.search?"_":""),x+6,32,190-x,ui.search?WHITE:SUB);
        text(g,ui.query.isEmpty()?"Ctrl+F":"×",ui.query.isEmpty()?181:209,32,37,SUB);
        button(g,227,27,95,18,"+ "+(revision<0?tr("wallet"):format(balance)),0xff423875,GOLD);
        if (linked) {
            button(g,326,27,64,18,tr("profile"),TILE,GOLD);
            button(g,392,27,20,18,"@",TILE,SUB);
        } else button(g,326,27,86,18,account,TILE,GOLD);
        int[] list=ui.games();
        ui.offset=Math.min(ui.offset,limit());
        int y=51-ui.offset;
        g.enableScissor(x-1,48,418,216);
        g.pose().pushMatrix();
        if (ui.animations) {
            double t=Math.clamp((System.nanoTime()-transition)/170000000.0,0,1);
            g.pose().translate(0,(float)(4*(1-t)*(1-t)));
        }
        if (list.length==0) {
            text(g,tr(PAGES[ui.section]),x,61,w,WHITE);
            box(g,x,79,w,81,NAV);
            text(g,tr(!ui.query.isEmpty()?"none":ui.section==FAV?"starHint":"recentHint"),x+9,96,w-18,SUB);
            button(g,x+9,120,105,22,tr("all"),BLUE,WHITE);
        } else {
            int featured=list[Math.floorMod(ui.hero,list.length)];
            if (featured==5) poker.cover(g,x,y,w,52);
            else art(g,HERO[featured],x,y,w,52);
            text(g,"DIME  /  "+tr("playable"),x+10,y+6,182,GOLD);
            g.pose().pushMatrix();
            g.pose().translate(x+9,y+18);
            g.pose().scale(1.7f,1.7f);
            text(g,TITLES[featured],0,0,101,WHITE);
            g.pose().popMatrix();
            text(g,tr("tag"+featured),x+10,y+37,194,SUB);
            if (list.length>1) {
                button(g,390,y+5,17,18,"<",NAV,WHITE);
                button(g,390,y+29,17,18,">",NAV,WHITE);
            }
            text(g,tr(ui.section==HOME?"all":PAGES[ui.section])+"  /  0"+list.length,x,y+61,179,WHITE);
            String label="DIME CASINO";
            text(g,label,411-ctx.mc().font.width(label),y+61,130,SUB);
            int cw=cardWidth();
            for (int i=0;i<list.length;i++) {
                int id=list[i],left=x+i*(cw+4),cy=y+76;
                boolean hot=my>=48 && hover(left,cy,cw,75);
                if (hot && ui.animations) cy-=2;
                if (hot) box(g,left-1,cy-1,cw+2,77,ACCENT[id]);
                if (id==5) poker.cover(g,left,cy,cw,75);
                else art(g,COVER[id],left,cy,cw,75);
                boolean star=ui.favorites.contains(id);
                if (star || hot) {
                    box(g,left+cw-16,cy+2,14,13,0xe0151826);
                    starIcon(g,left+cw-14,cy+4,star?GOLD:WHITE);
                }
                int row=top(i)-ui.offset;
                box(g,x,row,w,24,hover(x,row,w,24)?HOVER:NAV);
                g.fill(x+1,row+3,x+3,row+21,ACCENT[id]);
                text(g,TITLES[id],x+8,row+8,70,WHITE);
                text(g,tr("tag"+id),x+85,row+8,w-109,SUB);
                text(g,">",399,row+8,10,GOLD);
            }
        }
        g.pose().popMatrix();
        g.disableScissor();
        if (limit()>0) {
            int sy=51+ui.offset*114/limit();
            g.fill(415,51,417,213,NAV);
            g.fill(415,sy,417,sy+48,0xff526782);
        }
    }
    private void detail(GuiGraphicsExtractor g,int x,int w) {
        int id=ui.game;
        effects.retain(id);
        button(g,x,27,77,18,"< "+tr("back"),TILE,WHITE);
        if (id==5) {
            if (linked && (!rooms.online || !rooms.playing() || rooms.finished()))
                button(g,x+81,27,197-x,18,tr("phOpen"),0xff115749,WHITE);
            else text(g,"HOLD'EM",x+85,32,192-x,GOLD);
            box(g,386,27,26,18,hover(386,27,26,18)?HOVER:TILE);
            starIcon(g,395,31,ui.favorites.contains(id)?GOLD:SUB);
            if (linked) button(g,282,27,100,18,rooms.header(),0xff423875,GOLD);
            if (linked && rooms.online) rooms.draw(g,x);
            else poker.draw(g,x,linked);
            return;
        }
        text(g,"DIME / "+TITLES[id],x+83,32,195-x,SUB);
        long now=System.nanoTime();
        String cash=!linked?account:revision<0?"—":format(effects.display(balance,now));
        button(g,282,27,100,18,"+ "+cash,0xff423875,GOLD);
        box(g,386,27,26,18,hover(386,27,26,18)?HOVER:TILE);
        starIcon(g,395,31,ui.favorites.contains(id)?GOLD:SUB);
        int cx=(x+412)/2,cy=106;
        switch (id) {
            case 0 -> { drawSlots(g,x); cx=(x+297)/2; cy=99; }
            case 1 -> { drawCrash(g,x); cx=304; cy=75; }
            case 2 -> {
                drawPlinko(g,x);
                var b=pins.board();
                cx=x+(412-x)*(2*b.column(b.rows())+1)/(2*(b.rows()+1));
                cy=154;
            }
            case 3 -> { drawBlackjack(g,x); cy=121; }
            case 4 -> { drawRoulette(g,x); cy=82; }
        }
        effects.draw(g,this,x,cx,cy,ACCENT[id],now);
    }

    private long available() { return ui.game==4?Math.max(0,balance-wheel.total()):balance; }

    private void rouletteClick(int x,int y,int left) {
        if (waiting>0 || wheel.moving() || cards.open() || flight.active()) return;
        if (y>=151 && y<166 && x>=left+250) wheel.clear();
        else if (y>=151 && y<166 && x>=left+190) wheel.undo();
        else if (Wheel.at(x-left,y)!=0) {
            if (!linked) { notice="signin"; return; }
            notice=wheel.add(x-left,y,stake(),balance);
            if (notice.isEmpty()) tone(1.25f);
            return;
        } else return;
        notice="";
    }

    private void roll() {
        if (!linked || waiting>0 || wheel.moving()) return;
        if (revision<0) { request("sync"); return; }
        if (wheel.total()==0) { notice="place"; return; }
        if (wheel.total()>balance) { notice="low"; return; }
        request("wheel "+revision+" "+wheel.ticket());
    }

    private void drawRoulette(GuiGraphicsExtractor g,int x) {
        boolean busy=wheel.moving() || waiting>0 || reels.running() || pins.moving() || cards.moving();
        int left=(x+96)/2;
        if (wheel.moving()) {
            box(g,x,49,412-x,130,NAV);
            wheel.draw(g,ctx.mc().font,x);
            text(g,tr("wheelSpin"),x+152,70,158,GOLD);
            text(g,tr("total")+" "+format(entries.getFirst().stake),x+152,86,158,WHITE);
        } else {
            text(g,tr("history"),left,51,74,SUB);
            Entry last=null;
            int count=0;
            for (Entry row:entries) if (row.number>=0) {
                if (last==null) last=row;
                int u=left+76+count*20;
                box(g,u,48,19,13,Wheel.color(row.number));
                String number=""+row.number;
                text(g,number,u+(19-ctx.mc().font.width(number))/2,51,18,WHITE);
                if (++count==12) break;
            }
            long hot=Wheel.at(mx-left,my);
            wheel.board(g,ctx.mc().font,left,hot,tr("even"),tr("odd"),last==null?-1:last.number);
            text(g,tr("total")+" "+format(wheel.total()),left+2,155,185,GOLD);
            button(g,left+190,151,57,15,tr("undo"),TILE,WHITE);
            button(g,left+250,151,66,15,tr("clear"),TILE,WHITE);
            String status=tr("place");
            int color=SUB;
            if (!linked) status=tr("signin");
            else if (cards.open()) status=tr("bjActive");
            else if (flight.active()) status=tr("active");
            else if (!notice.isEmpty() && !notice.equals("done") && !notice.equals("spun")) status=tr(notice);
            else if (hot!=0) {
                int size=Long.bitCount(hot);
                String name=size==18?tr("outside"+outsideIndex(hot)):size==12?tr("group"):"";
                if (size<12) for (int i=0;i<=36;i++) if (Roulette.covers(hot,i)) name+=i+" ";
                status=name+"  ×"+Roulette.multiplier(hot)+"   /   "+tr("bet")+" "+format(wheel.amount(hot));
            } else if (last!=null && wheel.total()==0) {
                status=tr("landed")+" "+last.number+"   /   "+tr("bet")+" "+format(last.stake)+"   /   "+last.amount;
                color=last.amount.startsWith("-")?ACCENT[1]:ACCENT[3];
            }
            text(g,status,left+2,170,312,color);
        }
        drawBet(g,x,busy);
        button(g,285,183,127,28,busy?"...":!linked?account:cards.open()?"Blackjack":flight.active()?"Crash":
            tr(revision<0?"refresh":"spin"),busy?TILE:BLUE,WHITE);
    }

    private static int outsideIndex(long field) {
        for (int i=0;i<6;i++) if (field==Roulette.outside(i)) return i;
        throw new IllegalArgumentException();
    }

    private boolean canDouble() {
        return cards.open() && cards.view().player().length()==2 && balance>=cards.view().stake()
            && cards.view().stake()*3<=Long.MAX_VALUE-balance;
    }

    private void drawBlackjack(GuiGraphicsExtractor g,int x) {
        var hand=cards.view();
        boolean busy=waiting>0 || cards.moving() || pins.moving() || reels.running();
        cards.draw(g,ctx.mc().font,x,tr("dealer"),tr("player"));
        String status=tr("bjHint");
        int color=SUB;
        if (!linked) status=tr("signin");
        else if (revision<0) status=tr("unavailable");
        else if (busy) status=tr(cards.moving()?"dealing":"loading");
        else if (flight.active()) status=tr("active");
        else if (!notice.isEmpty() && !notice.equals("spun") && !notice.equals("done")) status=tr(notice);
        else if (hand!=null) {
            status=tr("bet")+" "+format(hand.stake());
            if (hand.open()) status+="   /   "+tr("turn");
            else {
                var row=entries.getFirst();
                status+="   /   "+tr(hand.outcome())+"   "+row.amount;
                color=hand.outcome().equals("loss")?ACCENT[1]:hand.outcome().equals("push")?GOLD:ACCENT[3];
            }
        }
        text(g,status,x+3,155,409-x,color);
        text(g,tr(cards.open() && !canDouble()?"noDouble":"bjRules"),x+3,168,409-x,SUB);
        if (cards.open() && revision>=0) {
            button(g,x,183,98,28,tr("hit"),busy?TILE:BLUE,WHITE);
            button(g,x+102,183,98,28,tr("stand"),busy?TILE:0xff117761,WHITE);
            boolean enabled=!busy && canDouble();
            button(g,x+204,183,208-x,28,tr("double"),enabled?0xff61402b:TILE,enabled?GOLD:SUB);
        } else if (cards.open()) {
            button(g,x,183,412-x,28,tr("refresh"),BLUE,WHITE);
        } else {
            drawBet(g,x,busy);
            button(g,285,183,127,28,busy?"...":!linked?account:flight.active()?"Crash":tr(revision<0?"refresh":"deal"),
                busy?TILE:BLUE,WHITE);
        }
    }

    private void drop() {
        if (!linked || waiting>0 || pins.moving()) return;
        if (revision<0) { request("sync"); return; }
        if (balance<stake()) { notice="low"; return; }
        var b=pins.board();
        request("drop "+revision+" "+stake()+" "+b.rows()+" "+b.risk());
    }

    private void drawPlinko(GuiGraphicsExtractor g,int x) {
        var b=pins.board();
        int n=b.rows(),bin=b.column(n);
        Entry last=entries.isEmpty()?null:entries.getFirst();
        boolean match=last!=null && b.equals(last.ball);
        boolean busy=waiting>0 || pins.moving() || reels.running();
        long paid=match?b.payout(last.stake):0;
        for (int i=0;i<3;i++) {
            button(g,x+55*i,49,53,17,tr("risk"+i),b.risk()==i?BLUE:TILE,WHITE);
            button(g,322+30*i,49,28,17,""+(8+i*2),n==8+i*2?BLUE:TILE,WHITE);
        }
        text(g,tr("rows"),283,54,38,SUB);
        pins.render(g,x);
        for (int i=0;i<=n;i++) {
            int left=x+i*(412-x)/(n+1),right=x+(i+1)*(412-x)/(n+1);
            box(g,left,153,right-left-1,13,pins.binColor(i));
            String factor=b.label(i);
            text(g,factor,(left+right-ctx.mc().font.width(factor))/2,156,right-left-1,WHITE);
            if (pins.landed() && bin==i) g.fill(left,165,right-1,167,ACCENT[3]);
        }
        String status=tr("plinkoHint");
        int color=SUB;
        if (!linked) status=tr("signin");
        else if (pins.moving()) status=tr("falling");
        else if (flight.active()) status=tr("active");
        else if (!notice.isEmpty() && !notice.equals("done") && !notice.equals("spun")) status=tr(notice);
        else if (match && pins.landed()) {
            status=tr("bet")+" "+format(last.stake)+"  /  "+b.label(bin)+"×  /  "+tr("paid")+" "+format(paid);
            color=paid>=last.stake?ACCENT[3]:ACCENT[1];
        }
        text(g,status,x+3,170,409-x,color);
        drawBet(g,x,busy);
        button(g,285,183,127,28,busy?"...":!linked?account:cards.open()?"Blackjack":flight.active()?"Crash":tr(revision<0?"refresh":"drop"),
            busy?TILE:BLUE,WHITE);
    }

    private void crashAction() {
        if (!linked || waiting>0 || reels.running()) return;
        if (revision<0) { request("sync"); return; }
        if (flight.active()) { request("take "+flight.id); return; }
        if (System.nanoTime()<nextLaunch) return;
        if (balance<stake()) { notice="low"; return; }
        request("launch "+revision+" "+stake());
    }
    private void drawCrash(GuiGraphicsExtractor g,int x) {
        boolean active=flight.active();
        Entry last=null;
        box(g,x,50,326-x,102,NAV);
        box(g,330,50,82,102,TILE);
        text(g,tr("flights"),336,56,72,WHITE);
        int count=0;
        for (Entry row:entries) {
            if (row.crash==0) continue;
            if (last==null) last=row;
            int y=71+count*13;
            text(g,Crash.label(row.stop>0?row.stop:Math.abs(row.crash)),335,y,57,row.crash>0?ACCENT[3]:ACCENT[1]);
            text(g,row.crash>0?"+":"−",396,y,12,row.crash>0?ACCENT[3]:ACCENT[1]);
            if (++count==6) break;
        }
        boolean lost=!active && last!=null && last.crash<0;
        int value=active?flight.value():last==null?100:Math.abs(last.crash);
        int color=active?GOLD:lost?ACCENT[1]:ACCENT[3];
        flight.graph(g,x,326,value,color,ui.animations);
        g.pose().pushMatrix();
        g.pose().translate(x+10,60);
        g.pose().scale(2f,2f);
        text(g,Crash.label(value),0,0,74,color);
        g.pose().popMatrix();
        String status=tr("launchHint");
        if (!linked) status=tr("signin");
        else if (revision<0 || (!notice.isEmpty() && !notice.equals("active") && !notice.equals("spun") && !notice.equals("done")))
            status=tr(revision<0?"unavailable":notice);
        else if (active) status=flight.fresh()?tr("estimate")+" "+format(Crash.payout(flight.stake,value)):tr("loading");
        else if (last!=null) status=tr("bet")+" "+format(last.stake)+"   /   "+(lost?tr("bust"):
            tr("paid")+" "+format(Crash.payout(last.stake,value)));
        text(g,status,x+3,155,410-x,color);
        if (!active && !lost && last!=null && last.stop>0)
            text(g,tr("cashAt")+" "+Crash.label(value)+"   /   "+tr("wouldReach")+" "+Crash.label(last.stop),x+3,168,410-x,GOLD);
        else text(g,tr("cap"),x+3,168,410-x,SUB);
        drawBet(g,x,waiting>0 || reels.running());
        String label=!linked?account:cards.open()?"Blackjack":tr(revision<0?"refresh":active?"take":"launch");
        boolean busy=waiting>0 || reels.running() || pins.moving() || System.nanoTime()<nextLaunch;
        button(g,285,183,127,28,busy?"...":label,busy?TILE:active?0xff117761:BLUE,WHITE);
    }

    private boolean won() {
        return !entries.isEmpty() && entries.getFirst().result!=null && entries.getFirst().result.multiplier()>0;
    }

    private boolean selectedWidth;
    private void drawSlots(GuiGraphicsExtractor g,int x) {
        boolean moving=reels.running(), busy=moving || pins.moving() || waiting>0;
        Entry last=entries.isEmpty()?null:entries.getFirst();
        boolean result=last!=null && last.result!=null && last.result.width()==reels.width();
        boolean win=result && won() && !moving;
        box(g,x,50,297-x,98,0xff28203e);
        reels.draw(g,x,297-x,win);
        box(g,301,50,111,98,NAV);
        int width=reels.width();
        for (int n=3;n<=5;n++)
            button(g,303+(n-3)*36,51,34,16,""+n,n==width?BLUE:TILE,n==width?WHITE:SUB);
        for (int i=0;i<5;i++) {
            int y=71+i*12;
            for (int j=0;j<width;j++) Reels.icon(g,i,307+j*11,y,1);
            text(g,"×"+Slots.payouts(width).get(i),367,y,41,WHITE);
        }
        String partial="";
        for (int n=2;n<width;n++) partial+=n+":×"+Slots.partial(n)+" ";
        text(g,partial,304,134,106,SUB);
        String label=tr("center");
        int color=SUB;
        if (!linked) label=tr("signin");
        else if (moving) label=tr("rolling");
        else if (!notice.isEmpty() && !notice.equals("spun") && !notice.equals("done")) label=tr(notice);
        else if (result) {
            int mult=last.result.multiplier();
            label=tr("bet")+" "+format(last.stake)+"   /   "+(win?
                tr("paid")+" "+format(last.stake*mult)+"  ×"+mult:tr("miss"));
            color=win?ACCENT[3]:WHITE;
        }
        text(g,label,x+3,153,408-x,color);
        text(g,tr("leftLine"),x+3,167,408-x,SUB);
        drawBet(g,x,busy || auto.running());
        if (auto.running()) {
            button(g,285,183,127,28,tr("autoStop")+"  "+auto.progress(),0xffa83350,WHITE);
        } else if (linked && !cards.open() && !flight.active() && revision>=0) {
            button(g,285,183,62,28,busy?"...":tr("spin"),busy?TILE:BLUE,WHITE);
            button(g,350,183,62,28,tr("autoSpin"),busy?TILE:0xff176a60,busy?SUB:WHITE);
        } else button(g,285,183,127,28,busy?"...":!linked?account:cards.open()?"Blackjack":flight.active()?"Crash":tr("refresh"),busy?TILE:BLUE,WHITE);
        if (auto.choosing) {
            g.nextStratum();
            box(g,x,48,412-x,165,0xb6080b18);
            box(g,146,66,232,90,NAV);
            text(g,tr("autoTitle"),159,76,185,GOLD);
            button(g,352,70,19,18,"×",TILE,WHITE);
            text(g,tr("autoStake")+" "+format(stake()),159,95,206,WHITE);
            for (int i=0;i<3;i++) button(g,159+70*i,112,66,25,""+AutoSpin.SERIES[i],BLUE,WHITE);
            text(g,tr("autoHint"),159,142,212,SUB);
        }
    }
    private void show(int id) { effects.clear(); ui.view(Math.floorMod(id,TITLES.length)); feedback(); }
    private void star(int id) { ui.star(id); save(); feedback(); }
    private void select(int x,int y) {
        int left=edge()+8;
        if (x<left || x>=412) return;
        if (ui.game>=0) {
            if (y>=27 && y<45) {
                if (x<left+77) { ui.back(); feedback(); }
                else if (ui.game==5 && linked && x>=left+81 && x<278
                        && (!rooms.online || !rooms.playing() || rooms.finished())) {
                    review.open(rooms.online);
                    feedback();
                }
                else if (ui.game==5 && linked && x>=282 && x<382) {
                    String code=rooms.copyCode();
                    if (code.isEmpty()) { poker.settings=false; rooms.toggle(); }
                    else ctx.mc().keyboardHandler.setClipboard(code);
                }
                else if (x>=386) star(ui.game);
            } else if (ui.game==5) {
                if (linked && rooms.online) rooms.click(x,y,left);
                else if (linked) {
                    poker.click(x,y,left);
                    if (ui.botLevel!=poker.level) {
                        ui.botLevel=poker.level;
                        save();
                        feedback();
                    }
                }
            } else if (ui.game>=0 && ui.game<=4) {
                if (pins.moving() || cards.moving() || wheel.moving()) return;
                if (ui.game==0 && x>=303 && x<411 && y>=51 && y<67 && (x-303)%36<34
                        && waiting==0 && !reels.running() && !auto.running()) {
                    reels.select(3+(x-303)/36);
                    if (!entries.isEmpty() && entries.getFirst().result!=null
                            && entries.getFirst().result.width()==reels.width())
                        reels.start(entries.getFirst().result,false);
                    selectedWidth=true;
                    notice="";
                    feedback();
                    return;
                }
                if (ui.game==4 && y<183 && !reels.running()) {
                    rouletteClick(x,y,(left+96)/2);
                    return;
                }
                if (ui.game==2 && y>=49 && y<66 && waiting==0) {
                    var b=pins.board();
                    if (x<left+165 && (x-left)%55<53) pins.select(b.rows(),(x-left)/55);
                    else if (x>=322 && (x-322)%30<28) pins.select(8+2*((x-322)/30),b.risk());
                    else return;
                    notice="";
                    feedback();
                    return;
                }
                if (y>=183 && y<211 && waiting==0 && !reels.running()) {
                    if (notice.equals("low")) notice="";
                    if (cards.open()) {
                        if (ui.game!=3) show(3);
                        else if (revision<0) request("sync");
                        else if (x<left+98) request("hit "+revision);
                        else if (x>=left+102 && x<left+200) request("stand "+revision);
                        else if (x>=left+204 && canDouble()) request("double "+revision);
                        return;
                    }
                    if (flight.active() && ui.game!=1) { show(1); return; }
                    if (ui.game==0 && linked && revision>=0 && x>=347) {
                        if (x>=350) {
                            if (balance<stake()) notice="low";
                            else auto.choosing=true;
                        }
                        return;
                    }
                    if (x>=285) {
                        if (ui.game==4) roll();
                        else if (ui.game==3) {
                            if (revision<0) request("sync");
                            else if (balance<stake()) notice="low";
                            else request("deal "+revision+" "+stake());
                        } else if (ui.game==2) drop();
                        else if (ui.game==1) crashAction();
                        else spin();
                    } else if (flight.active()) return;
                    else if (x<176) { editingBet=true; draft=""; }
                    else if (x>=179 && x<204) setStake(Math.max(1,stake()/2));
                    else if (x>=207 && x<232) setStake(stake()*2);
                    else if (x>=235 && x<277) setStake(available());
                }
            } else if (y>=198 && y<214) {
                if (x<left+82) show(ui.game-1);
                else if (x>=323) show(ui.game+1);
            }
            return;
        }
        ui.search=false;
        if (y>=27 && y<45 && x<222) {
            if (x>=198 && !ui.query.isEmpty()) ui.query="";
            ui.search=true; ui.offset=0;
            return;
        }
        if (y<48) return;
        int[] list=ui.games();
        if (list.length==0) {
            if (x>=left+9 && x<left+114 && y>=120 && y<142) { ui.go(HOME); feedback(); }
            return;
        }
        y+=ui.offset;
        if (y>=51 && y<103) {
            if (list.length>1 && x>=390) {
                ui.hero=Math.floorMod(ui.hero+(y<77?-1:1),list.length);
                feedback();
            } else show(list[Math.floorMod(ui.hero,list.length)]);
        } else if (y>=127 && y<202) {
            int stride=cardWidth()+4,i=(x-left)/stride,local=(x-left)%stride;
            if (i<list.length && local<cardWidth()) {
                if (local>=cardWidth()-16 && y<143) star(list[i]);
                else show(list[i]);
            }
        } else if (y>=216) {
            int i=(y-216)/26;
            if (i<list.length && y<top(i)+24) show(list[i]);
        }
    }
    public boolean scroll(double x,double y,double delta) {
        if (review.visible) { review.scroll(delta); return true; }
        if (profile.visible) { profile.scroll(delta); return true; }
        if (wallet) {
            offset=Math.clamp(offset-(int)Math.signum(delta),0,Math.max(0,entries.size()-4));
            return true;
        }
        if (x<edge() || y<48 || ui.game>=0 || ui.section==SETTINGS) return false;
        ui.offset=Math.clamp(ui.offset-(int)Math.signum(delta)*26,0,limit());
        return true;
    }
    public boolean type(String input) {
        if (profile.visible || review.visible) return true;
        if (wallet) { change(amount+input); return true; }
        if (ui.game==5 && rooms.inputActive()) { rooms.type(input); return true; }
        if (editingBet) { editBet(draft+input); return true; }
        if (!ui.search) return false;
        if (ui.query.length()+input.length()<=24 && input.chars().noneMatch(Character::isISOControl))
            ui.query+=input;
        ui.offset=0;
        return true;
    }
    public boolean key(KeyEvent e) {
        int key=e.key();
        if (auto.choosing || auto.running()) {
            if (key==256) { auto.stop(); return true; }
            if (auto.choosing) return true;
            if (key==263 || key==262 || key==70 && (e.modifiers()&2)!=0) auto.stop();
        }
        if (review.visible) {
            if (key==256) review.back();
            else if (key==264 || key==265) review.scroll(key==264?-1:1);
            return true;
        }
        if (profile.visible) { if (key==256) profile.back(); return true; }
        if (wallet) {
            if (key==256) { wallet=confirm=false; return true; }
            if (key==259 && !amount.isEmpty()) change(amount.substring(0,amount.length()-1));
            if (e.isPaste()) change(ctx.mc().keyboardHandler.getClipboard().strip());
            if ((key==257 || key==335) && !confirm) transfer();
            return true;
        }
        if (editingBet) {
            if (key==256) editingBet=false;
            else if (key==259 && !draft.isEmpty()) editBet(draft.substring(0,draft.length()-1));
            else if (e.isPaste()) editBet(ctx.mc().keyboardHandler.getClipboard().strip());
            else if (key==257 || key==335) finishBet();
            return true;
        }
        if (ui.game==5 && !rooms.online && poker.settings && key==256) {
            poker.settings=false;
            return true;
        }
        if (ui.game==5 && rooms.inputActive() && key!=256) {
            if (key==259) rooms.backspace();
            else if (e.isPaste()) rooms.type(ctx.mc().keyboardHandler.getClipboard().strip());
            else if (key==257 || key==335) rooms.enter();
            return true;
        }
        if (key==256) return ui.back();
        if (key==70 && (e.modifiers()&2)!=0) {
            ui.go(HOME); ui.search=true;
            return true;
        }
        if (ui.game>=0 && (key==263 || key==262)) {
            show(ui.game+(key==263?-1:1));
            return true;
        }
        if (!ui.search) return false;
        if (key==259 && !ui.query.isEmpty()) ui.query=ui.query.substring(0,ui.query.offsetByCodePoints(ui.query.length(),-1));
        if (key==257 && ui.games().length>0) show(ui.games()[0]);
        return true;
    }
}
