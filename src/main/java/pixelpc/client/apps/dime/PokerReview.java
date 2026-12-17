package pixelpc.client.apps.dime;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import pixelpc.PokerHistory;
import static pixelpc.PokerHistory.Metric.*;

/** Read-only, account-scoped poker archive. The table stays under server control. */
final class PokerReview {
    private static final int PANEL=0xff20293d,INK=0xff151b2b,WHITE=0xfff3f7ff,MUTED=0xffa5b9d8,
        GOLD=0xffffcf73,GREEN=0xff66eec6,RED=0xffff879f,BLUE=0xff5741ab;
    private static final String[] TABS={"summary","history","records"};
    private static final String[] ACTION={"","pFold","pCheck","pCall","pRaise","pAll","SB","BB","phRefund","phShove"};
    private static final int[] STREETS={0,3,4,5,6};
    private static final DateTimeFormatter DATE=DateTimeFormatter.ofPattern("dd.MM HH:mm").withZone(ZoneId.systemDefault());
    record Hand(long number,long time,int unit,String[] names,PokerTable.View table,List<PokerHistory.Action> actions) {
        static Hand parse(String line) {
            String[] v=line.split("[|]");
            var actions=Arrays.stream(v[5].split(";")).map(PokerHistory.Action::parse).toList();
            return new Hand(Long.parseLong(v[0]),Long.parseLong(v[1]),Integer.parseInt(v[2]),v[3].split(","),
                    PokerTable.View.parse(v[4]),actions);
        }
    }
    private final DimeSite ui;
    private final PokerTable cards;
    private final Consumer<String> send;
    private final List<Hand> hands=new ArrayList<>();
    private PokerHistory stats;
    private int mode,page,tab,stage,offset,waiting;
    private Hand detail;
    boolean visible;
    PokerReview(DimeSite ui,PokerTable cards,Consumer<String> send) {
        this.ui=ui; this.cards=cards; this.send=send;
    }
    void open(boolean online) {
        visible=true;
        mode=online?1:0;
        tab=0;
        load(0);
    }
    void close() { visible=false; detail=null; waiting=0; hands.clear(); stats=null; }
    void back() { if (detail==null) close(); else detail=null; }
    void tick() { if (waiting>0) waiting--; }
    private void load(int index) {
        detail=null; hands.clear(); stats=null;
        page=index;
        waiting=120;
        send.accept("h "+mode+" "+index);
    }
    void receive(String message) {
        if (!visible) return;
        if (message.equals("h error")) { waiting=0; return; }
        String[] lines=message.split("\n");
        try {
            String[] fields=lines[0].split(" ");
            if (Integer.parseInt(fields[1])!=mode || Integer.parseInt(fields[2])!=page) return;
            waiting=0;
            stats=PokerHistory.decode(fields[3]);
            hands.clear();
            for (int i=1;i<lines.length;i++) hands.add(Hand.parse(lines[i]));
        } catch (IllegalArgumentException | IndexOutOfBoundsException bad) { waiting=0; stats=null; }
    }
    private long n(PokerHistory.Metric metric) { return stats.get(metric); }
    private String tr(String id) { return ui.tr(id); }
    private String amount(long value) {
        return mode==0?Long.toString(value):(value<0?"-":"")+DimeMoney.format(Math.abs(value));
    }
    private String chips(int value) { return amount((long)value*Math.max(1,detail.unit)); }
    private int color(long value) { return value==0?MUTED:value>0?GREEN:RED; }
    private String rate(long value) { return n(HANDS)==0?"—":Math.round(100.0*value/n(HANDS))+"%"; }
    private int pages() { return Math.max(1,Math.ceilDiv((int)Math.min(n(HANDS),PokerHistory.KEEP),PokerHistory.PAGE)); }
    private List<PokerHistory.Action> moves() {
        return detail.actions.stream().filter(a->a.street()==STREETS[stage]).toList();
    }
    private void turn(int step) {
        if (stats==null) return;
        if (detail!=null) {
            if (stage!=4) offset=Math.clamp(offset+step,0,Math.max(0,moves().size()-4));
        } else if (tab==1 && page+step>=0 && page+step<pages()) load(page+step);
    }
    void scroll(double delta) { turn(-(int)Math.signum(delta)); }
    void click(int x,int y,int left) {
        if (x<left || x>=412) return;
        int w=412-left;
        if (y>=27 && y<45) {
            if (x<left+64) back();
            else if (detail==null && x>=252) {
                mode=x<332?0:1;
                load(0);
            }
            return;
        }
        if (detail!=null) {
            if (y>=122 && y<140) {
                int i=(x-left)*5/w;
                if (i==4 || STREETS[i]<=detail.table.shown()) { stage=i; offset=0; }
            }
            if (x>=389 && y>=146 && y<212) turn(y<179?-1:1);
            return;
        }
        if (y>=49 && y<67) { tab=(x-left)*3/w; return; }
        if (stats==null) { if (waiting==0) load(page); return; }
        if (tab!=1) return;
        if (y>=193 && y<213) {
            if (x>=355) turn(x<383?-1:1);
        } else if (y>=72 && y<192) {
            int index=(y-72)/30;
            if (index<hands.size()) { detail=hands.get(index); stage=4; offset=0; }
        }
    }
    private void metric(GuiGraphicsExtractor g,int x,int w,int index,String key,String value,int color) {
        int left=x+index%3*(w/3),y=72+(index/3)*34;
        ui.box(g,left,y,w/3-3,31,PANEL);
        ui.text(g,tr(key),left+5,y+4,w/3-10,MUTED);
        ui.text(g,value,left+5,y+17,w/3-10,color);
    }
    private void numbers(GuiGraphicsExtractor g,int x,int w) {
        long net=n(PAID)-n(WAGERED);
        if (tab==0) {
            metric(g,x,w,0,"phHands",""+n(HANDS),WHITE);
            metric(g,x,w,1,"phWin",rate(n(WINS)),GREEN);
            metric(g,x,w,2,"profit",amount(net),color(net));
            metric(g,x,w,3,"wdl",n(WINS)+" / "+n(LOSSES)+" / "+n(DRAWS),WHITE);
            metric(g,x,w,4,"phBet",amount(n(WAGERED)),GOLD);
            metric(g,x,w,5,"paid",amount(n(PAID)),GREEN);
            metric(g,x,w,6,"phFold",""+n(FOLDS),WHITE);
            metric(g,x,w,7,"phCall",n(CHECKS)+" / "+n(CALLS),WHITE);
            metric(g,x,w,8,"phRaise",n(RAISES)+" / "+n(ALL_INS),WHITE);
            metric(g,x,w,9,"phVPIP",rate(n(VPIP)),GOLD);
            metric(g,x,w,10,"phPFR",rate(n(PFR)),GOLD);
            metric(g,x,w,11,"phShow",n(SHOWDOWN_WINS)+" / "+n(SHOWDOWNS),GREEN);
            if (ui.hover(x,174,w/3,31)) {
                ui.box(g,x,145,w-2,24,BLUE);
                ui.text(g,tr("phHelp"),x+6,153,w-12,WHITE);
            }
        } else {
            metric(g,x,w,0,"phProfit",amount(n(BEST_PROFIT)),GREEN);
            metric(g,x,w,1,"bestPaid",amount(n(BIGGEST_PAYOUT)),GOLD);
            metric(g,x,w,2,"phLoss",amount(n(BIGGEST_LOSS)),RED);
            metric(g,x,w,3,"phMaxBet",amount(n(BIGGEST_BET)),WHITE);
            metric(g,x,w,4,"phPot",amount(n(BIGGEST_POT)),GOLD);
            metric(g,x,w,5,"phStreak",n(STREAK)+" / "+n(BEST_STREAK),GREEN);
            ui.box(g,x,144,w,37,0xff123b3e);
            ui.text(g,tr("phBest"),x+9,150,w-16,MUTED);
            ui.text(g,n(BEST_RANK)==0?"—":tr("rank"+(n(BEST_RANK)-1)),x+9,164,w-16,GREEN);
            ui.text(g,tr("phSince"),x+3,195,w-5,MUTED);
        }
    }
    private void list(GuiGraphicsExtractor g,int x,int w) {
        for (int i=0;i<hands.size();i++) {
            Hand hand=hands.get(i);
            var hero=hand.table.seats()[0];
            int y=72+30*i;
            ui.box(g,x,y,w,28,ui.hover(x,y,w,28)?BLUE:PANEL);
            cards.card(g,x+4,y+2,hero.a(),1);
            cards.card(g,x+22,y+2,hero.b(),1);
            ui.text(g,"#"+hand.number,x+46,y+4,75,WHITE);
            ui.text(g,DATE.format(Instant.ofEpochMilli(hand.time)),x+46,y+15,81,MUTED);
            ui.text(g,hero.state()==1?tr("pFold"):hero.rank()>=0?tr("rank"+hero.rank()):tr("pStreet0"),x+129,y+9,76,WHITE);
            long net=(long)(hero.award()-hero.paid())*Math.max(1,hand.unit);
            ui.text(g,(net>0?"+":"")+amount(net),x+210,y+9,w-229,color(net));
            ui.text(g,">",399,y+9,10,GOLD);
        }
        ui.text(g,tr("phRecent")+"   "+(page+1)+" / "+pages(),x+4,199,345-x,MUTED);
        ui.button(g,355,193,26,19,"<",PANEL,page>0?WHITE:MUTED);
        ui.button(g,384,193,28,19,">",PANEL,page+1<pages()?WHITE:MUTED);
    }
    private String player(int seat) { return seat==0?tr("player"):detail.names[seat]; }
    private void replay(GuiGraphicsExtractor g,int x,int w) {
        var v=detail.table;
        ui.text(g,"#"+detail.number+"   "+DATE.format(Instant.ofEpochMilli(detail.time)),x+72,32,144,WHITE);
        int pot=0,contribution=0;
        for (var action:detail.actions) if (action.street()<=STREETS[stage]) {
            int delta=action.kind()==8?-action.amount():action.amount();
            pot+=delta;
            if (action.seat()==0) contribution+=delta;
        }
        ui.text(g,tr("pPot")+" "+chips(pot),x+218,32,w-220,GOLD);
        ui.box(g,x,48,w,28,0xff13453f);
        int visible=Math.min(v.shown(),STREETS[stage]);
        for (int j=0;j<5;j++) {
            int left=x+6+j*19;
            if (j<visible) cards.card(g,left,50,v.board()[j],1);
            else ui.box(g,left,50,16,22,0xff0d3736);
        }
        var hero=v.seats()[0];
        ui.text(g,tr("phBet")+" "+chips(contribution),x+110,52,w-116,MUTED);
        if (stage==4) ui.text(g,tr("pNet")+" "+chips(hero.award()-hero.paid()),x+110,64,w-116,WHITE);
        else ui.text(g,tr("phAdded"),x+110,64,w-116,WHITE);
        for (int i=0;i<4;i++) {
            var s=v.seats()[i];
            if (s.state()==2) continue;
            int a=x+i*(w/4);
            boolean show=i==0 || stage==4;
            ui.box(g,a,79,w/4-2,40,PANEL);
            ui.text(g,(v.dealer()==i?"D ":"")+player(i),a+3,82,w/4-6,s.award()>0?GOLD:WHITE);
            cards.card(g,a+4,94,show?s.a():-1,1);
            cards.card(g,a+22,94,show?s.b():-1,1);
            if (s.state()==1 && stage==4) ui.text(g,tr("pFold"),a+41,101,w/4-45,RED);
        }
        for (int i=0;i<5;i++) {
            int a=x+i*w/5,b=x+(i+1)*w/5;
            ui.button(g,a,122,b-a-1,18,tr(i==4?"pResult":"pStreet"+STREETS[i]),i==stage?BLUE:PANEL,
                    i==4 || STREETS[i]<=v.shown()?WHITE:0xff647088);
        }
        if (stage==4) {
            for (int i=0;i<4;i++) {
                var s=v.seats()[i];
                if (s.state()==2) continue;
                int y=146+17*i;
                ui.text(g,player(i),x+2,y,85,WHITE);
                ui.text(g,s.state()==1?tr("pFold"):s.rank()<0?"—":tr("rank"+s.rank()),x+91,y,74,MUTED);
                ui.text(g,"−"+chips(s.paid()),x+167,y,70,RED);
                ui.text(g,"+"+chips(s.award()),x+241,y,w-244,s.award()>0?GREEN:MUTED);
            }
            return;
        }
        var moves=moves();
        if (moves.isEmpty()) ui.text(g,tr("phRunout"),x+6,158,w-14,MUTED);
        for (int k=0;k<4 && k+offset<moves.size();k++) {
            var a=moves.get(k+offset);
            int y=144+17*k;
            ui.box(g,x,y,w-26,15,k%2==0?INK:PANEL);
            ui.text(g,""+(k+offset+1),x+4,y+4,21,MUTED);
            ui.text(g,player(a.seat()),x+27,y+4,92,a.seat()==0?GREEN:WHITE);
            ui.text(g,a.kind()==6 || a.kind()==7?ACTION[a.kind()]:tr(ACTION[a.kind()]),x+122,y+4,83,GOLD);
            if (a.amount()>0) ui.text(g,(a.kind()==8?"+":"−")+chips(a.amount()),x+207,y+4,w-237,WHITE);
        }
        if (moves.size()>4) {
            ui.button(g,389,145,23,30,"▲",PANEL,offset>0?WHITE:MUTED);
            ui.button(g,389,179,23,30,"▼",PANEL,offset+4<moves.size()?WHITE:MUTED);
        }
    }
    void draw(GuiGraphicsExtractor g,int x) {
        int w=412-x;
        ui.button(g,x,27,64,18,"< "+tr("back"),PANEL,WHITE);
        if (detail!=null) { replay(g,x,w); return; }
        ui.text(g,"POKER",x+74,32,72,GOLD);
        ui.button(g,252,27,78,18,tr("phChips"),mode==0?BLUE:PANEL,WHITE);
        ui.button(g,332,27,80,18,tr("phEmers"),mode==1?BLUE:PANEL,WHITE);
        for (int i=0;i<3;i++) ui.button(g,x+i*w/3,49,w/3-2,18,tr(TABS[i]),tab==i?BLUE:PANEL,WHITE);
        if (stats==null) ui.button(g,x,91,w,24,tr(waiting>0?"loading":"refresh"),PANEL,WHITE);
        else if (n(HANDS)==0) ui.text(g,tr("phEmpty"),x+6,109,w-12,MUTED);
        else if (tab==1) list(g,x,w);
        else numbers(g,x,w);
    }
}
