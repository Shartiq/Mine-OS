package pixelpc.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import pixelpc.PcSpecs;
import pixelpc.TowerCooling;
import java.util.function.Consumer;

final class TowerBios {
    private static final int INK=0xff101216,PANEL=0xff1c1f24,TEXT=0xffeceef0,MUTED=0xffa6adb6,
        LINE=0xff383c42,GREEN=0xff76d5ab,GOLD=0xffff9c44,RED=0xffff8171,BLUE=0xff81bded;
    private final int[] cpuHistory=new int[60],gpuHistory=new int[60];
    private int samples,hoverX,hoverY;
    private int selected=-1;
    void update(TowerCooling.Status next) {
        status=next;
        cpuHistory[samples%60]=next.cpu();
        gpuHistory[samples%60]=next.gpu();
        samples++;
    }
    private static final String[] FANS={"—","Frostik P12","Hush Wings 3","Noctis N12","Lumi Li SL Arc","Cosair Pearl"};
    private final Consumer<String> send;
    private final Font font;
    private final PcSpecs pc;
    TowerCooling.Status status;
    boolean open;
    private final int board;
    private int countdown,fade;
    private boolean editor;
    private boolean testing;

    TowerBios(Font font,PcSpecs pc,boolean boot,int board,Consumer<String> send) {
        this.font=font;
        this.pc=pc;
        this.send=send;
        open=boot;
        this.board=board;
        countdown=boot?80:0;
    }
    private String tr(String key) { return Component.translatable("gui.pixelpc.bios."+key).getString(); }
    void tick() {
        if (countdown>0 && --countdown==0) open=false;
        if (fade>0) fade--;
    }
    private void close() {
        if (testing) send.accept("stop");
        open=testing=false;
        countdown=0;
    }
    boolean key(int key) {
        if (key==295 || key==261) {
            if (open && countdown==0) close();
            else { open=true; countdown=0; fade=4; }
            return true;
        }
        if (!open) return false;
        if (countdown>0) { if (key==257 || key==256) close(); return true; }
        if (key>=262 && key<=265) {
            countdown=0;
            if (key==264 || key==265) selected=selected==0?1:0;
            else {
                if (selected<0) selected=0;
                boolean cpu=selected==0;
                int current=cpu?status.cpuSetting():status.caseSetting();
                if ((cpu?status.model(5):firstCase())!=0)
                    send.accept((cpu?"c":"f")+Math.clamp(current+(key==262?25:-25),0,100));
            }
            return true;
        }
        if (key==256 || key==257 || key==335 || key==299) close();
        return true;
    }
    void click(int x,int y) {
        if (countdown>0) return;
        if (y>=213 && y<234 && x>=153 && x<263) {
            editor=!editor;
            return;
        }
        if (editor && y<213) {
            if (y>=33 && y<158) {
                int group=x<212?0:1, local=x-group*212;
                int row=(y-33)/32;
                if (y<33+row*32+22 && ((local>=130 && local<156)||(local>=174 && local<200))) {
                    int index=row==3?6+group:3*group+row;
                    send.accept("p"+index+(local<156?"-":"+"));
                }
            }
            if (x>=12 && x<132 && y>=176 && y<197) send.accept("reset");
            return;
        }
        if (y>=213 && y<234) {
            if (x>=268 && x<414) close();
            else if (x>=10 && x<149) {
                testing=status.seconds()==0;
                send.accept(testing?"test":"stop");
            }
            return;
        }
        if (x<211 || x>=411) return;
        boolean cpu=y>=81 && y<100;
        if (!cpu && !(y>=142 && y<161)) return;
        selected=cpu?0:1;
        if ((cpu?status.model(5):firstCase())!=0) send.accept((cpu?"c":"f")+((x-211)/40*25));
    }
    private int firstCase() {
        for(int i=0;i<5;i++) if(status.model(i)>0) return status.model(i);
        return 0;
    }
    private void text(GuiGraphicsExtractor g,String value,int x,int y,int width,float size,int color,boolean bold,int align) {
        var line=Component.literal(value).withStyle(style->style.withFont(bold?AssemblyScreen.HEAVY:AssemblyScreen.FACE));
        int length=font.width(line);
        float factor=Math.min(size,(float)width/Math.max(1,length));
        g.pose().pushMatrix();
        g.pose().translate(x+align*(width-length*factor)/2,y).scale(factor,factor);
        g.text(font,line,0,0,color,false);
        g.pose().popMatrix();
    }
    private void button(GuiGraphicsExtractor g,String title,int x,int y,int w,int h,int accent) {
        boolean hover=hoverX>=x && hoverX<x+w && hoverY>=y && hoverY<y+h;
        int edge=hover?TEXT:accent==0?LINE:accent;
        g.fill(x,y,x+w,y+h,edge);
        g.fill(x+1,y+1,x+w-1,y+h-1,accent!=0?accent:hover?LINE:INK);
        text(g,title,x+3,y+(h-8)/2,w-6,.77f,accent==0?TEXT:INK,true,1);
    }
    private void sensor(GuiGraphicsExtractor g,int y,String name,String model,int temp) {
        int c=temp>=TowerCooling.THROTTLE?RED:temp>=70?GOLD:TEXT;
        text(g,name,14,y,32,.74f,MUTED,true,0);
        text(g,model,47,y,98,.8f,TEXT,true,0);
        text(g,temp<0?"—":temp+" °C",146,y,44,.86f,c,true,2);
        for(int i=0;i<25;i++) {
            int x=15+i*7;
            g.fill(x,y+14,x+6,y+17,i*4<temp?(i>=21?RED:GOLD):LINE);
        }
    }
    private void graph(GuiGraphicsExtractor g,int[] history,int color) {
        int prev=0;
        for (int i=0;i<Math.min(60,samples);i++) {
            int x=190-i*3,y=199-history[(samples-1-i)%60]*29/100;
            if (i>0) {
                g.fill(x+1,Math.min(prev,y),x+2,Math.max(prev,y)+1,color);
                g.fill(x+2,prev,x+3,prev+1,color);
            }
            g.fill(x,y,x+2,y+1,color);
            prev=y;
        }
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
        boolean focus=selected==(cpu?0:1);
        if(focus) g.fill(204,y-2,206,y+47,GOLD);
        text(g,cpu?tr("cpu"):tr("case"),211,y,151,.91f,focus?GOLD:TEXT,true,0);
        text(g,count==0?"—":duty+"%",365,y,44,.95f,GOLD,true,2);
        if (model==0) {
            text(g,tr("missing"),211,y+18,193,.8f,MUTED,false,0);
            return;
        }
        String speed=(min==max?"":min+"–")+max+" RPM";
        text(g,cpu?FANS[model]:count+" × 120 mm",211,y+14,100,.74f,MUTED,false,0);
        text(g,speed,312,y+14,97,.74f,TEXT,false,2);
        for(int i=0;i<5;i++)
            button(g,i==0?"AUTO":i*25+"%",211+i*40,y+28,38,19,setting==i*25?GOLD:0);
    }
    private void post(GuiGraphicsExtractor g) {
        g.fill(0,0,424,240,0xff000000);
        if (countdown>60) return;
        int accent=switch(board) { case 1 -> GREEN; case 2 -> BLUE; default -> GOLD; };
        // Crossed orbital paths and a central die, drawn at monitor resolution.
        for (int i=-27;i<=27;i++) {
            int dy=(int)Math.round(10*Math.sqrt(1-i*i/729.0));
            for (int sign:new int[]{-1,1}) {
                int y=87+i/2+sign*dy;
                g.fill(211+i,y,213+i,y+2,accent);
                g.fill(211-i,y,213-i,y+2,TEXT);
            }
        }
        g.fill(207,83,217,93,accent);
        g.fill(230,71,235,76,accent);
        String model=switch(board) { case 1 -> "MINI"; case 2 -> "PLUS"; case 3 -> "PRO"; default -> ""; };
        text(g,"O R B I T",112,114,200,1.8f,TEXT,true,1);
        text(g,model,112,138,200,.92f,accent,true,1);
        if (countdown<=44) text(g,tr("hold"),12,215,400,.85f,MUTED,false,1);
        int darkness=Math.max(countdown-55,5-countdown);
        if (darkness>0) g.fill(0,0,424,240,(darkness*51)<<24);
    }
    void draw(GuiGraphicsExtractor g,int mx,int my) {
        if (countdown>0) { post(g); return; }
        hoverX=mx;
        hoverY=my;
        boolean hot=status.peak()>=TowerCooling.THROTTLE;
        boolean running=status.seconds()>0;
        g.fill(0,0,424,240,INK);
        g.fill(0,0,424,25,PANEL);
        g.fill(0,24,424,25,LINE);
        g.fill(9,10,12,18,GOLD);
        g.fill(14,5,17,18,GOLD);
        g.fill(19,8,22,18,GOLD);
        text(g,"Mine-OS  UEFI BIOS",29,7,116,1f,TEXT,true,0);
        g.fill(150,6,151,18,LINE);
        text(g,pc.system().name()+"  /  "+pc.storage(),159,8,158,.76f,MUTED,false,0);
        int flag=hot?RED:GREEN;
        text(g,hot?tr("hot"):"POST OK",325,8,77,.79f,flag,true,2);
        g.fill(408,10,413,15,flag);
        g.fill(7,30,197,161,PANEL);
        g.fill(203,30,417,161,PANEL);
        text(g,"01   "+tr("sensors"),14,35,174,.74f,GOLD,true,0);
        text(g,"02   "+tr("fans"),211,35,192,.74f,GOLD,true,0);
        g.fill(7,47,197,48,LINE);
        g.fill(203,47,417,48,LINE);
        sensor(g,55,"CPU",pc.processor(),status.cpu());
        sensor(g,82,"GPU",pc.graphics(),status.gpu());
        sensor(g,109,"RAM",pc.ram()+" GB",status.ram());
        sensor(g,136,"DISK",pc.storage(),pc.disk()==null?-1:status.disk());
        fans(g,53,true);
        g.fill(211,106,409,107,LINE);
        fans(g,114,false);
        g.fill(7,166,197,203,PANEL);
        for(int y=170;y<=200;y+=10) g.fill(13,y,191,y+1,LINE);
        for(int x=13;x<=191;x+=15) g.fill(x,170,x+1,201,LINE);
        graph(g,gpuHistory,BLUE);
        graph(g,cpuHistory,GOLD);
        text(g,"CPU",211,168,26,.75f,GOLD,true,0);
        text(g,"GPU",240,168,26,.75f,BLUE,true,0);
        text(g,"60 s   /   °C",270,168,139,.7f,MUTED,false,2);
        text(g,hot?tr("alert"):tr("limits"),211,180,198,.7f,hot?RED:TEXT,false,0);
        text(g,status.missingPaste()?tr("noPaste"):tr("pasteWear")+"  "+status.pasteWear()+"%",211,193,198,.8f,
            status.missingPaste()?RED:status.pasteWear()>=TowerCooling.SERVICE_DUE?GOLD:MUTED,false,0);
        g.fill(0,207,424,240,PANEL);
        g.fill(0,207,424,208,LINE);
        button(g,running?tr("stop")+"  "+status.seconds()+" s":tr("test"),10,213,139,21,running?RED:0);
        button(g,editor?tr("monitor"):tr("tuning"),153,213,110,21,0);
        if (editor) {
            g.fill(0,0,424,207,INK);
            for (int group=0;group<2;group++) {
                int x=group*212;
                text(g,group==0?tr("cpu"):tr("case"),x+12,12,188,1f,GOLD,true,0);
                for (int row=0;row<4;row++) {
                    int y=33+row*32;
                    int i=row==3?6+group:group*3+row;
                    String label=row==3?(group==0?"CPU OC":"GPU OC"):new String[]{"40 °C","60 °C","75 °C"}[row];
                    g.fill(x+8,y,x+204,y+22,PANEL);
                    text(g,label,x+13,y+7,58,.8f,TEXT,true,0);
                    text(g,(row==3?"+":"")+status.tuning()[i]+"%",x+71,y+7,52,.8f,GOLD,true,2);
                    button(g,"−",x+130,y,26,22,0);
                    button(g,"+",x+174,y,26,22,0);
                }
            }
            button(g,tr("defaults"),12,176,120,21,0);
            text(g,tr("curveHint"),144,182,267,.72f,MUTED,false,0);
        }
        button(g,tr("boot")+"   [Enter]",268,213,146,21,GOLD);
        if (fade>0) g.fill(0,0,424,240,(fade*60)<<24);
    }
}
