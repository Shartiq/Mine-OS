package pixelpc.client.apps.dime;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import java.util.function.Consumer;

/** UI for server-owned training chips. Never sends an amount to the Dime wallet. */
final class PokerTable {
    private static final int WHITE=0xfff8f4e9,GOLD=0xffffd380,MINT=0xff79ffd2,INK=0xff111727,
        PANEL=0xff20293d,MUTED=0xffa9bbcf,RED=0xffff8191;
    private static final String[] NAMES={"","Nova","Atlas","Jade"};
    private static final String[] ACTION={"","pFold","pCheck","pCall","pRaise","pAll","SB","BB"};
    private final DimeSite ui;
    private final Consumer<String> send;
    record Seat(int chips,int bet,int paid,int award,int state,int action,int a,int b,int rank) {}
    record View(long revision,int hand,int dealer,int actor,int shown,boolean done,int pot,
                        int price,int minimum,boolean showdown,int[] board,Seat[] seats,int bluffs) {
        static View parse(String packet) {
            String[] fields=packet.split(" ");
            if (fields.length!=52 && fields.length!=53) throw new IllegalArgumentException();
            int[] v=new int[52];
            for (int i=2;i<v.length;i++) v[i]=Integer.parseInt(fields[i]);
            Seat[] seats=new Seat[4];
            for (int i=0,j=16;i<4;i++,j+=9)
                seats[i]=new Seat(v[j],v[j+1],v[j+2],v[j+3],v[j+4],v[j+5],v[j+6],v[j+7],v[j+8]);
            return new View(Long.parseLong(fields[1]),v[2],v[3],v[4],v[5],v[6]==1,v[7],v[8],v[9],v[10]==1,
                    java.util.Arrays.copyOfRange(v,11,16),seats,fields.length==53 && v[6]==1?Integer.parseInt(fields[52]):0);
        }
    }
    int level=1;
    boolean settings;
    private View view,previous;
    private int ticks,delay,raise,waiting;
    private long changed;
    private boolean active,animated;
    private String[] peers;
    private int unit,seconds;
    private long available;
    void network(String[] peers,int unit,int seconds,long available) {
        this.peers=peers;
        this.unit=unit;
        this.seconds=seconds;
        this.available=available;
    }
    private String money(int chips) { return DimeMoney.format((long)chips*unit); }
    PokerTable(DimeSite ui,Consumer<String> send) { this.ui=ui; this.send=send; }
    void reset() { view=previous=null; settings=active=false; waiting=0; }
    private void ask(String action) {
        if (waiting!=0) return;
        waiting=100;
        send.accept(action.equals("sync")?"p sync":"p "+view.revision+" "+action);
    }
    void receive(String packet,boolean animations) {
        waiting=0;
        View next;
        try { next=View.parse(packet); }
        catch (IllegalArgumentException bad) { reset(); return; }
        if (view!=null && next.revision==view.revision) return;
        previous=view;
        view=next;
        animated=animations;
        changed=System.nanoTime();
        ticks=0;
        delay=animations?(dealing()?24:next.done?14:next.actor==0?7:13):4;
        raise=next.minimum;
    }
    private boolean dealing() { return previous==null || previous.hand!=view.hand; }
    float tick(boolean visible,boolean animations) {
        if (waiting>0 && --waiting==0) active=false;
        if (!visible) { settings=active=false; return 0; }
        if (settings) return 0;
        if (peers==null && (!active || view==null)) {
            active=true;
            ask("sync");
            return 0;
        }
        if (view==null) return 0;
        if (!animations) animated=false;
        ticks++;
        if (peers==null && ticks>=delay && !view.done && view.actor!=0) ask("step"+level);
        if (ticks==1) return view.done?1.7f:.84f;
        if (animated && dealing() && ticks<19 && ticks%2==0) return 1.15f;
        return 0;
    }
    private String tr(String key) { return ui.tr(key); }
    private String name(int i) { return i==0?tr("player"):peers==null?NAMES[i]:peers[i]; }
    private int maximum() { return view.seats[0].chips+view.seats[0].bet; }
    private boolean ready() { return view!=null && waiting==0 && ticks>=delay; }
    private boolean canRaise() { return view.minimum>0 && view.actor==0; }
    private int call() { return Math.min(view.seats[0].chips,Math.max(0,view.price-view.seats[0].bet)); }
    void click(int x,int y,int left) {
        if (peers==null && y>=47 && y<61 && x>=left+128 && x<385) {
            settings=!settings;
            return;
        }
        if (settings) {
            int stride=(412-left-12)/3;
            if (y>=74 && y<95 && x>=left+6 && x<left+6+3*stride)
                level=(x-left-6)/stride;
            else if (y>=188 && y<210) settings=false;
            return;
        }
        if (view==null || waiting>0) return;
        if (y>=48 && y<60 && x>=388) { ask("sync"); return; }
        if (!ready()) return;
        if (view.done) {
            if (y>=182 && y<212 && x>=275) ask("deal");
            return;
        }
        if (view.actor!=0) return;
        if (y>=176 && y<192 && canRaise()) {
            int min=view.minimum,max=maximum();
            if (x<left+21) raise=Math.max(min,raise-1);
            else if (x>=391) raise=Math.min(max,raise+1);
            else if (x>=left+24 && x<388)
                raise=min+Math.round((max-min)*(x-left-24f)/(387-left-24));
            return;
        }
        if (y<194 || y>=213) return;
        int w=(412-left)/4;
        switch ((x-left)/w) {
            case 0 -> ask("-1");
            case 1 -> ask("0");
            case 2 -> { if (canRaise()) ask(""+raise); }
            case 3 -> {
                if (canRaise()) ask(""+maximum());
                else if (call()==view.seats[0].chips) ask("0");
            }
        }
    }
    private void chip(GuiGraphicsExtractor g,int x,int y,int color) {
        ui.box(g,x-5,y-2,11,7,INK);
        ui.box(g,x-5,y-3,11,6,color);
        g.fill(x-1,y-3,x+2,y+3,WHITE);
        g.fill(x-3,y-2,x+4,y+2,color);
        g.fill(x-2,y-1,x+3,y+1,0x66000000);
    }
    private static final int[][] SUITS={{4,14,31,31,21,4,14},{14,14,4,31,31,4,14},
        {10,31,31,31,14,4},{4,14,31,31,14,4}};
    void card(GuiGraphicsExtractor g,int x,int y,int value,float progress) {
        if (progress<=0) return;
        if (progress<1) {
            float f=(1-progress)*(1-progress);
            x+=Math.round((260-x)*f);
            y+=Math.round((87-y)*f);
            if (progress<.65f) value=-1;
        }
        ui.box(g,x+1,y+2,16,22,0x77000000);
        ui.box(g,x,y,16,22,WHITE);
        if (value<0) {
            ui.box(g,x+1,y+1,14,20,0xff47389b);
            for (int k=0;k<7;k++) {
                int d=3-Math.abs(k-3);
                g.fill(x+7-d,y+5+k*2,x+9+d,y+6+k*2,0xffbcb0ff);
            }
            return;
        }
        int suit=value/13,color=suit>=2?0xffcf264c:INK;
        ui.text(g,value%13==8?"10":""+"23456789TJQKA".charAt(value%13),x+2,y+2,13,color);
        for (int j=0;j<SUITS[suit].length;j++) for (int k=0;k<5;k++)
            if ((SUITS[suit][j]&(1<<k))!=0) g.fill(x+8+k,y+12+j,x+9+k,y+13+j,color);
    }
    void cover(GuiGraphicsExtractor g,int x,int y,int w,int h) {
        ui.box(g,x,y,w,h,0xff165b50);
        if (w<30) { g.fill(x+2,y+2,x+8,y+10,WHITE); g.fill(x+5,y+4,x+10,y+12,RED); return; }
        for (int i=0;i<5;i++) g.fill(x+2,y+2+i*4,x+w-2,y+3+i*4,0x3387ffd5);
        int cx=w>110?x+w-62:x+w/2;
        card(g,cx-17,y+9,12,1);
        card(g,cx,y+14,37,1);
        chip(g,cx-8,y+38,0xffe44066);
        chip(g,cx+5,y+37,GOLD);
        if (h>60) {
            ui.box(g,x+2,y+50,w-4,22,INK);
            ui.text(g,"TEXAS",x+7,y+52,w-10,GOLD);
            ui.text(g,"Hold'em",x+4,y+62,w-6,WHITE);
        }
    }
    private void felt(GuiGraphicsExtractor g,int x,int w) {
        for (int row=0;row<100;row++) {
            int d=Math.abs(2*row-99);
            int inset=(int)(46*(1-Math.sqrt(1-d*d/10000.0)));
            int a=x+inset,b=x+w-inset,y=61+row;
            g.fill(a,y,b,y+1,0xff654431);
            g.fill(a+2,y,b-2,y+1,d>=95?GOLD:0xffc6955e);
            if (d<93) g.fill(a+5,y,b-5,y+1,0xff052f32);
            if (d<87) g.fill(a+9,y,b-9,y+1,0xff084638+((90-d)/5)*0x010201);
        }
    }
    private int sx(int i,int x) { return i==1?x+40:i==3?372:(x+412)/2; }
    private int sy(int i) { return i==0?147:i==2?74:110; }
    private void seat(GuiGraphicsExtractor g,int i,int left,float elapsed) {
        Seat s=view.seats[i];
        int x=sx(i,left),y=sy(i);
        boolean side=i==1 || i==3;
        int w=side?70:174,h=side?51:26,l=x-w/2,t=y-h/2;
        int color=s.state!=0?MUTED:view.done && s.award>0?GOLD:i==view.actor?MINT:WHITE;
        ui.box(g,l,t,w,h,i==view.actor?MINT:view.done && s.award>0?GOLD:0xff456079);
        ui.box(g,l+1,t+1,w-2,h-2,INK);
        int tx=l+4,ty=t+4;
        ui.text(g,name(i),tx,ty,44,color);
        if (i==view.dealer) {
            ui.box(g,tx+46,ty-1,11,10,GOLD);
            ui.text(g,"D",tx+49,ty,8,INK);
        }
        ui.text(g,""+s.chips,tx,ty+11,39,GOLD);
        if (i==view.actor) g.fill(l+3,t+h-2,l+w-3,t+h,MINT);
        if (s.state==2) return;
        if (s.state==0 || i==0) {
            int cy=side?t+26:t+2;
            int order=Math.floorMod(i-view.dealer-1,4);
            card(g,x-17,cy,s.a,dealing()?(elapsed-order*95)/245:1);
            card(g,x+1,cy,s.b,dealing()?(elapsed-(order+4)*95)/245:1);
        }
        String msg=s.action>=6?ACTION[s.action]:s.action==0?"":tr(ACTION[s.action]);
        if (view.done && s.award>0) msg="+"+s.award;
        else if (s.bet>0 && s.state==0) msg=msg+" "+s.bet;
        if (side) {
            if (s.state==1) ui.text(g,msg,tx,t+31,61,MUTED);
            else ui.text(g,msg,tx,t+53,68,color);
        } else {
            ui.text(g,msg,x+22,ty,62,color);
            if (s.rank>=0) ui.text(g,tr("rank"+s.rank),x+22,ty+11,62,MINT);
        }
    }
    private void controls(GuiGraphicsExtractor g,int x) {
        Seat hero=view.seats[0];
        if (view.done) {
            int net=hero.award-hero.paid;
            String winners="";
            for (int i=0;i<4;i++) if (view.seats[i].award>0) {
                if (!winners.isEmpty()) winners+=" / ";
                winners+=name(i);
            }
            int rank=-1;
            for (var seat:view.seats) if (seat.award>0) rank=Math.max(rank,seat.rank);
            ui.text(g,tr("pWon")+" "+winners+(view.showdown && rank>=0?"   ·   "+tr("rank"+rank):""),x+3,165,408-x,GOLD);
            if (peers!=null) {
                ui.text(g,tr("pNet")+" "+(net<0?"-":"+")+money(Math.abs(net)),x+3,182,170,net<0?RED:MINT);
                ui.text(g,"Dime   "+DimeMoney.format(available),x+3,197,170,GOLD);
                ui.button(g,275,182,137,30,tr("pLobby"),ready()?0xff6044bb:PANEL,WHITE);
                return;
            }
            ui.text(g,tr("player")+"  "+(net>0?"+":"")+net,x+4,184,166,net<0?RED:MINT);
            boolean restart=hero.chips==0 || hero.chips==4000;
            if (view.bluffs!=0) {
                var names=new java.util.StringJoiner(", ");
                for (int i=1;i<4;i++) if ((view.bluffs&(1<<i))!=0) names.add(name(i));
                ui.text(g,tr("pBluff")+" "+names,x+4,198,170,GOLD);
            } else if (restart) ui.text(g,tr(hero.chips==0?"pOut":"pChampion"),x+4,198,166,GOLD);
            ui.button(g,275,182,137,30,tr(restart?"pRestart":"pNext"),ready()?0xff6044bb:PANEL,WHITE);
            return;
        }
        if (view.actor!=0 || !ready()) {
            String status=view.actor<0 || dealing() && ticks<delay?tr("dealing"):tr("pTurn")+" "+name(view.actor);
            ui.text(g,status,x+4,169,300,MINT);
            ui.text(g,peers==null?tr("pPractice"):tr("pAuto"),x+4,193,410-x,MUTED);
            return;
        }
        int due=call();
        ui.text(g,tr("pTurn")+" "+name(0),x+4,165,130,MINT);
        if (canRaise()) {
            ui.text(g,tr("pTo")+" "+(peers==null?raise:money(raise)),274,165,132,GOLD);
            ui.button(g,x,176,21,16,"-",PANEL,WHITE);
            ui.button(g,391,176,21,16,"+",PANEL,WHITE);
            int a=x+24,b=387;
            int pos=a+(raise-view.minimum)*(b-a)/Math.max(1,maximum()-view.minimum);
            g.fill(a,182,b,186,PANEL);
            g.fill(a,182,pos,186,0xff9971ff);
            ui.box(g,pos-3,178,7,12,GOLD);
        }
        int w=(412-x)/4;
        ui.button(g,x,194,w-2,19,tr("pFold"),0xff803347,WHITE);
        ui.button(g,x+w,194,w-2,19,due>0?tr("pCall")+" "+(peers==null?due:money(due)):tr("pCheck"),0xff116958,WHITE);
        ui.button(g,x+2*w,194,w-2,19,tr("pRaise"),canRaise()?0xff5642ad:PANEL,canRaise()?WHITE:MUTED);
        boolean all=canRaise() || due==hero.chips;
        ui.button(g,x+3*w,194,412-x-3*w,19,tr("pAll"),all?0xff844828:PANEL,all?GOLD:MUTED);
    }
    private void drawSettings(GuiGraphicsExtractor g,int x) {
        int w=412-x,stride=(w-12)/3;
        ui.box(g,x,62,w,152,INK);
        for (int i=0;i<3;i++) {
            int left=x+6+i*stride;
            ui.button(g,left,74,stride-3,21,tr("pLevel"+i),i==level?0xff5943ae:PANEL,WHITE);
            if (i==level) g.fill(left+3,93,left+stride-6,95,MINT);
        }
        ui.text(g,tr("pSkill"+level),x+10,102,w-18,MUTED);
        for (int i=1;i<=3;i++) {
            int y=117+(i-1)*22;
            int color=i==1?RED:i==2?GOLD:MINT;
            ui.box(g,x+6,y,w-15,20,PANEL);
            g.fill(x+7,y+2,x+10,y+18,color);
            ui.text(g,NAMES[i],x+16,y+6,42,color);
            ui.text(g,tr("pStyle"+i),x+63,y+6,w-75,WHITE);
        }
        ui.button(g,x+6,188,w-15,22,tr("pResume"),0xff116958,WHITE);
    }
    void draw(GuiGraphicsExtractor g,int x,boolean linked) {
        int w=412-x,cx=x+w/2;
        if (peers==null && linked) {
            ui.button(g,x+128,47,w-155,14,tr("pBots")+"  /  "+tr("pLevel"+level)+"  ▾",0xff433673,GOLD);
            if (settings) {
                ui.text(g,tr("pTraining")+"  5/10",x+3,50,122,MINT);
                drawSettings(g,x);
                return;
            }
        }
        felt(g,x,w);
        if (!linked || view==null) {
            ui.text(g,tr(linked?"loading":"signin"),x+35,102,w-55,WHITE);
            if (!linked) ui.button(g,285,183,127,28,"MineMail",0xff6245bc,WHITE);
            return;
        }
        float ms=animated?(System.nanoTime()-changed)/1_000_000f:5000;
        String phase=tr(view.done?"pResult":"pStreet"+view.shown);
        ui.text(g,"#"+view.hand+"  /  "+phase,x+2,49,128,MUTED);
        if (peers!=null) {
            ui.text(g,money(1)+" / "+tr("pChip"),x+131,49,w-200,GOLD);
            if (!view.done && view.actor>=0) {
                int tint=seconds<=5?RED:seconds<=10?GOLD:MINT;
                ui.text(g,seconds+"s",358,49,28,tint);
                g.fill(x+131,59,385,61,PANEL);
                g.fill(x+131,59,x+131+(254-x)*Math.clamp(seconds,0,30)/30,61,tint);
            }
        }
        ui.button(g,388,47,24,13,"R",PANEL,MUTED);
        for (int k=0;k<5;k++) {
            int a=cx-46+k*19;
            if (k>=view.shown) ui.box(g,a,105,16,22,0xff0b493f);
            else {
                int old=previous==null?0:previous.shown;
                card(g,a,105,view.board[k],k<old?1:(ms-80*(k-old))/175);
            }
        }
        ui.box(g,cx-49,89,98,14,0xff092b2c);
        for (int i=0;i<3;i++) chip(g,cx-41+6*i,96-i%2*2,i==1?RED:GOLD);
        ui.text(g,tr("pPot")+" "+(peers==null?view.pot:money(view.pot)),cx-20,92,68,WHITE);
        for (int i=0;i<4;i++) seat(g,i,x,ms);
        for (int i=0;i<4;i++) {
            boolean award=view.done && view.seats[i].award>0;
            boolean paid=view.seats[i].paid>(dealing()?0:previous.seats[i].paid);
            if (!award && !paid) continue;
            float t=(ms-(dealing()?800:0))/300;
            if (t<0 || t>=1) continue;
            float f=award?t:1-t;
            int px=cx+Math.round((sx(i,x)-cx)*f),py=96+Math.round((sy(i)-96)*f);
            chip(g,px,py,RED);
            chip(g,px+4,py-3,GOLD);
        }
        controls(g,x);
    }
}
