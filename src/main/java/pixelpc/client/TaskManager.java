package pixelpc.client;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import pixelpc.PcSpecs;

/** Resource estimates for the virtual workstation. A sample covers five game ticks. */
final class TaskManager {
    private static final int WHITE=0xfff1f6ff, SUB=0xffb0c3df, PANEL=0xff223450, PAGE=5;
    private static final int[] COLORS={0xff62d8ff,0xffcca0ff,0xff62e7b3};
    private static final String[] NAMES={"CPU","GPU","RAM"};
    private final AppSession session;
    private final PcSpecs pc;
    private final Font font;
    private final int[][] history=new int[3][55];
    private final int[] total=new int[3];
    private int offset,clock;
    private DesktopApp selected,confirm;
    private boolean copying;
    private pixelpc.TowerCooling.Status sensors;
    void sensors(pixelpc.TowerCooling.Status data) {
        sensors=data;
        session.cpuBoost=data.tuning()[6];
        session.gpuBoost=data.tuning()[7];
        session.throttled=data.peak()>=pixelpc.TowerCooling.THROTTLE;
    }
    pixelpc.TowerCooling.Load components() {
        return new pixelpc.TowerCooling.Load(total[0],total[1],total[2],copying?95:session.loading()!=null?70:3);
    }
    boolean open;

    TaskManager(AppSession session,PcSpecs pc,Font font) {
        this.session=session;
        this.pc=pc;
        this.font=font;
    }
    private String tr(String id) { return Component.translatable("gui.pixelpc.fs."+id).getString(); }
    private int size() { return session.tabs.size(); }
    private DesktopApp at(int i) { return session.tabs.at(i); }
    private int index() {
        for (int i=0;i<size();i++) if (at(i)==selected) return i;
        return -1;
    }
    private void select(int i) {
        confirm=null;
        selected=size()==0?null:at(Math.clamp(i,0,size()-1));
        int n=index();
        if (n>=0) offset=Math.clamp(offset,Math.max(0,n-PAGE+1),n);
    }
    void show() {
        open=true;
        selected=session.tabs.selected;
        select(Math.max(0,index()));
        sample(false);
    }
    private int cost(DesktopApp app,boolean graphics) {
        int ram=session.demand(app);
        boolean active=app==session.tabs.selected, visible=session.windows.contains(app);
        int units=session.game(app)?(graphics?60:40):4+ram*(graphics?3:4);
        if (!active) units=visible?units/2:graphics?0:Math.max(1,units/7);
        if (copying && app instanceof pixelpc.client.apps.files.App && !graphics) units+=18;
        int speed=graphics?switch(pc.gpu()) {case 16->220;case 8->150;case 4->100;default->pc.retro()?40:65;}
            :switch(pc.cpu()) {case 3->205;case 2->150;case 1->100;default->pc.retro()?45:70;};
        return Math.min(100,Math.ceilDiv(units*100,speed));
    }
    void tick(boolean copying) {
        this.copying=copying;
        if (++clock%5==0) sample(true);
        if (open && selected!=null && !session.tabs.contains(selected)) select(0);
    }
    int percent(int kind) { return total[kind]; }
    private void sample(boolean record) {
        int cpu=3,gpu=2;
        for (int i=0;i<size();i++) { cpu+=cost(at(i),false); gpu+=cost(at(i),true); }
        if (session.loading()!=null) {
            var load=pc.launch(session.game(session.loading()),session.memory(),session.demand(session.loading()));
            cpu+=load.cpu()*2+load.swap();
            gpu+=load.gpu()*2;
        }
        total[0]=Math.min(100,cpu);
        total[1]=Math.min(100,gpu);
        total[2]=Math.min(100,session.memory()*100/pc.ram());
        offset=Math.min(offset,Math.max(0,size()-PAGE));
        if (record) for (int i=0;i<3;i++) {
            System.arraycopy(history[i],1,history[i],0,54);
            history[i][54]=total[i];
        }
    }
    private void switchTo() {
        if (selected!=null && session.tabs.contains(selected)) {
            session.open(selected);
            open=false;
        }
    }
    private void end() {
        if (selected==null || !session.tabs.contains(selected)) return;
        if (confirm!=selected) { confirm=selected; return; }
        int i=index();
        session.close(selected);
        select(i);
        sample(false);
    }
    void key(int key) {
        switch (key) {
            case 256 -> { if (confirm!=null) confirm=null; else open=false; }
            case 264,265 -> select(index()+(key==264?1:-1));
            case 257,335 -> { if (confirm!=null) end(); else switchTo(); }
            case 261 -> end();
        }
    }
    void scroll(double delta) {
        offset=Math.clamp(offset-(int)Math.signum(delta),0,Math.max(0,size()-PAGE));
        if (size()>0) select(Math.clamp(index(),offset,offset+PAGE-1));
    }
    int rgb;
    int lightClick(int x,int y) {
        if (sensors==null || y<9 || y>=29 || x<248 || x>=378) return -1;
        if (x<292) return rgb/6*6+(rgb+1)%6;
        if (x<334) return rgb/24*24+(rgb+6)%24;
        return (rgb+24)%72;
    }
    void click(int x,int y) {
        if (x<20 || x>=404 || y<9 || y>=213 || y<29 && x>=380) { open=false; return; }
        if (y>=101 && y<181 && offset+(y-101)/16<size()) select(offset+(y-101)/16);
        else if (y>=187 && y<207) {
            if (x>=302 && x<397) end();
            else if (x>=208 && x<298) switchTo();
            else if (x>=147 && x<203) scroll(x<175?1:-1);
        }
    }
    private void label(GuiGraphicsExtractor g,String s,int x,int y,int width,int color) {
        g.text(font,font.plainSubstrByWidth(s,width),x,y,color,false);
    }
    private void button(GuiGraphicsExtractor g,int x,int w,String s,int color,int mx,int my) {
        g.fill(x,187,x+w,207,mx>=x && mx<x+w && my>=187 && my<207?0xff5177ac:color);
        label(g,s,x+6,193,w-9,WHITE);
    }
    void draw(GuiGraphicsExtractor g,int mx,int my) {
        g.fill(0,0,424,220,0x99030918);
        g.fill(20,9,404,213,0xff111d32);
        g.fill(20,9,404,29,PANEL);
        label(g,tr("tasks"),28,15,148,WHITE);
        if (sensors==null) label(g,pc.processor()+"  /  "+pc.graphics(),178,15,198,SUB);
        else {
            label(g,"F6  "+sensors.peak()+" °C",169,15,74,session.throttled?0xffff746a:SUB);
            for (int i=0;i<3;i++) {
                int x=248+43*i;
                g.fill(x,11,x+41,27,0xff122139);
                String value=i==0?"RGB":i==1?(rgb/6%4*100/3)+"%":new String[]{"FIX","PULSE","WAVE"}[rgb/24];
                label(g,value,x+4,15,37,i==0?AssemblyRenderer.ledColor(rgb%6+18,0):WHITE);
            }
        }
        label(g,"×",387,15,12,WHITE);
        for (int i=0;i<3;i++) {
            int x=28+i*124;
            g.fill(x,34,x+120,82,PANEL);
            label(g,NAMES[i],x+5,39,28,COLORS[i]);
            if (sensors!=null) {
                int t=i==0?sensors.cpu():i==1?sensors.gpu():sensors.ram();
                label(g,t+"°",x+33,39,30,t>=85?0xffff746a:SUB);
            }
            String value=i==2?session.memory()+"/"+pc.ram()+" GB":total[i]+"%";
            label(g,value,x+115-font.width(value),39,85,i==2 && session.memory()>pc.ram()?0xffff9589:WHITE);
            for (int j=0;j<55;j++) {
                int h=1+history[i][j]/4,l=x+5+j*2;
                g.fill(l,78-h,l+2,78,(COLORS[i]&0xffffff)|0x44000000);
                g.fill(l,78-h,l+2,79-h,COLORS[i]);
            }
        }
        label(g,tr("process")+"  ("+size()+")",32,88,180,SUB);
        for (int i=0;i<3;i++) label(g,NAMES[i],223+58*i,88,51,SUB);
        if (size()==0) label(g,tr("taskIdle"),37,129,300,SUB);
        for (int i=offset;i<Math.min(size(),offset+PAGE);i++) {
            int y=101+(i-offset)*16;
            var app=at(i);
            g.fill(28,y,396,y+15,app==selected?0xff345594:my>=y && my<y+15?PANEL:0xff192841);
            g.fill(29,y+3,32,y+12,app==session.tabs.selected?COLORS[2]:session.windows.contains(app)?COLORS[0]:0xff75839d);
            label(g,app.windowTitle(),37,y+4,178,WHITE);
            label(g,cost(app,false)+"%",223,y+4,54,COLORS[0]);
            label(g,cost(app,true)+"%",281,y+4,54,COLORS[1]);
            label(g,session.demand(app)+" GB",339,y+4,54,COLORS[2]);
        }
        label(g,session.loading()!=null?tr("taskLoad")+" "+session.progress()+"%":"OS   "+pc.system().memory+" GB",31,193,112,SUB);
        if (size()>PAGE) { button(g,147,26,"▲",PANEL,mx,my); button(g,176,26,"▼",PANEL,mx,my); }
        button(g,208,90,tr("switchTask"),0xff226b69,mx,my);
        button(g,302,95,tr(confirm!=null?"endSure":"endTask"),confirm!=null?0xffcf3759:0xff843750,mx,my);
    }
}
