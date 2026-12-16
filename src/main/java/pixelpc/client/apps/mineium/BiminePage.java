package pixelpc.client.apps.mineium;

import java.util.*;
import net.minecraft.network.chat.Component;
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
    private static final String[] TABS={"Рынок","Торги","Кошелёк","История","Профили"};
    private static final String[] OPS={"in","out"};
    private static final DateTimeFormatter DATE=DateTimeFormatter.ofPattern("dd.MM HH:mm").withZone(ZoneId.systemDefault());
    private record Point(long time,long free,long flow) {}
    private record Market(long held,Point[] points) {
        long free() { return points[points.length-1].free; }
        double change(Coin c) { return (c.price(free())/c.price(points[0].free)-1)*100; }
        long volume() {
            long sum=0;
            for (Point p:points) sum+=Math.abs(p.flow);
            return sum;
        }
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

    private record Position(long cost,long worth,long average,long spot,long pnl,long percent,String event,long[] quick) {
        static Position parse(String raw) {
            var a=raw.split(":");
            long[] quick=new long[6];
            for (int i=0;i<6;i++) quick[i]=Long.parseLong(a[7+i]);
            return new Position(Long.parseLong(a[0]),Long.parseLong(a[1]),Long.parseLong(a[2]),
                Long.parseLong(a[3]),Long.parseLong(a[4]),Long.parseLong(a[5]),a[6],quick);
        }
    }
    private record Summary(long cost,long worth,long pnl,long realized,long open,long balance,String regime) {
        static Summary parse(String raw) {
            var a=raw.split(":");
            return new Summary(Long.parseLong(a[0]),Long.parseLong(a[1]),Long.parseLong(a[2]),
                Long.parseLong(a[3]),Long.parseLong(a[4]),Long.parseLong(a[5]),a[6]);
        }
    }
    private Summary summary;
    private final Position[] assets=new Position[5];
    private int shortcut=-1;
    private static final String[] QUICK={"25%","50%","MAX"};
    private void choose(int index) {
        confirm=typing=false;
        shortcut=index;
        long lots=assets[selected].quick[mode*3+index];
        input=lots==0?"":BigDecimal.valueOf(lots,3).stripTrailingZeros().toPlainString();
        if (lots==0) { shortcut=-1; message("Недостаточно средств для этого объёма"); }
    }
    private static int tint(long value) { return value>0?GREEN:value<0?RED:GRAY; }
    private static String event(String value) {
        return switch(value) {
            case "bull" -> "Рост";
            case "bear" -> "Спад";
            case "crash" -> "Обвал";
            case "recovery" -> "Восстановление";
            case "sideways" -> "Боковой тренд";
            case "pump" -> "Резкий рост";
            case "dump" -> "Резкое падение";
            default -> "Смешанный рынок";
        };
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
    private boolean background,previewAfterRefresh;
    boolean showProgress() { return wait>0 && !background; }
    private int mx,my;
    private boolean visible,searching;
    private String target="";
    private Portfolio profile;
    private record Portfolio(String user,boolean own,boolean shared,long net,long[] lots,long[] values,
                             long[] times,long[] history) {
        static Portfolio read(String data) {
            var lines=data.split("\\n",-1);
            var h=lines[0].split(" ");
            long[] lots=new long[5],values=new long[5];
            for (int i=0;i<5;i++) {
                String[] pair=h[5+i].split(":");
                lots[i]=Long.parseLong(pair[0]);
                values[i]=Long.parseLong(pair[1]);
            }
            String[] samples=lines[1].isEmpty()?new String[0]:lines[1].split(",");
            long[] times=new long[samples.length],history=new long[samples.length];
            for (int i=0;i<samples.length;i++) {
                String[] pair=samples[i].split(":");
                times[i]=Long.parseLong(pair[0]);
                history[i]=Long.parseLong(pair[1]);
            }
            return new Portfolio(h[1],Boolean.parseBoolean(h[2]),Boolean.parseBoolean(h[3]),
                Long.parseLong(h[4]),lots,values,times,history);
        }
    }

    private final java.util.function.BooleanSupplier hasMail;
    private final Runnable openMail;
    BiminePage(Font font,java.util.function.BooleanSupplier hasMail,Runnable openMail) {
        this.font=font;
        this.hasMail=hasMail;
        this.openMail=openMail;
    }
    void bind(UUID id,Consumer<String> sender) { token=id; send=sender; }
    void leave() { previewAfterRefresh=false; typing=confirm=false; refresh=0; profile=null; }
    void tick(boolean shown) {
        if (messageTicks>0) messageTicks--;
        if (wait>0 && --wait==0) { previewAfterRefresh=background=false; searching=false; profile=null; rows=null; message("Нет ответа сервера"); }
        if (shown && send!=null && !confirm && wait==0 && --refresh<=0) {
            if (tab==4 && rows!=null && joined && !typing) {
                searching=true;
                request("profile "+(target.isEmpty()?name:target),profile!=null);
            } else request("sync",rows!=null);
        }
    }
    private void request(String action) { request(action,false); }
    private void request(String action,boolean silent) {
        background=silent;
        wait=120;
        refresh=60;
        confirm=false;
        send.accept("bi:"+action);
    }
    private static String tr(String key) { return Component.translatable("gui.pixelpc.bimine."+key).getString(); }
    private String noticeText() { return notice.equals("needMail")?tr(notice):notice; }
    private void message(String text) { notice=text; messageTicks=70; }
    void receive(Control cmd) {
        if (token==null || !cmd.target().equals(token.toString()) || !cmd.action().equals("bimine")) return;
        response(cmd.value());
    }
    void response(String data) {
        wait=0;
        boolean preview=previewAfterRefresh, silent=background;
        previewAfterRefresh=background=false;
        boolean lookup=searching;
        searching=false;
        if (data.equals("no-mail")) { message("needMail"); return; }
        if (data.equals("busy")) { refresh=10; if (!silent || preview) message("Банк занят. Обновляю данные"); return; }
        try {
            if (lookup) {
                if (tab!=4) return;
                profile=data.startsWith("profile ")?Portfolio.read(data):null;
                if (profile==null) message("Профиль закрыт или не найден");
                return;
            }
            String[] lines=data.split("\n");
            String[] h=lines[0].split(" ");
            name=h[1]; bank=Long.parseLong(h[2]); cash=Long.parseLong(h[3]);
            seq=Long.parseLong(h[4]); joined=Boolean.parseBoolean(h[5]);
            trades=Long.parseLong(h[6]); net=Long.parseLong(h[7]);
            visible=h.length>8 && h[8].equals("1");
            Market[] updated=new Market[COINS.length];
            for (int i=0;i<COINS.length;i++) updated[i]=Market.read(lines[i+1]);
            summary=h.length>=15?Summary.parse(h[9]):null;
            for (int i=0;i<5;i++) assets[i]=summary==null?null:Position.parse(h[i+10]);
            rows=updated;
            if (tab==1 && shortcut>=0 && summary!=null && h[0].equals("sync")) choose(shortcut);
            else shortcut=-1;
            log=Arrays.copyOfRange(lines,1+rows.length,lines.length);
            if (tab==4 && joined && !typing) refresh=1;
            // A click during polling can only open a preview at the refreshed quote.
            if (preview && h[0].equals("sync") && !confirm) submit();
            if (!h[0].equals("sync")) {
                if (h[0].equals("ok")) input="";
                message(switch(h[0]) {
                    case "ok" -> "Готово";
                    case "funds" -> "Проверь баланс в EMR";
                    case "coins" -> "Недостаточно монет";
                    case "stale" -> "Данные изменились. Проверь цену ещё раз";
                    case "size" -> "Измени объём, минимум 0,01 EMR";
                    default -> "Операция отклонена";
                });
            }
        } catch (RuntimeException bad) { rows=null; message("Ошибка данных Bimine"); }
    }

    private static String fmt(double v) {
        return String.format(Locale.ROOT,"%.3f",v).replaceFirst("\\.?0+$","");
    }
    private static String money(long value) { return BigDecimal.valueOf(value,2).toPlainString(); }
    private static String price(double value) {
        return BigDecimal.valueOf(value/100).setScale(5,java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }
    private static String pct(double v) { return String.format(Locale.ROOT,"%+.2f%%",v); }
    private static String date(long seconds) { return seconds==0?"Старт":DATE.format(Instant.ofEpochSecond(seconds)); }
    private long amount() {
        try {
            return new BigDecimal(input).movePointRight(tab==1?3:2).longValueExact();
        } catch (NumberFormatException | ArithmeticException e) { return 0; }
    }
    private long total() {
        if (tab==2) return amount();
        return Math.abs(COINS[selected].quote(rows[selected].free(),mode==0?amount():-amount()));
    }
    boolean type(String text) {
        if (!typing || confirm) return false;
        if (tab==4) {
            if ((input+text).matches("[a-zA-Z0-9_]{0,16}")) input+=text;
            return true;
        }
        String next=input+text.replace(',','.');
        if (next.matches(tab==1?"[0-9]{0,8}(\\.[0-9]{0,3})?":"[0-9]{0,8}(\\.[0-9]{0,2})?")) input=next;
        return true;
    }
    boolean key(int key) {
        if (key==256 && (typing||confirm)) { typing=confirm=false; return true; }
        if (!typing) return false;
        if (key==259 && !input.isEmpty()) input=input.substring(0,input.length()-1);
        if (key==257 || key==335) {
            typing=false;
            if (tab==4) search();
        }
        return true;
    }
    boolean scroll(double delta) {
        if (rows!=null && (tab==0 || joined)) offset=Math.clamp(offset-(int)Math.signum(delta)*23,0,maxScroll());
        return true;
    }
    private int maxScroll() {
        if (tab!=0 && !joined) return 0;
        return switch(tab) {
            case 0 -> 96;
            case 1 -> 66;
            case 2 -> {
                int count=0;
                if (rows!=null) for (Market row:rows) if (row.held>0) count++;
                yield summary==null || count==0?0:8+56*count+(summary.cost<0?14:0);
            }
            case 3 -> Math.max(0,log.length*16-116);
            default -> profile==null?0:90;
        };
    }
    private void page(int next) {
        tab=next; offset=mode=0; shortcut=-1;
        input=target="";
        leave();
    }
    private void lookup() {
        searching=true;
        request("profile "+(target.isEmpty()?name:target));
    }
    private void search() {
        if (wait>0) { message("Дождись ответа"); return; }
        target=input;
        offset=0;
        profile=null;
        lookup();
    }
    private void submit() {
        if (wait>0) {
            previewAfterRefresh=background && !searching && !confirm;
            return;
        }
        if (amount()<=0) { message("Введи сумму"); return; }
        if (total()==0) { message("Измени объём, минимум 0,01 EMR"); return; }
        if (!confirm) { confirm=true; return; }
        String op=tab==1?(mode==0?"buy":"sell"):OPS[mode];
        request(op+" "+seq+" "+selected+" "+rows[selected].free()+" "+amount());
    }
    void click(int x,int y) {
        if (rows==null) return;
        messageTicks=0;
        previewAfterRefresh=false;
        typing=false;
        if (y<72) {
            if (x>=126 && x<411 && y>=54) page((x-126)/57);
            return;
        }
        y+=offset;
        if (tab==0) {
            if (y>=91 && y<191) { selected=(y-91)/20; page(1); }
            return;
        }
        if (!joined) {
            if (x>=150 && x<330 && y>=105 && y<124 && wait==0) {
                if (hasMail.getAsBoolean()) request("mail");
                else openMail.run();
                return;
            }
            if (x>=166 && x<314 && y>=130 && y<147 && wait==0) request("open 0 0 0 1");
            return;
        }
        if (tab==3) return;
        if (tab==4) {
            if (y>=76 && y<92) {
                if (x<209) typing=true;
                else if (x<268) search();
                else if (x<320) { input=""; search(); }
                else if (wait==0 && profile!=null && profile.own) {
                    request("privacy "+seq+" 0 0 "+(profile.shared?1:2));
                }
            }
            return;
        }
        if (tab==1 && y>=75 && y<90) {
            if (x>=68 && x<105) { selected=(selected+(x<86?4:1))%5; page(1); }
            if (x>=211 && x<279) range=x<245?12:96;
            return;
        }
        int left=tab==1?284:69;
        int split=tab==1?346:144;
        if (y>=94 && y<109 && x>=left && x<(tab==1?408:219)) {
            if (shortcut>=0) input="";
            shortcut=-1;
            mode=x<split?0:1;
            confirm=false;
        } else if (x>=left && x<(tab==1?408:219) && y>=112 && y<128) {
            shortcut=-1; confirm=false; typing=true;
        } else if (tab==1 && summary!=null && x>=284 && x<407 && y>=130 && y<145) {
            choose((x-284)/41);
        } else if (x>=left && x<(tab==1?408:219) && y>=161 && y<178) submit();
        else confirm=false;
    }

    private void text(GuiGraphicsExtractor g,String s,int x,int y,int w,int color) {
        g.text(font,font.plainSubstrByWidth(s,w),x,y,color,false);
    }
    private void right(GuiGraphicsExtractor g,String s,int end,int y,int w,int color) {
        String fit=font.plainSubstrByWidth(s,w);
        text(g,fit,end-font.width(fit),y,w,color);
    }
    private void button(GuiGraphicsExtractor g,String label,int x,int y,int w,int h,boolean active) {
        boolean hover=mx>=x && mx<x+w && my>=y && my<y+h;
        g.fill(x,y,x+w,y+h,active?(hover?0xffffde79:GOLD):hover?0xff3e4758:PANEL);
        String s=font.plainSubstrByWidth(label,w-4);
        text(g,s,x+(w-font.width(s))/2,y+(h-8)/2,w,active?BG:WHITE);
    }

    void render(GuiGraphicsExtractor g,int x,int y) {
        mx=x; my=y;
        offset=Math.min(offset,maxScroll());
        g.fill(64,53,416,214,BG);
        text(g,"BIMINE",70,58,50,GOLD);
        if (showProgress()) g.fill(69,69,69+wait*49/120,70,GOLD);
        for (int i=0;i<5;i++) {
            int left=126+i*57;
            button(g,TABS[i],left,54,56,15,false);
            if (i==tab) g.fill(left+6,69,left+50,70,GOLD);
        }
        if (rows==null) {
            text(g,send==null?"Нужен вход через MineID":messageTicks>0?noticeText():"Загрузка рынка...",80,121,322,GRAY);
            return;
        }
        g.enableScissor(64,72,416,214);
        g.pose().pushMatrix();
        try {
            g.pose().translate(0,-offset);
            my=y>=72?y+offset:-1;
            if (tab==0) overview(g);
            else if (!joined) {
                text(g,tr("signIn"),204,85,110,WHITE);
                button(g,tr(hasMail.getAsBoolean()?"continue":"create"),150,105,180,19,true);
                button(g,tr("mineId"),166,130,148,17,false);
            } else switch(tab) {
                case 1 -> exchange(g);
                case 2 -> wallet(g);
                case 3 -> history(g);
                case 4 -> profiles(g);
            }
        } finally { g.pose().popMatrix(); g.disableScissor(); }
        if (maxScroll()>0) {
            int h=142*142/(142+maxScroll()),top=72+offset*(142-h)/maxScroll();
            g.fill(413,top,415,top+h,GRAY);
        }
        if (messageTicks>0) {
            g.fill(67,198,411,213,LINE);
            text(g,noticeText(),74,201,331,GOLD);
        }
    }

    private void overview(GuiGraphicsExtractor g) {
        text(g,"Монета",73,78,82,GRAY);
        right(g,"Курс EMR",222,78,72,GRAY);
        right(g,"Изм.",277,78,50,GRAY);
        right(g,"Объём",346,78,64,GRAY);
        text(g,"Тренд",359,78,50,GRAY);
        for (int i=0;i<5;i++) {
            int y=91+20*i;
            Market r=rows[i];
            Coin coin=COINS[i];
            double change=r.change(coin);
            int tint=change<0?RED:change>0?GREEN:GRAY;
            g.fill(68,y,409,y+19,my>=y && my<y+20?LINE:PANEL);
            g.fill(68,y,70,y+19,COLORS[i]);
            text(g,coin.name(),74,y+6,24,COLORS[i]);
            String move=summary==null?"":assets[i].event;
            if (move.equals("pump") || move.equals("dump")) text(g,move.toUpperCase(Locale.ROOT),99,y+6,52,move.equals("pump")?GREEN:RED);
            else text(g,coin.title,99,y+6,52,WHITE);
            right(g,price(coin.price(r.free())),222,y+6,69,WHITE);
            right(g,pct(change),277,y+6,53,tint);
            right(g,money(r.volume()),346,y+6,67,WHITE);
            chart(g,i,352,y+4,52,10,96,tint);
        }
        text(g,"96 точек   /   Объём в EMR",72,197,178,GRAY);
        if (summary!=null) right(g,event(summary.regime),406,197,155,GOLD);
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
        g.fill(68,214,409,307,PANEL);
        text(g,"Активность рынка",79,223,210,WHITE);
        if (volume==0) {
            text(g,"Пока нет сделок",79,245,260,GOLD);
            text(g,"Курс меняется раз в минуту",79,263,298,GRAY);
            return;
        }
        int share=(int)Math.round(100.0*buys/volume);
        for (int i=0;i<=100;i++) {
            double angle=Math.PI*i/100;
            int x=133-(int)Math.round(45*Math.cos(angle)),y=291-(int)Math.round(45*Math.sin(angle));
            int tint=i<30?RED:i<50?0xffff9847:i<70?GOLD:GREEN;
            g.fill(x-2,y-2,x+3,y+3,tint);
        }
        double angle=Math.PI*share/100;
        int x=133-(int)Math.round(45*Math.cos(angle)),y=291-(int)Math.round(45*Math.sin(angle));
        g.fill(x-3,y-3,x+4,y+4,WHITE);
        text(g,share+"%",121,275,49,WHITE);
        text(g,"Покупки "+share+"%",200,243,101,GREEN);
        text(g,"Продажи "+(100-share)+"%",305,243,100,RED);
        g.fill(200,259,400,263,RED);
        if (share>0) g.fill(200,259,200+2*share,263,GREEN);
        text(g,"Оборот "+money(volume)+" EMR",200,271,202,WHITE);
        text(g,"Лидер по объёму   "+COINS[leader],200,287,202,GOLD);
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
            text(g,date(p[k].time)+"   "+price(c.price(p[k].free))+" EMR",x,y+h+6,width,WHITE);
        }
    }

    private void exchange(GuiGraphicsExtractor g) {
        Market r=rows[selected];
        Coin coin=COINS[selected];
        button(g,"<",68,75,17,15,false);
        button(g,">",86,75,17,15,false);
        text(g,coin+"  "+price(coin.price(r.free()))+" EMR",108,78,100,COLORS[selected]);
        button(g,"12",211,75,32,15,range==12);
        button(g,"96",245,75,32,15,range==96);
        right(g,money(cash)+" EMR",407,78,123,GOLD);
        g.fill(68,93,278,195,PANEL);
        for (int i=0;i<5;i++) g.fill(72,98+i*19,274,99+i*19,LINE);
        chart(g,selected,72,98,202,76,range,GOLD);
        form(g,true);
        text(g,fmt(r.held/1000.0)+" "+coin,285,184,121,WHITE);
        long buys=0,sells=0;
        double lo=Double.MAX_VALUE,hi=0;
        for (int i=Math.max(0,r.points.length-range);i<r.points.length;i++) {
            Point p=r.points[i];
            buys+=Math.max(0,p.flow); sells+=Math.max(0,-p.flow);
            lo=Math.min(lo,coin.price(p.free)); hi=Math.max(hi,coin.price(p.free));
        }
        text(g,"Мин. "+price(lo)+"   Макс. "+price(hi)+" EMR",71,201,208,GRAY);
        int split=71+(int)(334*sells/Math.max(1,buys+sells));
        g.fill(71,222,405,226,buys+sells==0?LINE:GREEN);
        if (split>71) g.fill(71,222,split,226,RED);
        text(g,"Продажи "+money(sells),71,233,164,RED);
        text(g,"Покупки "+money(buys),242,233,165,GREEN);
        text(g,"Запас   "+fmt(coin.stock(r.free())/1000.0)+" "+coin,71,252,166,WHITE);
        text(g,"Объём   "+money(buys+sells)+" EMR",242,252,165,WHITE);
    }

    private void form(GuiGraphicsExtractor g,boolean trade) {
        int left=trade?284:69,w=trade?62:75;
        button(g,trade?"Купить":"Пополнить",left,94,w-2,15,mode==0);
        button(g,trade?"Продать":"Вывести",left+w,94,w-2,15,mode==1);
        g.fill(left,112,left+w*2-2,128,typing?LINE:PANEL);
        String unit=trade?COINS[selected].name():"EMR";
        text(g,(input.isEmpty()?"0":input)+(typing?"_ ":" ")+unit,left+4,116,w*2-8,typing?GOLD:WHITE);
        String note=trade?(mode==0?"−":"+")+money(total())+" EMR":
            (mode==0?"MineBank → Bimine":"Bimine → MineBank");
        if (trade && summary!=null) {
            for (int i=0;i<3;i++) button(g,QUICK[i],left+i*41,130,39,15,shortcut==i);
        }
        text(g,note,left+2,trade?148:133,w*2-5,GRAY);
        if (trade && total()>0) text(g,"Сред. "+price(total()*1000.0/amount()),left+2,201,120,WHITE);
        button(g,showProgress()?"...":confirm?"Подтвердить":"Проверить",left,161,w*2-2,17,true);
    }
    private void wallet(GuiGraphicsExtractor g) {
        text(g,"MineBank  "+money(bank)+" EMR",69,78,169,GRAY);
        right(g,"Bimine  "+money(cash)+" EMR",407,78,167,GOLD);
        form(g,false);
        if (summary==null) return;
        boolean known=summary.cost>=0;
        text(g,"Портфель  /  EMR",228,95,178,GOLD);
        metric(g,"Вложено",summary.cost,110,known,WHITE);
        metric(g,"Стоимость",summary.worth,124,true,WHITE);
        metric(g,"Закрытый P&L",summary.realized,138,known,tint(summary.realized));
        metric(g,"Открытый P&L",summary.open,152,known,tint(summary.open));
        metric(g,"Итого P&L",summary.pnl,166,true,tint(summary.pnl));
        text(g,"Сделок  "+trades,70,185,118,GRAY);
        right(g,"С учётом EMR   "+money(summary.balance),407,185,210,WHITE);
        text(g,"Пополнение Steamine доступно в магазине",70,200,335,GRAY);
        int y=218;
        for (int i=0;i<5;i++) {
            if (rows[i].held==0) continue;
            var a=assets[i];
            boolean valid=a.cost>=0;
            g.fill(68,y,409,y+52,PANEL);
            g.fill(68,y,70,y+52,COLORS[i]);
            text(g,COINS[i]+"   "+fmt(rows[i].held/1000.0),75,y+5,128,COLORS[i]);
            String profit=valid?money(a.pnl)+" EMR   "+pct(a.percent/100.0):"P&L н/д";
            right(g,profit,403,y+5,198,valid?tint(a.pnl):GRAY);
            text(g,"Средняя   "+(valid?price(a.average/1e6):"н/д"),75,y+22,158,GRAY);
            text(g,"Курс   "+price(a.spot/1e6),242,y+22,161,WHITE);
            text(g,"Вложено   "+(valid?money(a.cost):"н/д"),75,y+37,158,GRAY);
            text(g,"Стоимость   "+money(a.worth),242,y+37,161,WHITE);
            y+=56;
        }
        if (!known) text(g,"н/д — неполная история старых покупок",71,y,338,GRAY);
    }
    private void metric(GuiGraphicsExtractor g,String label,long value,int y,boolean known,int color) {
        text(g,label,228,y,84,GRAY);
        right(g,known?money(value):"н/д",407,y,94,known?color:GRAY);
    }

    private void history(GuiGraphicsExtractor g) {
        text(g,"Дата",71,78,75,GRAY);
        text(g,"Операция",149,78,151,GRAY);
        right(g,"EMR",406,78,80,GRAY);
        if (log.length==0) text(g,"Операций пока нет",71,104,300,GRAY);
        for (int i=0;i<log.length;i++) {
            int y=94+i*16;
            if (y-offset<62 || y-offset>214) continue;
            String[] a=log[i].split(" ");
            boolean store=a[1].startsWith("redeem:");
            String desc=store?"Steamine −"+fmt(Long.parseLong(a[3])/1000.0)+" "+a[2]:switch(a[1]) {
                case "open" -> "Регистрация";
                case "privacy" -> a[3].equals("2")?"Профиль открыт":"Профиль закрыт";
                case "in" -> "Из MineBank";
                case "out" -> "В MineBank";
                case "store" -> "В Steamine";
                default -> (a[1].equals("buy")?"Куплено ":"Продано ")+fmt(Long.parseLong(a[3])/1000.0)+" "+a[2];
            };
            long delta=store?Long.parseLong(a[1].substring(7)):Long.parseLong(a[4]);
            if (i%2==0) g.fill(68,y-4,409,y+10,PANEL);
            text(g,date(Long.parseLong(a[0])),71,y,75,GRAY);
            text(g,desc,149,y,169,WHITE);
            right(g,(store?"→ ":"")+money(delta),406,y,86,store?GOLD:delta<0?RED:GREEN);
        }
    }

    private void profiles(GuiGraphicsExtractor g) {
        g.fill(69,76,206,92,typing?LINE:PANEL);
        text(g,input.isEmpty()&&!typing?"Имя MineID":input+(typing?"_":""),74,80,128,WHITE);
        button(g,"Найти",209,76,56,16,false);
        button(g,"Мой",268,76,49,16,false);
        if (profile==null) {
            text(g,wait>0?"Поиск...":"Профиль закрыт или не найден",71,105,325,GRAY);
            return;
        }
        if (profile.own) button(g,profile.shared?"Скрыть":"Открыть",320,76,88,16,false);
        else right(g,"Только чтение",408,80,88,GRAY);
        long sum=Arrays.stream(profile.values).sum();
        text(g,profile.user,71,100,100,GOLD);
        text(g,money(sum)+" EMR",174,100,112,WHITE);
        long pnl=profile.net+sum;
        right(g,"P/L "+money(pnl),407,100,119,tint(pnl));
        int x=70;
        for (int i=0;i<5;i++) {
            int y=128+14*i;
            double part=sum==0?0:(double)profile.values[i]/sum;
            int width=(int)Math.round(335*part);
            if (width>0) g.fill(x,115,x+width,119,COLORS[i]);
            x+=width;
            text(g,COINS[i].name(),72,y,36,COLORS[i]);
            right(g,fmt(profile.lots[i]/1000.0),200,y,90,WHITE);
            right(g,money(profile.values[i])+" EMR",333,y,126,WHITE);
            right(g,String.format(Locale.ROOT,"%.1f%%",part*100),406,y,65,GRAY);
        }
        text(g,"Стоимость монет   /   EMR",71,201,219,GRAY);
        if (profile.own) right(g,profile.shared?"Виден всем":"Приватный",407,201,115,profile.shared?GREEN:GRAY);
        long[] path=profile.history;
        if (path.length==0) { text(g,"Ожидание первой точки рынка",72,230,300,GRAY); return; }
        long lo=Arrays.stream(path).min().orElse(0),hi=Arrays.stream(path).max().orElse(0);
        g.fill(69,216,408,281,PANEL);
        int prev=0;
        for (int i=0;i<=330;i++) {
            double pos=i*(path.length-1)/330.0;
            int k=(int)pos;
            double v=path[k]+(pos-k)*(path[Math.min(k+1,path.length-1)]-path[k]);
            int y=lo==hi?247:275-(int)Math.round(54*(v-lo)/(hi-lo));
            if (i==0) prev=y;
            g.fill(73+i,Math.min(y,prev),74+i,Math.max(y,prev)+1,GOLD);
            prev=y;
        }
        int k=path.length-1;
        if (mx>=73 && mx<=403 && my>=216 && my<=281) {
            k=Math.round((mx-73)*k/330f);
            g.fill(mx,216,mx+1,281,GRAY);
        }
        text(g,date(profile.times[k])+"    "+money(path[k])+" EMR",71,287,330,WHITE);
    }
}
