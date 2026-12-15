package pixelpc.client.apps.steamine;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import pixelpc.steamine.Wire;
import static pixelpc.client.apps.steamine.Ui.*;

final class FundingDialog {
    private static final Box CANCEL=new Box(99,158,204,176), OK=new Box(211,158,325,176);
    private static final long[] PRESET={1000,10000,50000,150000};
    private final App app;
    private long bank,revision=-1;
    private String input="",message="";
    private boolean confirm,waiting;
    private int timeout;

    FundingDialog(App app) { this.app=app; }
    void request(long value) {
        waiting=true;
        timeout=200;
        app.send("fund",Wire.msg().put("amount",value).put("revision",revision));
    }
    void receive(Wire.Msg m) {
        waiting=confirm=false;
        bank=m.big("bank",0);
        revision=m.big("revision",-1);
        message=m.get("status");
        if (message.equals("funded")) input="";
    }
    void fail(String code) { waiting=confirm=false; message=code; revision=-1; }
    void tick() { if (waiting && --timeout==0) fail("io"); }
    static long parse(String s) {
        if (!s.matches("[0-9]{1,8}([.,][0-9]{0,2})?")) return 0;
        return new java.math.BigDecimal(s.replace(',','.')).movePointRight(2).longValueExact();
    }
    void type(String s) {
        if (waiting || confirm) return;
        String next=input+s;
        if (next.matches("[0-9]{1,8}([.,][0-9]{0,2})?")) {
            input=next;
            message="";
        }
    }
    private void submit() {
        if (waiting) return;
        if (revision<0) { request(0); return; }
        long value=parse(input);
        if (value==0) message="invalidSum";
        else if (value>bank) message="bankLow";
        else if (!confirm) { message=""; confirm=true; }
        else request(value);
    }
    private void cancel() {
        if (confirm && !waiting) confirm=false;
        else app.funding=null;
    }
    void key(int key) {
        if (key==256) cancel();
        else if (key==257 || key==335) submit();
        else if (!waiting && !confirm && key==259 && !input.isEmpty()) {
            input=input.substring(0,input.length()-1);
            message="";
        }
    }
    void click(double x,double y) {
        if (CANCEL.contains(x,y)) { cancel(); return; }
        if (waiting) return;
        if (OK.contains(x,y)) { submit(); return; }
        if (!confirm && y>=115 && y<131 && x>=99 && x<323) {
            input=Long.toString(PRESET[(int)(x-99)/56]/100);
            message="";
        }
    }
    void draw(GuiGraphicsExtractor g,int mx,int my,long credit) {
        g.fill(5,21,419,215,0xb000070e);
        g.fill(88,44,336,186,0xff1b2c40);
        g.fill(88,44,336,46,0xff66c0f4);
        text(g,label("fundTitle"),99,52,LIGHT,225);
        long value=parse(input);
        text(g,"MineBank",99,68,TEXT,90);
        right(g,revision<0?"...":money(bank-(confirm?value:0)),323,68,WHITE);
        text(g,"Steamine",99,81,TEXT,90);
        right(g,money(credit+(confirm?value:0)),323,81,LIGHT);
        g.fill(99,95,325,112,0xff101c29);
        text(g,confirm?label("fundDebit"):label("fundAmount"),104,99,MUTED,110);
        right(g,confirm?money(value):input+"_",320,99,WHITE);
        if (!confirm) for (int i=0;i<4;i++) {
            var b=new Box(99+56*i,115,152+56*i,131);
            g.fill(b.left(),115,b.right(),131,b.contains(mx,my)?0xff477da6:0xff2c4d69);
            centered(g,Long.toString(PRESET[i]/100),b,WHITE);
        }
        String hint=waiting?"...":confirm?label("fundAfter"):message.isEmpty()?label("fundHint"):label(message);
        text(g,hint,99,139,message.isEmpty() || message.equals("funded")?LIGHT:RED,225);
        blueButton(g,CANCEL,label("cancel"),CANCEL.contains(mx,my));
        greenButton(g,OK,waiting?"...":label(confirm?"fundConfirm":"fundAdd"),OK.contains(mx,my));
    }
}
