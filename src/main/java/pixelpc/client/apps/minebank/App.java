package pixelpc.client.apps.minebank;

import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import pixelpc.Control;
import pixelpc.BankRules;
import pixelpc.WorkShift;
import pixelpc.BankRules.*;
import pixelpc.client.DesktopApp;

public final class App implements DesktopApp {
    private static final int NAVY=0xff102635, TEAL=0xff087968, MINT=0xff88f1cb, INK=0xff153544,
        PAPER=0xfff1f6f5, WHITE=0xffffffff, MUTED=0xff48616c, RED=0xffa43538;
    private static final String[] TABS={"history","transfer","earn","cards","savings","checkout"};
    private static final DateTimeFormatter DATE=DateTimeFormatter.ofPattern("dd.MM HH:mm").withZone(ZoneId.systemDefault());
    private final Context context;
    private UUID token;
    private Consumer<String> send;
    private String name="",recipient="",amount="",answer="",status="";
    private long balance,rev,daily,job,received;
    private int tab,field,offset,pending,a,b;
    private boolean confirm,dirty,ready;
    private List<Row> rows=List.of();
    private final long[] cards=new long[2],limits=new long[2],counts=new long[Career.values().length];
    private final boolean[] frozen=new boolean[2],owned=new boolean[Product.values().length];
    private int slot,role;
    private ShiftPanel shift;
    private boolean directory;
    private void startShift() {
        shift=new ShiftPanel(new WorkShift(Career.values()[role],a,b,counts[role]),context==null?null:context.mc());
        status="";
    }
    private void leaveShift() { shift=null; directory=false; }
    private void submitShift() {
        if (shift.game.won() && left(job)==0) request("job "+rev+" "+shift.game.role+" "+shift.game.trace());
    }
    private long savings,principal,maturity;
    private boolean term;
    private Product product;
    private Runnable openBank;
    public void onCheckout(Runnable open) { openBank=open; }
    public boolean owns(Product item) { return owned[item.ordinal()]; }
    public void checkout(Product item) {
        if (send==null || openBank==null || pending>0 || owns(item)) return;
        leaveShift();
        product=item;
        confirm=false;
        tab=5;
        openBank.run();
    }
    private void cardAction(String action) { request("card "+rev+" "+slot+" "+action); }
    private void save(String action) {
        long value=cents(amount);
        if (value<=0) status="invalid";
        else if (action.equals("term") && value<100) status="minimum";
        else if (action.equals("term") && !confirm) { confirm=true; status=""; }
        else request(action+" "+rev+" "+value);
    }

    record Row(long time,String type,String peer,long delta) {}
    public App(Context context) { this.context=context; }
    public String title() { return "MineBank"; }
    public int order() { return 65; }
    public Window window() { return Window.FULL; }
    public int background() { return PAPER; }
    public void bind(UUID token,Consumer<String> send) { this.token=token; this.send=send; }

    public void focus(boolean visible) {
        if (visible && send!=null && pending==0 && !confirm) request("sync");
    }
    public void close() {
        leaveShift();
        tab=field=offset=0;
        confirm=false;
        recipient=amount=answer="";
    }
    private Consumer<String> cloudReply;
    public void buyCloud(pixelpc.CloudPlan plan,Consumer<String> notify) {
        if (pending>0 || send==null || !ready) {
            notify.accept(pending>0?"loading":"error");
            if (pending==0) request("sync");
            return;
        }
        cloudReply=notify;
        request("cloud "+rev+" "+plan.ordinal());
    }
    private void finishCloud() {
        if (cloudReply==null) return;
        var callback=cloudReply;
        cloudReply=null;
        callback.accept(status.isEmpty()?"error":status);
    }
    private void request(String command) {
        if (send==null || pending>0) return;
        pending=200;
        dirty=false;
        status="loading";
        send.accept(command);
    }
    public void tick(boolean visible) {
        if (visible && shift!=null && pending==0) shift.tick();
        if (pending>0 && --pending==0) { leaveShift(); ready=false; status="error"; finishCloud(); }
        if (visible && dirty && pending==0 && !confirm) request("sync");
    }
    public void receive(CustomPacketPayload packet) {
        if (token==null || !(packet instanceof Control c) || !token.toString().equals(c.target())) return;
        if (c.action().equals("bankChanged") || c.action().equals("bankRefresh")) dirty=true;
        if (c.action().equals("bank")) response(c.value());
    }
    void response(String value) {
        pending=0;
        confirm=false;
        ready=false;
        int oldA=a,oldB=b;
        long previous=counts[role];
        status="error";
        try {
            String[] lines=value.split("\n");
            String[] h=lines[0].split(" ");
            if (h.length!=19+counts.length || lines.length>51 || !h[1].matches("[a-zA-Z0-9_]{3,16}")) return;
            var list=new ArrayList<Row>();
            for (int i=1;i<lines.length;i++) {
                String[] r=lines[i].split(" ");
                if (r.length!=4) return;
                long timestamp=Long.parseLong(r[0]);
                if (timestamp<0 || timestamp>253402300799L) return;
                list.add(new Row(timestamp,r[1],r[2],Long.parseLong(r[3])));
            }
            name=h[1]; balance=Long.parseLong(h[2]); rev=Long.parseLong(h[3]);
            daily=Long.parseLong(h[4]); job=Long.parseLong(h[5]);
            a=Integer.parseInt(h[6]); b=Integer.parseInt(h[7]);
            savings=Long.parseLong(h[8]); principal=Long.parseLong(h[9]); maturity=Long.parseLong(h[10]);
            for (int i=0;i<2;i++) {
                cards[i]=Long.parseLong(h[11+i*3]);
                frozen[i]=h[12+i*3].equals("1");
                limits[i]=Long.parseLong(h[13+i*3]);
            }
            for (var item:Product.values()) owned[item.ordinal()]=h[17+item.ordinal()].equals("1");
            for (int i=0;i<counts.length;i++) counts[i]=Long.parseLong(h[19+i]);
            if (oldA!=a || oldB!=b || counts[role]!=previous) shift=null;
            rows=List.copyOf(list);
            offset=Math.min(offset,Math.max(0,rows.size()-6));
            received=System.nanoTime();
            status=h[0].equals("ok")?"":h[0];
            ready=true;
            if (status.equals("done")) {
                if (counts[role]>previous) {
                    var career=Career.values()[role];
                    status=career.level(previous)<career.level(counts[role])?"promotion":"paid";
                }
                answer=recipient=amount="";
                field=offset=0;
                if (tab==1 || tab==5) tab=0;
            }
        } catch (NumberFormatException bad) { status="error"; }
        finally { finishCloud(); }
    }

    private long left(long seconds) { return Math.max(0,seconds-(System.nanoTime()-received)/1_000_000_000L); }
    private String timer(long seconds) {
        return String.format(Locale.ROOT,"%02d:%02d:%02d",seconds/3600,seconds/60%60,seconds%60);
    }
    static long cents(String input) {
        if (!input.matches("[0-9]{1,8}([.,][0-9]{1,2})?")) return 0;
        return new java.math.BigDecimal(input.replace(',','.')).movePointRight(2).longValueExact();
    }
    private static String money(long value) {
        return String.format(Locale.ROOT,"%d.%02d Ɛ",value/100,value%100);
    }
    private void transfer() {
        long sum=cents(amount);
        if (!recipient.matches("[A-Za-z0-9_]{3,16}") || sum==0) status="invalid";
        else if (recipient.equalsIgnoreCase(name)) status="self";
        else if (sum>balance) status="funds";
        else if (!confirm) { confirm=true; status=""; }
        else request("send "+rev+" "+recipient+" "+sum);
    }
    private void solve() {
        if (Career.values()[role].interactive()) { startShift(); return; }
        if (left(job)==0 && !answer.isEmpty()) request("job "+rev+" "+Career.values()[role]+" "+answer);
    }
    public boolean type(String input) {
        if (!ready || confirm || pending>0 || shift!=null || directory) return false;
        if (tab==1 && field==0 && (recipient+input).matches("[A-Za-z0-9_]{1,16}")) recipient+=input;
        else if ((tab==1 && field==1 || tab==4 && (!term || principal==0)) && (amount+input).matches("[0-9]{1,8}([.,][0-9]{0,2})?")) amount+=input;
        else if (tab==2 && !Career.values()[role].interactive() && (answer+input).matches("[0-9]{1,5}")) answer+=input;
        else return false;
        status="";
        return true;
    }
    private String trim(String s) { return s.isEmpty()?"":s.substring(0,s.length()-1); }
    public boolean key(KeyEvent e) {
        if (!ready || pending>0) return false;
        if (directory || shift!=null) {
            if (e.key()==256) leaveShift();
            else if (shift!=null) {
                if (e.key()==257 || e.key()==335) submitShift();
                else shift.key(e.key());
            }
            return true;
        }
        if (confirm && e.key()==256) { confirm=false; return true; }
        if (confirm) return false;
        if (e.key()==258 && tab==1) field=1-field;
        else if (e.key()==259) {
            if (tab==1 && field==0) recipient=trim(recipient);
            else if (tab==1 || tab==4) amount=trim(amount);
            else if (tab==2) answer=trim(answer);
        } else if (e.key()==257 || e.key()==335) {
            if (tab==1) transfer();
            if (tab==2) solve();
        } else return false;
        return true;
    }
    public boolean scroll(double x,double y,double delta) {
        if (tab!=0 || !ready) return false;
        offset=Math.clamp(offset-(int)Math.signum(delta),0,Math.max(0,rows.size()-6));
        return true;
    }
    private static boolean hit(double x,double y,int l,int t,int w,int h) {
        return x>=l && x<l+w && y>=t && y<t+h;
    }
    public void click(double x,double y) {
        if (send==null || pending>0) return;
        if (ready && directory) {
            if (hit(x,y,323,27,83,18)) directory=false;
            for (int i=0;i<counts.length;i++) if (hit(x,y,16+i%2*200,50+i/2*31,192,28)) {
                role=i; directory=false; answer=status="";
            }
            return;
        }
        if (ready && shift!=null) {
            if (hit(x,y,244,181,72,23)) leaveShift();
            else if (hit(x,y,321,181,86,23)) {
                if (shift.game.won()) submitShift();
                else startShift();
            } else shift.click(x,y);
            return;
        }
        if (!ready) leaveShift();
        if (hit(x,y,15,183,121,22)) { confirm=false; request("sync"); return; }
        if (!ready) return;
        for (int i=0;i<5;i++) if (hit(x,y,15,85+i*19,121,18)) {
            tab=i; confirm=false; status=amount=""; field=0; return;
        }
        if (tab==0) {
            if (hit(x,y,356,30,23,18)) scroll(x,y,1);
            if (hit(x,y,382,30,23,18)) scroll(x,y,-1);
        } else if (tab==1) {
            if (confirm && hit(x,y,158,153,105,25)) confirm=false;
            else if (hit(x,y,268,153,137,25)) transfer();
            else if (!confirm && hit(x,y,158,67,247,25)) field=0;
            else if (!confirm && hit(x,y,158,115,247,25)) field=1;
        } else if (tab==2) {
            if (hit(x,y,309,27,96,19)) { directory=true; return; }
            if (hit(x,y,158,50,247,20) && left(daily)==0) request("daily "+rev);
            if (hit(x,y,158,76,24,20) || hit(x,y,381,76,24,20)) {
                role=Math.floorMod(role+(x<182?-1:1),counts.length);
                answer=status="";
            }
            if (hit(x,y,268,158,137,25)) solve();
        } else if (tab==3 || tab==5) {
            if (hit(x,y,158,51,247,20)) { slot=x<281?0:1; status=""; return; }
            if (tab==5) {
                if (hit(x,y,158,158,100,25)) { tab=0; product=null; }
                if (hit(x,y,264,158,141,25)) {
                    if (cards[slot]==0 || frozen[slot] || limits[slot]<product.price) tab=3;
                    else if (balance<product.price) status="funds";
                    else if (!owns(product)) request("pay "+rev+" "+slot+" "+product);
                }
            } else if (hit(x,y,158,149,120,21)) cardAction(cards[slot]==0?"issue":"freeze");
            else if (cards[slot]!=0 && hit(x,y,284,149,121,21)) cardAction("limit");
            else if (product!=null && !owns(product) && hit(x,y,158,173,247,18)) tab=5;
        } else if (tab==4) {
            if (hit(x,y,158,51,247,20)) { term=x>=281; confirm=false; amount=status=""; return; }
            if (hit(x,y,158,158,120,25)) {
                if (!term) save("deposit");
                else confirm=false;
            }
            if (hit(x,y,284,158,121,25)) {
                if (!term) save("withdraw");
                else if (principal==0) save("term");
                else if (left(maturity)==0) request("redeem "+rev);
            }
        }
    }

    private String tr(String key) { return Component.translatable("gui.pixelpc.bank."+key).getString(); }
    private void text(GuiGraphicsExtractor g,String s,int x,int y,int width,int color) {
        var font=context.mc().font;
        g.text(font,font.plainSubstrByWidth(s,width),x,y,color,false);
    }
    private void button(GuiGraphicsExtractor g,String s,int x,int y,int w,int h,int mx,int my,boolean enabled) {
        int color=!enabled?MUTED:hit(mx,my,x,y,w,h)?0xff0d9580:TEAL;
        g.fill(x,y,x+w,y+h,color);
        text(g,s,x+Math.max(4,(w-context.mc().font.width(s))/2),y+(h-8)/2,w-6,WHITE);
    }
    private void input(GuiGraphicsExtractor g,String value,int y,int w,boolean active) {
        g.fill(158,y,158+w,y+25,WHITE);
        g.fill(158,y+23,158+w,y+25,active?TEAL:0xffccdad8);
        text(g,value+(active?"_":""),166,y+8,w-12,INK);
    }
    public void render(GuiGraphicsExtractor g,int mx,int my) {
        g.fill(6,21,418,214,PAPER);
        if (ready && directory) { drawDirectory(g,mx,my); return; }
        if (ready && shift!=null) { drawShift(g,mx,my); return; }
        g.fill(6,21,145,214,NAVY);
        text(g,"MineBank 2.0",19,29,113,MINT);
        if (send==null) { text(g,tr("login"),158,100,250,INK); return; }
        text(g,"@"+name,19,43,116,WHITE);
        g.fill(15,57,136,79,MINT);
        text(g,ready?money(balance):"—",22,64,110,NAVY);
        for (int i=0;i<5;i++) {
            int y=85+i*19;
            if (tab==i || hit(mx,my,15,y,121,18)) g.fill(15,y,136,y+18,0xff224554);
            if (tab==i) g.fill(15,y,18,y+18,MINT);
            text(g,tr(TABS[i]),24,y+5,110,tab==i?MINT:WHITE);
        }
        button(g,tr("refresh"),15,183,121,22,mx,my,pending==0);
        boolean enabled=pending==0;
        if (!status.isEmpty()) {
            boolean paid=status.equals("paid") || status.equals("promotion");
            String receipt=paid && !rows.isEmpty()?"  +"+money(rows.getFirst().delta):"";
            text(g,tr(status)+receipt,158,196,251,paid || status.equals("done")?TEAL:enabled?RED:MUTED);
        }
        if (!ready) return;
        text(g,tr(confirm?(tab==4?"term": "confirm"):TABS[tab]),158,35,198,INK);
        if (tab==0) {
            button(g,"▲",356,30,23,18,mx,my,offset>0);
            button(g,"▼",382,30,23,18,mx,my,offset+6<rows.size());
            if (rows.isEmpty()) text(g,tr("empty"),158,74,242,MUTED);
            for (int i=0;i<6 && offset+i<rows.size();i++) {
                var row=rows.get(offset+i);
                int y=53+23*i;
                g.fill(158,y,405,y+22,WHITE);
                String label=row.peer.equals("-")?tr(row.type):(row.delta>0?"← ":"→ ")+row.peer;
                if (row.type.equals("atm")) {
                    int split=row.peer.lastIndexOf(':');
                    String id=split<0?"":row.peer.substring(0,split);
                    if (pixelpc.AtmPrices.ITEMS.containsKey(id) || pixelpc.AtmPrices.HARDWARE.containsKey(id)) {
                        var item=net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(
                            net.minecraft.resources.Identifier.parse(id));
                        label="ATM ×"+row.peer.substring(split+1)+" "+new net.minecraft.world.item.ItemStack(item).getHoverName().getString();
                    }
                }
                text(g,label,164,y+2,130,INK);
                text(g,DATE.format(Instant.ofEpochSecond(row.time)),164,y+12,125,MUTED);
                String sum=(row.delta>0?"+":"-")+money(Math.abs(row.delta));
                text(g,sum,399-context.mc().font.width(sum),y+7,105,row.delta>0?TEAL:INK);
            }
        } else if (tab==1) {
            text(g,tr("recipient"),158,54,247,MUTED);
            input(g,recipient,67,247,!confirm && field==0);
            text(g,tr("amount"),158,102,247,MUTED);
            input(g,confirm?money(cents(amount)):amount,115,247,!confirm && field==1);
            if (confirm) button(g,tr("cancel"),158,153,105,25,mx,my,enabled);
            button(g,tr(confirm?"send":"review"),268,153,137,25,mx,my,enabled);
        } else if (tab==2) {
            button(g,tr("allJobs"),309,27,96,19,mx,my,enabled);
            String dailyText=tr("daily")+" +10 Ɛ   "+(left(daily)>0?timer(left(daily)):tr("claim"));
            button(g,dailyText,158,50,247,20,mx,my,enabled && left(daily)==0);
            var career=Career.values()[role];
            long count=counts[role];
            int level=career.level(count);
            button(g,"<",158,76,24,20,mx,my,enabled);
            button(g,">",381,76,24,20,mx,my,enabled);
            text(g,tr(career.name())+"  /  "+tr("level")+" "+level,190,82,188,INK);
            g.fill(158,100,405,103,0xffccdad8);
            g.fill(158,100,158+(level==Career.TOP?247:(int)(count%5)*49),103,TEAL);
            text(g,tr("completed")+" "+count+"   +"+money(career.pay(count)),158,109,247,TEAL);
            text(g,tr(career+"Hint"),158,125,247,MUTED);
            if (career.interactive()) {
                text(g,level==Career.TOP?tr("maxLevel"):tr("nextLevel")+" "+(5-count%5)+"   +0.50 Ɛ",158,140,246,INK);
                text(g,left(job)>0?timer(left(job)):tr("ready"),158,166,103,MUTED);
                button(g,tr("start"),268,158,137,25,mx,my,enabled);
                return;
            }
            text(g,career.question(a,b,count),158,140,240,INK);
            input(g,answer,158,104,left(job)==0);
            button(g,left(job)>0?timer(left(job)):tr("check"),268,158,137,25,mx,my,enabled && left(job)==0);
        } else if (tab==3 || tab==5) {
            for (int i=0;i<2;i++) button(g,tr("card")+" "+(i+1),158+126*i,51,121,20,mx,my,slot==i);
            boolean issued=cards[slot]!=0;
            String number=issued?"EMR  ••••  "+cards[slot]:tr("noCard");
            if (tab==3) {
                g.fill(158,77,405,144,frozen[slot]?MUTED:slot==0?NAVY:0xff493672);
                g.fill(158,77,162,144,slot==0?MINT:0xffffce86);
                text(g,number,171,86,137,WHITE);
                text(g,!issued?"":tr(frozen[slot]?"locked":"active"),314,86,86,MINT);
                text(g,"@"+name,171,104,222,WHITE);
                if (issued) text(g,tr("perPurchase")+" "+money(limits[slot]),171,124,230,WHITE);
                button(g,tr(!issued?"issue":frozen[slot]?"unlock":"freeze"),158,149,120,21,mx,my,enabled);
                if (issued) button(g,tr("changeLimit"),284,149,121,21,mx,my,enabled);
                if (product!=null && !owns(product)) button(g,tr("backToPay"),158,173,247,18,mx,my,enabled);
            } else {
                text(g,tr(product.name()),158,81,247,INK);
                text(g,tr("price")+" "+money(product.price),158,98,247,TEAL);
                text(g,number,158,117,247,INK);
                boolean manage=!issued || frozen[slot] || limits[slot]<product.price;
                if (issued) text(g,frozen[slot]?tr("locked"):tr("perPurchase")+" "+money(limits[slot]),158,133,247,MUTED);
                button(g,tr("cancel"),158,158,100,25,mx,my,enabled);
                button(g,tr(manage?"cards":"pay"),264,158,141,25,mx,my,enabled && !owns(product));
            }
        } else if (tab==4) {
            button(g,tr("flex"),158,51,121,20,mx,my,!term);
            button(g,tr("term"),284,51,121,20,mx,my,term);
            text(g,money(term?principal:savings),158,81,247,TEAL);
            text(g,tr(term?"termHint":"flexHint"),158,97,247,MUTED);
            if (term && (principal>0 || confirm)) {
                long value=principal>0?principal:cents(amount);
                text(g,tr("payout")+" "+money(value+BankRules.interest(value)),158,116,247,INK);
                text(g,principal>0?timer(left(maturity)):tr("amount")+" "+money(value),158,134,247,INK);
            } else input(g,amount,119,247,true);
            if (!term || confirm) button(g,tr(confirm?"cancel":"deposit"),158,158,120,25,mx,my,enabled);
            String action=!term?"withdraw":principal>0?"redeem":confirm?"deposit":"review";
            button(g,tr(action),284,158,121,25,mx,my,enabled && (!term || principal==0 || left(maturity)==0));
        }
    }
    private void drawDirectory(GuiGraphicsExtractor g,int mx,int my) {
        g.fill(6,21,418,214,NAVY);
        text(g,tr("allJobs")+"   /   "+counts.length,18,32,280,MINT);
        button(g,tr("back"),323,27,83,18,mx,my,true);
        for (var career:Career.values()) {
            int i=career.ordinal(),x=16+i%2*200,y=50+i/2*31;
            boolean over=hit(mx,my,x,y,192,28);
            g.fill(x,y,x+192,y+28,over?0xffd2f7e9:WHITE);
            g.fill(x,y,x+3,y+28,i==role?MINT:career.interactive()?0xff4081aa:0xffcd935a);
            text(g,tr(career.name()),x+8,y+4,114,INK);
            text(g,money(career.pay(counts[i])),x+121,y+4,69,TEAL);
            text(g,tr("level")+" "+career.level(counts[i])+"    "+tr("completed")+" "+counts[i],x+8,y+16,180,MUTED);
        }
    }
    private void drawShift(GuiGraphicsExtractor g,int mx,int my) {
        var game=shift.game;
        shift.render(g,mx,my);
        text(g,tr(game.role.name())+"   /   "+tr("level")+" "+game.level,244,30,165,INK);
        text(g,"+"+money(game.role.pay(counts[role])),244,45,162,TEAL);
        text(g,tr(game.role+"Hint"),244,64,166,INK);
        text(g,tr(game.role+"Help"),244,78,166,MUTED);
        if (game.role!=Career.artist && game.role!=Career.sorter) {
            String msg=shift.listening()?tr("listen"):tr("moves")+" "+game.used()+" / "+game.limit;
            text(g,msg,244,113,165,INK);
            g.fill(244,132,405,136,0xffcad9d9);
            g.fill(244,132,244+161*game.used()/game.limit,136,TEAL);
        }
        String msg=game.won()?left(job)>0?timer(left(job)):tr("finished"):shift.failed()?tr("lost"):"";
        if (!status.isEmpty() && !status.equals("wait")) msg=tr(status);
        text(g,msg,244,162,164,shift.failed()?RED:TEAL);
        button(g,tr("back"),244,181,72,23,mx,my,pending==0);
        button(g,tr(game.won()?"submit":"retry"),321,181,86,23,mx,my,pending==0 && (!game.won() || left(job)==0));
    }
    public void icon(GuiGraphicsExtractor g) {
        g.fill(1,1,21,20,NAVY);
        for (int i=0;i<5;i++) g.fill(10-2*i,3+i,12+2*i,4+i,MINT);
        for (int x=5;x<=15;x+=5) g.fill(x,9,x+2,15,WHITE);
        g.fill(3,16,19,18,MINT);
    }
}
