package pixelpc.client.apps.mineium;

import java.util.*;
import java.util.function.Consumer;
import java.math.BigDecimal;
import java.time.*;
import java.time.format.DateTimeFormatter;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import pixelpc.Bimine.Coin;
import pixelpc.Control;

/** Native Mineium page. No browser scripts or external endpoints see the account. */
final class BiminePage {
    private static final int BG=0xff12151c,PANEL=0xff1d222d,LINE=0xff303746,
        GOLD=0xffffcb42,WHITE=0xffedf1fa,GRAY=0xff9caabd,GREEN=0xff3dd8a0,RED=0xffff617d;
    private static final int[] COLORS={0xffffa228,0xff94a4fc,GOLD,0xff5fe0cf,0xffedb680};
    private static final Coin[] COINS=Coin.values();
    private static final String[] TABS={"Рынок","Обмен","Кошелёк"};
    private static final String[] OPS={"in","out","store"};
    private static final DateTimeFormatter DATE=DateTimeFormatter.ofPattern("dd.MM HH:mm").withZone(ZoneId.systemDefault());
    private record Point(long time,long free,long flow) {}
    private record Market(long held,Point[] points) {
        long free() { return points[points.length-1].free; }
        double change() { double r=(double)points[0].free/free(); return (r*r-1)*100; }
        static Market read(String line) {
            String[] parts=line.split(" ");
            String[] rows=parts[1].split(",");
            if (rows.length>96) throw new IllegalArgumentException();
            Point[] path=new Point[rows.length];
            for (int i=0;i<rows.length;i++) {
                String[] a=rows[i].split(":");
                path[i]=new Point(Long.parseLong(a[0]),Long.parseLong(a[1]),Long.parseLong(a[2]));
            }
            return new Market(Long.parseLong(parts[0]),path);
        }
    }

    private final Font font;
    private UUID token;
    private Consumer<String> send;
    private String name="",input="",notice="";
    private String[] log={};
    private Market[] rows;
    private long bank,cash,seq,trades,net;
    private int tab,selected,mode,offset,wait,refresh,messageTicks,range=96;
    private boolean joined,confirm,typing;
    private int mx,my;

    BiminePage(Font font) { this.font=font; }
    void bind(UUID id,Consumer<String> sender) { token=id; send=sender; }
    void leave() { typing=confirm=false; refresh=0; }
    void tick(boolean shown) {
        if (messageTicks>0) messageTicks--;
        if (wait>0 && --wait==0) { rows=null; message("Нет ответа сервера"); }
        if (shown && send!=null && !confirm && wait==0 && --refresh<=0) request("sync");
    }
    private void request(String action) {
        wait=120;
        refresh=60;
        confirm=false;
        send.accept("bi:"+action);
    }
    private void message(String text) { notice=text; messageTicks=70; }
    void receive(Control cmd) {
        if (token==null || !cmd.target().equals(token.toString()) || !cmd.action().equals("bimine")) return;
        response(cmd.value());
    }
    void response(String data) {
        wait=0;
        if (data.equals("busy")) { refresh=10; message("Банк занят. Обновляю данные"); return; }
        try {
            String[] lines=data.split("\n");
            String[] h=lines[0].split(" ");
            name=h[1]; bank=Long.parseLong(h[2]); cash=Long.parseLong(h[3]);
            seq=Long.parseLong(h[4]); joined=Boolean.parseBoolean(h[5]);
            trades=Long.parseLong(h[6]); net=Long.parseLong(h[7]);
            Market[] updated=new Market[COINS.length];
            for (int i=0;i<COINS.length;i++) updated[i]=Market.read(lines[i+1]);
            rows=updated;
            log=Arrays.copyOfRange(lines,1+rows.length,lines.length);
            if (!h[0].equals("sync")) {
                if (h[0].equals("ok")) input="";
                message(switch(h[0]) {
                    case "ok" -> "Готово";
                    case "funds" -> "Проверь баланс в EMR";
                    case "coins" -> "Недостаточно монет";
                    case "stale" -> "Данные изменились. Проверь цену ещё раз";
                    case "size" -> "Измени объём, минимум расчёта 1 EMR";
                    default -> "Операция отклонена";
                });
            }
        } catch (RuntimeException bad) { rows=null; message("Ошибка данных Bimine"); }
    }

    private static String fmt(double v) {
        return String.format(Locale.ROOT,"%.3f",v).replaceFirst("\\.?0+$","");
    }
    private static String pct(double v) { return String.format(Locale.ROOT,"%+.2f%%",v); }
    private static String date(long seconds) { return seconds==0?"Старт":DATE.format(Instant.ofEpochSecond(seconds)); }
    private long amount() {
        try {
            return new BigDecimal(input).movePointRight(tab==1?3:0).longValueExact();
        } catch (NumberFormatException | ArithmeticException e) { return 0; }
    }
    private long total() {
        if (tab==2) return amount();
        return Math.abs(COINS[selected].quote(rows[selected].free(),mode==0?amount():-amount()));
    }
    boolean type(String text) {
        if (!typing || confirm) return false;
        String next=input+text.replace(',','.');
        if (next.matches(tab==1?"[0-9]{0,8}(\\.[0-9]{0,3})?":"[0-9]{0,10}")) input=next;
        return true;
    }
    boolean key(int key) {
        if (key==256 && (typing||confirm)) { typing=confirm=false; return true; }
        if (!typing) return false;
        if (key==259 && !input.isEmpty()) input=input.substring(0,input.length()-1);
        if (key==257 || key==335) typing=false;
        return true;
    }
    boolean scroll(double delta) {
        if (rows!=null && (tab==0 || joined)) offset=Math.clamp(offset-(int)Math.signum(delta)*23,0,maxScroll());
        return true;
    }
    private int maxScroll() { return tab==0?122:tab==1?90:174+log.length*16; }
    private void page(int next) {
        tab=next;
        offset=mode=0;
        input="";
        leave();
    }
    private void submit() {
        if (wait>0) return;
        if (amount()<=0) { message("Введи сумму"); return; }
        if (total()==0) { message("Измени объём, минимум расчёта 1 EMR"); return; }
        if (!confirm) { confirm=true; return; }
        String op=tab==1?(mode==0?"buy":"sell"):OPS[mode];
        request(op+" "+seq+" "+selected+" "+rows[selected].free()+" "+amount());
    }
    void click(int x,int y) {
        if (rows==null) return;
        messageTicks=0;
        typing=false;
        if (y<75) {
            if (x>=136 && x<346) page((x-136)/70);
            return;
        }
        y+=offset;
        if (tab==0) {
            if (y>=99 && y<209) { selected=(y-99)/22; page(1); }
            return;
        }
        if (!joined) {
            if (x>=148 && x<333 && y>=130 && y<155 && wait==0) request("open 0 0 0 1");
            return;
        }
        if (tab==1 && y>=78 && y<96) {
            if ((x>=69 && x<91) || (x>=144 && x<167)) { selected=(selected+(x<118?4:1))%5; page(1); }
            if (x>=171 && x<270) range=x<220?12:96;
            return;
        }
        int left=tab==1?273:68,w=tab==1?66:113;
        if (y>=99 && y<117 && x>=left && x<left+w*(tab==1?2:3)) {
            mode=(x-left)/w;
            confirm=false;
        } else if (x>=left && x<406 && y>=120 && y<142) {
            confirm=false; typing=true;
        } else if (x>=left && x<406 && y>=166 && y<187) submit();
        else confirm=false;
    }

    private void text(GuiGraphicsExtractor g,String s,int x,int y,int w,int color) {
        g.text(font,font.plainSubstrByWidth(s,w),x,y,color,false);
    }
    private void button(GuiGraphicsExtractor g,String label,int x,int y,int w,int h,boolean active) {
        boolean hover=mx>=x && mx<x+w && my>=y && my<y+h;
        g.fill(x,y,x+w,y+h,active?GOLD:hover?0xff3e4758:PANEL);
        String s=font.plainSubstrByWidth(label,w-4);
        text(g,s,x+(w-font.width(s))/2,y+(h-8)/2,w,active?BG:WHITE);
    }

    void render(GuiGraphicsExtractor g,int x,int y) {
        mx=x; my=y;
        g.fill(64,53,416,214,BG);
        text(g,"BIMINE",72,60,62,GOLD);
        for (int i=0;i<3;i++) button(g,TABS[i],136+i*70,55,68,17,tab==i);
        text(g,name,350,60,62,WHITE);
        if (rows==null) {
            text(g,send==null?"Войди через MineID для доступа к MineBank":
                messageTicks>0?notice:"Загрузка рынка...",80,121,322,GRAY);
            return;
        }
        g.enableScissor(64,75,416,214);
        g.pose().pushMatrix();
        g.pose().translate(0,-offset);
        my+=offset;
        try {
            content(g);
        } finally {
            g.pose().popMatrix();
            g.disableScissor();
        }
        if (tab==0 || joined) {
            int thumb=139*139/(139+maxScroll()),top=75+offset*(139-thumb)/maxScroll();
            g.fill(413,top,415,top+thumb,GRAY);
        }
        if (messageTicks>0) {
            g.fill(67,196,411,213,LINE);
            text(g,notice,74,201,331,GOLD);
        }
    }

    private void content(GuiGraphicsExtractor g) {
        if (tab==0) overview(g);
        else if (!joined) {
            text(g,"Профиль Bimine через MineID и MineBank",124,106,276,WHITE);
            button(g,"Создать профиль",148,130,185,25,true);
        } else if (tab==1) exchange(g);
        else wallet(g);
    }

    private void overview(GuiGraphicsExtractor g) {
        text(g,"Монета",74,83,100,GRAY);
        text(g,"Курс EMR",180,83,71,GRAY);
        text(g,"Изм.",256,83,66,GRAY);
        text(g,"История",334,83,72,GRAY);
        for (int i=0;i<5;i++) {
            int y=99+22*i;
            Market r=rows[i];
            Coin coin=COINS[i];
            int tint=r.change()<0?RED:GREEN;
            g.fill(68,y,409,y+21,my>=y && my<y+22?LINE:PANEL);
            g.fill(68,y,71,y+21,COLORS[i]);
            text(g,coin.name(),76,y+7,27,COLORS[i]);
            text(g,coin.title,103,y+7,74,WHITE);
            text(g,fmt(coin.price(r.free())),180,y+7,74,WHITE);
            text(g,pct(r.change()),256,y+7,67,tint);
            chart(g,i,328,y+4,74,12,96,tint);
        }
        text(g,"Изменение за последние 96 точек рынка",73,217,330,GRAY);
        long buys=0,sells=0,largest=0;
        int leader=0;
        for (int i=0;i<rows.length;i++) {
            long sum=0;
            for (Point point:rows[i].points) {
                buys+=Math.max(0,point.flow);
                sells+=Math.max(0,-point.flow);
                sum+=Math.abs(point.flow);
            }
            if (sum>largest) { largest=sum; leader=i; }
        }
        long volume=buys+sells;
        g.fill(68,234,409,327,PANEL);
        text(g,"Активность рынка",79,243,210,WHITE);
        if (volume==0) {
            text(g,"Пока нет сделок",79,265,280,GOLD);
            text(g,"Графики обновятся после первого обмена",79,283,318,GRAY);
            return;
        }
        int share=(int)Math.round(100.0*buys/volume);
        for (int i=0;i<=100;i++) {
            double angle=Math.PI*i/100;
            int x=133-(int)Math.round(45*Math.cos(angle)),y=311-(int)Math.round(45*Math.sin(angle));
            int tint=i<30?RED:i<50?0xffff9847:i<70?GOLD:GREEN;
            g.fill(x-2,y-2,x+3,y+3,tint);
        }
        double angle=Math.PI*share/100;
        int x=133-(int)Math.round(45*Math.cos(angle)),y=311-(int)Math.round(45*Math.sin(angle));
        g.fill(x-3,y-3,x+4,y+4,WHITE);
        text(g,share+"%",121,295,49,WHITE);
        text(g,"Покупки "+share+"%",200,263,101,GREEN);
        text(g,"Продажи "+(100-share)+"%",305,263,100,RED);
        g.fill(200,279,400,283,RED);
        if (share>0) g.fill(200,279,200+2*share,283,GREEN);
        text(g,"Оборот "+volume+" EMR",200,291,202,WHITE);
        text(g,"Лидер по объёму   "+COINS[leader],200,307,202,GOLD);
    }

    private void chart(GuiGraphicsExtractor g,int index,int x,int y,int width,int h,int limit,int color) {
        Point[] p=rows[index].points;
        Coin c=COINS[index];
        int start=Math.max(0,p.length-limit);
        double lo=c.price(p[start].free),hi=lo;
        for (int j=start;j<p.length;j++) {
            double v=c.price(p[j].free);
            lo=Math.min(lo,v); hi=Math.max(hi,v);
        }
        int prev=y+h/2;
        for (int i=0;i<width;i++) {
            double pos=start+(p.length-1-start)*i/(width-1.0);
            int k=(int)pos;
            double v=c.price(p[k].free);
            if (k+1<p.length) v+=(c.price(p[k+1].free)-v)*(pos-k);
            int py=hi==lo?y+h/2:y+h-(int)Math.round((v-lo)*h/(hi-lo));
            if (i==0) prev=py;
            g.fill(x+i,Math.min(prev,py),x+i+1,Math.max(prev,py)+1,color);
            prev=py;
        }
        if (h>20) {
            int k=p.length-1;
            if (mx>=x && mx<x+width && my>=y && my<=y+h) {
                k=start+Math.round((p.length-1-start)*(mx-x)/(width-1f));
                g.fill(mx,y,mx+1,y+h,0x88ffffff);
            }
            text(g,date(p[k].time)+"   "+fmt(c.price(p[k].free))+" EMR",x,y+h+6,width,WHITE);
        }
    }

    private void exchange(GuiGraphicsExtractor g) {
        Market r=rows[selected];
        Coin coin=COINS[selected];
        button(g,"<",69,78,22,18,false);
        text(g,coin.name(),103,83,36,COLORS[selected]);
        button(g,">",144,78,23,18,false);
        button(g,"12",171,78,47,18,range==12);
        button(g,"96",220,78,47,18,range==96);
        text(g,fmt(coin.price(r.free()))+" EMR",274,83,130,GOLD);
        g.fill(69,99,267,187,PANEL);
        for (int i=0;i<4;i++) g.fill(74,105+i*19,262,106+i*19,LINE);
        chart(g,selected,74,105,188,57,range,GOLD);
        form(g,273,66);
        text(g,"Баланс   "+cash+" EMR",71,193,168,WHITE);
        text(g,"В наличии   "+fmt(r.held/1000.0)+" "+coin,242,193,165,WHITE);
        long buys=0,sells=0;
        double lo=Double.MAX_VALUE,hi=0;
        for (int i=Math.max(0,r.points.length-range);i<r.points.length;i++) {
            Point p=r.points[i];
            buys+=Math.max(0,p.flow); sells+=Math.max(0,-p.flow);
            lo=Math.min(lo,coin.price(p.free)); hi=Math.max(hi,coin.price(p.free));
        }
        text(g,"Мин. "+fmt(lo)+"    Макс. "+fmt(hi)+" EMR",71,212,336,GRAY);
        int split=71+(int)(334*sells/Math.max(1,buys+sells));
        g.fill(71,231,405,235,buys+sells==0?LINE:GREEN);
        if (split>71) g.fill(71,231,split,235,RED);
        text(g,"Продажи "+sells,71,242,164,RED);
        text(g,"Покупки "+buys,242,242,165,GREEN);
        text(g,"Запас   "+fmt(r.free()/1000.0)+" "+coin,71,261,166,WHITE);
        text(g,"Объём   "+(buys+sells)+" EMR",242,261,165,WHITE);
        text(g,"Цена меняется после сделок игроков этого мира",71,277,337,GRAY);
    }

    private void form(GuiGraphicsExtractor g,int left,int width) {
        String[] labels=tab==1?new String[]{"Купить","Продать"}:new String[]{"Пополнить","Вывести","В Steamine"};
        for (int i=0;i<labels.length;i++)
            button(g,labels[i],left+i*width,99,width-2,18,i==mode);
        g.fill(left,120,405,142,PANEL);
        String unit=tab==1?COINS[selected].name():"EMR";
        text(g,(input.isEmpty()?"0":input)+(typing?"_ ":" ")+unit,left+5,127,400-left,typing?GOLD:WHITE);
        String note=tab==1?(mode==0?"−":"+")+total()+" EMR":
            new String[]{"MineBank → Bimine","Bimine → MineBank","Bimine → Steamine"}[mode];
        if (tab==1 && amount()>0 && total()>0) {
            String avg=fmt(total()*1000.0/amount());
            note+="   @ "+avg;
        }
        text(g,note,left+3,149,401-left,GRAY);
        button(g,wait>0?"...":confirm?"Подтвердить":"Проверить",left,166,405-left,21,true);
    }

    private void wallet(GuiGraphicsExtractor g) {
        text(g,"MineBank   "+bank+" EMR",71,83,165,GRAY);
        text(g,"Bimine   "+cash+" EMR",240,83,167,GOLD);
        form(g,68,113);
        long value=0;
        for (int i=0;i<5;i++) {
            Market r=rows[i];
            long worth=-COINS[i].quote(r.free(),-r.held);
            value+=worth;
            int y=217+i*14;
            text(g,COINS[i].name()+"   "+fmt(r.held/1000.0),71,y,155,COLORS[i]);
            text(g,worth+" EMR",240,y,160,WHITE);
        }
        text(g,"Итого "+(cash+value)+" EMR",71,196,165,WHITE);
        text(g,"Сделок "+trades+"   P/L "+(net+value),240,196,168,net+value<0?RED:GREEN);
        text(g,"Операции   /   EMR",71,292,330,GOLD);
        for (int i=0;i<log.length;i++) {
            String[] a=log[i].split(" ");
            String desc=switch(a[1]) {
                case "open" -> "Регистрация";
                case "in" -> "Из MineBank";
                case "out" -> "В MineBank";
                case "store" -> "В Steamine";
                default -> (a[1].equals("buy")?"Куплено ":"Продано ")+fmt(Long.parseLong(a[3])/1000.0)+" "+a[2];
            };
            int y=308+i*16;
            text(g,date(Long.parseLong(a[0])),71,y,82,GRAY);
            text(g,desc,154,y,166,WHITE);
            text(g,a[4],323,y,83,a[4].startsWith("-")?RED:GREEN);
        }
    }
}

