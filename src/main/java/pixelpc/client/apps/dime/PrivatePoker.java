package pixelpc.client.apps.dime;

import java.util.Locale;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import static pixelpc.client.apps.dime.DimeMoney.format;

final class PrivatePoker {
    private static final int PANEL=0xff202a3e,WHITE=0xfff5f8ff,SUB=0xffbcc9df,GOLD=0xffffcf76,
        GREEN=0xff60eec5,BLUE=0xff684ec6;
    private final DimeSite ui;
    private final Consumer<String> send;
    private final PokerTable table;
    private String state="",code="",input="",revision="",error="ok";
    private int buy=10,mask,unit,poll,lock;
    private long wallet;
    private String[] names={};
    boolean online;
    private int copied;
    PrivatePoker(DimeSite ui,Consumer<String> send) {
        this.ui=ui;
        this.send=send;
        table=new PokerTable(ui,command->{
            String op=command.substring(command.lastIndexOf(' ')+1);
            if (op.equals("sync")) send.accept("m sync");
            else action(op.equals("deal")?"back":op);
        });
    }
    void reset() {
        online=false;
        input=state="";
        table.reset();
        lock=poll=0;
    }
    boolean finished() { return state.equals("end"); }
    boolean playing() { return state.equals("play") || state.equals("end"); }
    private boolean home() { return state.equals("home"); }
    boolean inputActive() { return online && home(); }
    void type(String text) {
        String next=text.strip().toUpperCase(Locale.ROOT);
        if (next.matches("[A-F0-9]{10}")) input=next;
        else if (next.matches("[A-F0-9]+") && input.length()+next.length()<=10) input+=next;
    }
    void backspace() { if (!input.isEmpty()) input=input.substring(0,input.length()-1); }
    private void request(String value) {
        if (lock>0) return;
        lock=40;
        poll=12;
        send.accept("m "+value);
    }
    private void action(String op) { request(revision+" "+op); }
    void toggle() {
        if (online && !home()) return;
        online=!online;
        if (online) { state=""; poll=lock=0; }
    }
    float tick(boolean visible,boolean animations) {
        if (!visible || !online) { poll=0; return 0; }
        if (copied>0) copied--;
        if (lock>0) lock--;
        if (--poll<=0) {
            poll=playing()?8:24;
            send.accept("m sync");
        }
        return playing()?table.tick(true,animations):0;
    }
    void receive(String packet,boolean animations) {
        String[] fields=packet.split(" ",11);
        lock=0;
        if (fields.length<10) { error="unavailable"; return; }
        try {
            String next=fields[1];
            revision=fields[2];
            code=fields[3];
            unit=Integer.parseInt(fields[4]);
            wallet=Long.parseLong(fields[5]);
            int seconds=Integer.parseInt(fields[6]);
            if (!next.equals(state) || !fields[7].equals("ok") || !home()) error=fields[7];
            state=next;
            mask=Integer.parseInt(fields[8]);
            names=fields[9].split(",");
            if (playing() && fields.length==11) {
                table.network(names,unit,seconds,wallet);
                table.receive(fields[10],animations);
            } else table.reset();
        } catch (IllegalArgumentException ex) { error="unavailable"; }
    }
    void enter() {
        if (inputActive() && input.length()==10) request("join "+input);
    }
    String header() {
        if (!online) return ui.tr("pRooms");
        if (home()) return ui.tr("pTraining");
        return copied>0?ui.tr("pCopied"):code;
    }
    String copyCode() {
        if (!online || home() || code.length()!=10) return "";
        copied=35;
        return code;
    }
    void click(int x,int y,int left) {
        if (playing()) { table.click(x,y,left); return; }
        if (lock>0 || state.isEmpty()) return;
        if (home()) {
            if (y>=93 && y<114) {
                if (x>=303) request("new "+buy);
                else if (x<left+195) buy=switch((x-left)/65) { case 0->10; case 1->100; default->1000; };
            }
            if (y>=144 && y<166 && x>=303) enter();
        } else if (y>=181 && y<211) {
            if (x>=315) action("leave");
            else if (x<306 && count()>1) action((mask&1)==0?"ready":"cancel");
        }
    }
    private int count() {
        int n=0;
        for (String name:names) if (!name.equals("-")) n++;
        return n;
    }
    void draw(GuiGraphicsExtractor g,int x) {
        if (playing()) { table.draw(g,x,true); return; }
        int w=412-x;
        ui.box(g,x,49,w,20,PANEL);
        ui.text(g,ui.tr("pRooms")+"   ·   2–4",x+6,55,150,WHITE);
        ui.text(g,format(wallet),x+160,55,w-166,GOLD);
        if (state.isEmpty()) { ui.text(g,ui.tr(error.equals("ok")?"loading":error),x+8,92,270,SUB); return; }
        if (home()) {
            ui.text(g,ui.tr("pEntry"),x+3,77,w-6,WHITE);
            int i=0;
            for (int price:new int[]{10,100,1000}) {
                ui.button(g,x+i++*65,93,62,21,price+" Ɛ",price==buy?BLUE:PANEL,WHITE);
            }
            ui.button(g,303,93,109,21,ui.tr("pCreate"),BLUE,WHITE);
            ui.text(g,ui.tr("pCode"),x+3,128,w-6,SUB);
            ui.box(g,x,144,297-x,22,PANEL);
            ui.text(g,input+"_",x+8,151,284-x,GREEN);
            ui.button(g,303,144,109,22,ui.tr("pJoin"),input.length()==10?BLUE:PANEL,WHITE);
            ui.text(g,ui.tr("pPrivate"),x+3,178,w-5,SUB);
            if (!error.equals("ok")) ui.text(g,ui.tr(error),x+3,198,w-4,GOLD);
            return;
        }
        ui.text(g,ui.tr("pCopyCode")+"  "+code,x+3,76,w-6,GREEN);
        for (int i=0;i<names.length;i++) {
            int a=x+(i%2)*(w/2),b=90+i/2*22;
            ui.box(g,a,b,w/2-3,19,PANEL);
            boolean ready=(mask&(1<<i))!=0;
            ui.text(g,(ready?"+ ":"  ")+names[i],a+4,b+5,w/2-12,ready?GREEN:WHITE);
        }
        ui.text(g,ui.tr("pUnit")+" "+format(unit)+"   ·   1000 = "+format(1000L*unit),x+2,138,w-5,GOLD);
        ui.text(g,ui.tr("pAuto"),x+2,151,w-4,SUB);
        ui.text(g,ui.tr(!error.equals("ok")?error:count()<2?"pInvite":"pStart"),x+2,165,w-4,WHITE);
        ui.button(g,x,181,306-x,30,(mask&1)!=0?ui.tr("pCancel"):ui.tr("pReady")+" "+format(1000L*unit),
            count()>1?BLUE:PANEL,WHITE);
        ui.button(g,315,181,97,30,ui.tr("pLeave"),PANEL,WHITE);
    }
}
