package pixelpc.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import pixelpc.PcSpecs;
import pixelpc.TowerCooling;
import java.util.function.Consumer;

final class TowerBios {
    private static final int INK=0xff0b1220,PANEL=0xff162337,TEXT=0xffeff6ff,MUTED=0xffa1b6ce,
        GREEN=0xff59e6c4,GOLD=0xffffbd55,RED=0xffff726e;
    private static final String[] FANS={"—","Frostik P12","Hush Wings 3","Noctis N12","Lumi Li SL Arc","Cosair Pearl"};
    private final Consumer<String> send;
    private final Font font;
    private final PcSpecs pc;
    TowerCooling.Status status;
    boolean open;
    private int countdown;
    private boolean testing;

    TowerBios(Font font,PcSpecs pc,boolean boot,Consumer<String> send) {
        this.font=font;
        this.pc=pc;
        this.send=send;
        open=boot;
        countdown=boot?60:0;
    }
    private String tr(String key) { return Component.translatable("gui.pixelpc.bios."+key).getString(); }
    void tick() { if (countdown>0 && --countdown==0) open=false; }
    private void close() {
        if (testing) send.accept("stop");
        open=testing=false;
        countdown=0;
    }
    boolean key(int key) {
        if (key==295 || key==261) {
            if (open && countdown==0) close();
            else { open=true; countdown=0; }
            return true;
        }
        if (!open) return false;
        if (key==256 || key==257 || key==335 || key==299) close();
        return true;
    }
    void click(int x,int y) {
        countdown=0;
        if (y>=207 && y<231) {
            if (x>=268 && x<414) close();
            else if (x>=10 && x<152) {
                testing=status.seconds()==0;
                send.accept(testing?"test":"stop");
            }
            return;
        }
        if (x<211 || x>=411) return;
        boolean cpu=y>=81 && y<100;
        if (!cpu && !(y>=142 && y<161)) return;
        if ((cpu?status.model(5):firstCase())!=0) send.accept((cpu?"c":"f")+((x-211)/40*25));
    }
    private int firstCase() {
        for(int i=0;i<5;i++) if(status.model(i)>0) return status.model(i);
        return 0;
    }
    private void label(GuiGraphicsExtractor g,String text,int x,int y,int width,int color) {
        g.text(font,font.plainSubstrByWidth(text,width),x,y,color,false);
    }
    private void button(GuiGraphicsExtractor g,String title,int x,int y,int w,int h,int bg,int fg) {
        g.fill(x,y,x+w,y+h,bg);
        String s=font.plainSubstrByWidth(title,w-4);
        g.text(font,s,x+(w-font.width(s))/2,y+(h-8)/2,fg,false);
    }
    private void sensor(GuiGraphicsExtractor g,int y,String caption,String model,int temp) {
        int color=temp>=85?RED:temp>=70?GOLD:GREEN;
        label(g,caption,17,y,52,MUTED);
        label(g,model,56,y,92,TEXT);
        label(g,temp<0?"—":temp+" °C",151,y,39,color);
        g.fill(17,y+14,186,y+17,0xff314159);
        if(temp>0)g.fill(17,y+14,17+169*temp/100,y+17,color);
    }
    private void fans(GuiGraphicsExtractor g,int y,boolean cpu) {
        int model=cpu?status.model(5):firstCase();
        int setting=cpu?status.cpuSetting():status.caseSetting();
        int duty=cpu?status.cpuDuty():status.caseDuty();
        int count=0,min=9999,max=0;
        for(int i=cpu?5:0;i<(cpu?6:5);i++) {
            int rpm=TowerCooling.rpm(status.model(i),duty);
            if (rpm==0) continue;
            count++;
            min=Math.min(min,rpm);
            max=Math.max(max,rpm);
        }
        label(g,cpu?tr("cpu"):tr("case"),212,y,128,TEXT);
        label(g,count==0?"—":duty+"%",374,y,38,GREEN);
        if (model==0) {
            label(g,tr("missing"),212,y+17,193,GOLD);
            return;
        }
        String speed=(min==max?"":min+"–")+max+" RPM";
        label(g,cpu?FANS[model]:count+" × 120 mm",212,y+14,99,MUTED);
        label(g,speed,310,y+14,99,MUTED);
        for(int i=0;i<5;i++) {
            boolean chosen=setting==i*25;
            button(g,i==0?"AUTO":i*25+"%",211+i*40,y+28,38,19,
                chosen?GREEN:0xff273b55,chosen?INK:TEXT);
        }
    }
    void draw(GuiGraphicsExtractor g) {
        g.fill(0,0,424,240,INK);
        g.fill(10,10,13,24,GREEN);
        label(g,"MINE-OS  /  BIOS",20,13,135,TEXT);
        label(g,pc.system().name()+"  ·  "+pc.storage(),157,13,179,MUTED);
        boolean hot=status.peak()>=TowerCooling.THROTTLE;
        label(g,hot?tr("hot"):"POST  OK",337,13,80,hot?RED:GREEN);
        g.fill(10,32,194,173,PANEL);
        g.fill(202,32,414,173,PANEL);
        label(g,tr("sensors"),17,40,165,GREEN);
        sensor(g,60,"CPU",pc.processor(),status.cpu());
        sensor(g,88,"GPU",pc.graphics(),status.gpu());
        sensor(g,116,"RAM",pc.ram()+" GB",status.ram());
        sensor(g,144,"DISK",pc.storage(),pc.disk()==null?-1:status.disk());
        fans(g,53,true);
        g.fill(212,107,405,108,0xff314159);
        fans(g,114,false);
        label(g,hot?tr("alert"):tr("limits"),11,182,405,hot?RED:MUTED);
        label(g,countdown>0?tr("hold"):tr("saved"),11,194,405,MUTED);
        boolean running=status.seconds()>0;
        button(g,running?tr("stop")+" "+status.seconds()+"s":tr("test"),10,207,142,24,
            running?RED:0xff33445b,running?INK:TEXT);
        label(g,"F6 / DEL",181,215,80,MUTED);
        button(g,tr("boot")+(countdown>0?"  "+Math.ceilDiv(countdown,20):"  [Enter]"),268,207,146,24,GREEN,INK);
    }
}
