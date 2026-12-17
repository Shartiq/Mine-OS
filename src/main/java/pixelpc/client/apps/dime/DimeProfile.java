package pixelpc.client.apps.dime;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import pixelpc.DimeStats;

import static pixelpc.client.apps.dime.DimeMoney.format;
import static pixelpc.client.apps.dime.Lobby.TITLES;

final class DimeProfile {
    private static final int TILE=0xff232d3c, BLUE=0xff493c83, WHITE=0xfff4f7ff,
        SUB=0xffb3c4da, GOLD=0xffffcc64, GREEN=0xff58ecc5, RED=0xffff709a;
    private static final String[] TABS={"summary","records","sessions"};
    private static final DateTimeFormatter DATE=DateTimeFormatter.ofPattern("dd.MM.yy HH:mm").withZone(ZoneId.systemDefault());
    private final DimeSite site;
    private DimeStats stats;
    boolean visible;
    private int tab,game,offset,detail;

    DimeProfile(DimeSite site) { this.site=site; }
    void open() {
        visible=true;
        game=DimeStats.ALL;
        tab=offset=0;
        detail=-1;
        stats=null;
    }
    void load(DimeStats value) {
        stats=value;
        detail=-1;
        offset=Math.min(offset,Math.max(0,stats.sessions.size()-5));
    }
    void close() { visible=false; stats=null; }
    void back() {
        if (detail>=0) detail=-1;
        else if (tab!=0) tab=0;
        else close();
    }
    void scroll(double delta) {
        if (stats!=null && tab==2 && detail<0)
            offset=Math.clamp(offset-(int)Math.signum(delta),0,Math.max(0,stats.sessions.size()-5));
    }
    boolean click(int x,int y,int left) {
        if (x<left || x>=412) return false;
        if (y>=27 && y<45) {
            if (x<left+62) back();
            else if (x>=384) return true;
        } else if (y>=49 && y<66) {
            tab=(x-left)*3/(412-left);
            detail=-1;
        } else if (stats!=null) {
            if (tab==0 && y>=112 && y<196) { game=(y-112)/14; tab=1; }
            else if (tab==1 && y>=71 && y<88) {
                if (x<left+28) game=(game+DimeStats.ALL)%(DimeStats.ALL+1);
                else if (x>=384) game=(game+1)%(DimeStats.ALL+1);
            } else if (tab==2 && detail<0) {
                if (y>=70 && y<86 && x>=358) scroll(x<385?1:-1);
                else if (y>=90 && y<200) {
                    int index=offset+(y-90)/22;
                    if (index<stats.sessions.size()) detail=index;
                }
            }
        }
        return false;
    }

    private static String money(BigInteger value) {
        return new BigDecimal(value,2).toPlainString()+" Ɛ";
    }
    private static int tint(BigInteger value) {
        return value.signum()==0?WHITE:value.signum()>0?GREEN:RED;
    }
    private String tr(String key) { return site.tr(key); }
    private String record(DimeStats.Totals t) { return t.wins+" / "+t.losses+" / "+t.draws; }
    private void metric(GuiGraphicsExtractor g,int x,int y,int width,String key,String value,int color) {
        site.box(g,x,y,width,26,TILE);
        site.text(g,tr(key),x+5,y+3,width-10,SUB);
        site.text(g,value,x+5,y+15,width-10,color);
    }
    void draw(GuiGraphicsExtractor g,int x,String account,long balance,boolean loading,boolean failed) {
        site.button(g,x,27,62,18,"< "+tr("back"),TILE,WHITE);
        site.text(g,account,x+69,32,214-x,GOLD);
        site.text(g,failed?"—":format(balance),290,32,90,GREEN);
        site.button(g,384,27,28,18,"R",TILE,WHITE);
        int w=412-x;
        for (int i=0;i<3;i++) {
            int left=x+(w*i+2)/3;
            site.button(g,left,49,x+(w*(i+1)+2)/3-left-2,17,tr(TABS[i]),tab==i?BLUE:TILE,WHITE);
        }
        if (stats==null || failed) {
            site.text(g,tr(loading?"loading":"profileError"),x+5,92,w-10,SUB);
            return;
        }
        if (tab==0) summary(g,x,w);
        else if (tab==1) records(g,x,w);
        else if (detail<0) sessions(g,x,w);
        else session(g,x,w);
        site.text(g,tr(stats.partial?"partial":tab==2?"gap":"completed"),x,203,w,stats.partial?GOLD:SUB);
    }

    private void summary(GuiGraphicsExtractor g,int x,int w) {
        var all=stats.games[DimeStats.ALL];
        int third=w/3;
        metric(g,x,71,third-2,"profit",money(all.net),tint(all.net));
        metric(g,x+third,71,third-2,"rounds",""+all.rounds(),WHITE);
        metric(g,x+third*2,71,w-third*2,"wdl",record(all),GOLD);
        site.text(g,tr("game"),x+4,101,66,SUB);
        site.text(g,tr("rounds"),x+72,101,52,SUB);
        site.text(g,tr("wdl"),x+127,101,78,SUB);
        site.text(g,tr("profit"),x+211,101,w-216,SUB);
        for (int i=0;i<DimeStats.ALL;i++) {
            int y=112+i*14;
            var t=stats.games[i];
            site.box(g,x,y,w,13,site.hover(x,y,w,13)?BLUE:TILE);
            site.text(g,TITLES[i],x+4,y+4,66,WHITE);
            site.text(g,""+t.rounds(),x+72,y+4,52,SUB);
            site.text(g,record(t),x+127,y+4,80,SUB);
            site.text(g,money(t.net),x+211,y+4,w-222,tint(t.net));
            site.text(g,">",402,y+4,8,GOLD);
        }
    }

    private void records(GuiGraphicsExtractor g,int x,int w) {
        var t=stats.games[game];
        site.button(g,x,71,28,17,"<",TILE,WHITE);
        site.button(g,x+31,71,w-62,17,game==DimeStats.ALL?tr("all"):TITLES[game],BLUE,GOLD);
        site.button(g,384,71,28,17,">",TILE,WHITE);
        int half=w/2;
        metric(g,x,91,half-2,"bestProfit",format(t.bestProfit),GREEN);
        metric(g,x+half,91,half,"bestPaid",format(t.bestPaid),GOLD);
        metric(g,x,119,half-2,"bigBet",format(t.largestBet),WHITE);
        metric(g,x+half,119,half,"streak",t.streak+" / "+t.bestStreak,GOLD);
        metric(g,x,147,half-2,"wagered",money(t.wagered),WHITE);
        metric(g,x+half,147,half,"payouts",money(t.paid()),WHITE);
        site.text(g,tr("profit")+" "+money(t.net),x+3,182,half-4,tint(t.net));
        site.text(g,tr("wdl")+"  "+record(t),x+half,182,half,SUB);
    }

    private void sessions(GuiGraphicsExtractor g,int x,int w) {
        int size=stats.sessions.size();
        site.text(g,tr("sessions")+"  "+stats.sessionCount,x,74,140,GOLD);
        if (size==0) { site.text(g,tr("noSessions"),x,99,w,SUB); return; }
        site.text(g,(offset+1)+"–"+Math.min(size,offset+5)+" / "+size,265,74,88,SUB);
        site.button(g,358,70,25,16,"▲",TILE,WHITE);
        site.button(g,385,70,25,16,"▼",TILE,WHITE);
        for (int i=0;i<5 && i+offset<size;i++) {
            var s=stats.sessions.get(i+offset);
            int y=90+22*i;
            site.box(g,x,y,w,20,site.hover(x,y,w,20)?BLUE:TILE);
            site.text(g,DATE.format(Instant.ofEpochSecond(s.start)),x+5,y+6,100,WHITE);
            site.text(g,tr("rounds")+" "+s.totals.rounds(),x+110,y+6,92,SUB);
            site.text(g,money(s.totals.net),x+207,y+6,w-220,tint(s.totals.net));
            site.text(g,">",402,y+6,8,GOLD);
        }
    }

    private void session(GuiGraphicsExtractor g,int x,int w) {
        var s=stats.sessions.get(detail);
        var t=s.totals;
        site.text(g,DATE.format(Instant.ofEpochSecond(s.start))+"  →  "+DATE.format(Instant.ofEpochSecond(s.end)),x+3,74,w-6,GOLD);
        int half=w/2;
        metric(g,x,89,half-2,"profit",money(t.net),tint(t.net));
        metric(g,x+half,89,half,"wdl",record(t),WHITE);
        metric(g,x,117,half-2,"wagered",money(t.wagered),WHITE);
        metric(g,x+half,117,half,"bestPaid",format(t.bestPaid),GOLD);
        site.text(g,tr("rounds")+"  "+t.rounds(),x+4,149,w-8,SUB);
        for (int i=0;i<DimeStats.ALL;i++)
            site.text(g,TITLES[i]+" "+s.games[i],x+4+i%3*(w/3),165+i/3*16,w/3-5,WHITE);
    }
}
