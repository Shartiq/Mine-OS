package pixelpc.client;

import java.util.*;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.Items;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3f;
import pixelpc.*;
import pixelpc.mixin.AssemblyGuiAccess;

class AssemblyScreen extends Screen {
    private static final int W=492,H=280,BG=0xff101216,CARD=0xff1c1f24,INK=0xffeceef0,
        DIM=0xffa6adb6,AMBER=0xffff9c44,LINE=0xff383c42,RED=0xffff917e;
    private static final int LEFT=146,TOP=30,VW=W-LEFT,VH=195,ROW=37,FIRST=75;
    static final net.minecraft.network.chat.FontDescription FACE=
        new net.minecraft.network.chat.FontDescription.Resource(Identifier.fromNamespaceAndPath("pixelpc","workshop"));
    static final net.minecraft.network.chat.FontDescription HEAVY=
        new net.minecraft.network.chat.FontDescription.Resource(Identifier.fromNamespaceAndPath("pixelpc","workshop_bold"));
    private long opened;
    private float approach;
    private final BlockPos pos;
    private UUID revision;
    protected Rig rig;
    private record Row(int slot,ItemStack stack) {}
    private final List<Row> rows=new ArrayList<>();
    private Row dragged,selected;
    private static final String[] TOOL_NAMES={"hand","driver","electric","brush","pasteTool","light"};
    private final ItemStack brushItem=new ItemStack(Items.BRUSH);
    private boolean lamp,quick,autoWire,brushing,inspect,electric;
    private int toolTicks,jobTicks,panelTicks;
    private String toolTip="";
    private int lastPoint=-1,lastPhase,snapSocket=-1,snapMode;
    private long movement,snapTime,panelStart;
    private SimpleSoundInstance effect;
    private void stopEffect() {
        if (effect!=null) minecraft.getSoundManager().stop(effect);
        effect=null;
    }
    private void sound(SoundEvent event,float pitch) {
        stopEffect();
        effect=SimpleSoundInstance.forUI(event,pitch,.28f);
        minecraft.getSoundManager().play(effect);
    }
    @Override public void removed() {
        stopEffect();
        super.removed();
    }
    private boolean fansOnly,disks,wiring,rear;
    private int plug=-1;
    private boolean wrongPort,leadHeld;
    private int chosen=-1;
    private String category;
    private static String ui(String name) { return tr("workshop."+name); }
    private int offset,ticks,waiting;
    private boolean rotate,installed,showBuild;
    private float yaw=-1.29f,pitch=.24f,zoom=1;
    private String notice="";
    private static final int VISIBLE=3;
    AssemblyScreen(Assembly.View view) {
        super(Component.literal("PC Assembly"));
        pos=view.pos();
        receive(view);
    }
    static ItemStack item(String id) {
        return new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath("pixelpc",id)));
    }
    void receive(Assembly.View view) {
        if (!pos.equals(view.pos())) return;
        boolean cleaned=brushing && view.status().isEmpty();
        if (job!=null) endJob();
        panelTicks=0;
        revision=view.revision();
        rig=Rig.load(view.contents());
        plug=-1;
        wrongPort=leadHeld=false;
        if (!rig.canFinish()) wiring=false;
        if (view.status().startsWith("order.")) {
            ticket=view.status().substring(6);
            tested=0;
            desk=true;
        } else { desk=false; ticket=""; }
        notice=switch(view.status()) { case "open","" -> ""; default -> view.status(); };
        waiting=0;
        dragged=null;
        offset=0;
        chosen=-1;
        fansOnly=disks=false;
        if (rig.empty()) installed=false;
        if (!view.status().isEmpty() || !rig.canFinish() || rig.wired()) autoWire=false;
        if (cleaned && rig.canMountCooler()) {
            if (rig.pasteMask()!=0) startBrush();
            sound(SoundEvents.BRUSH_GENERIC,1.5f);
        }
    }
    protected ItemStack inventory(int i) { return minecraft.player.getInventory().getItem(i); }
    private void refresh() {
        rows.clear();
        boolean fans=fansOnly || rig.ready();
        for (int i=0;i<36;i++) {
            var stack=inventory(i);
            if (disks) {
                if (Rig.isSsd(stack) && rig.fits(stack)) rows.add(new Row(i,stack.copy()));
                continue;
            }
            if (Rig.syringe(stack) && rig.needsPaste() && (rows.isEmpty() || !Rig.syringe(rows.getFirst().stack))) rows.addFirst(new Row(i,stack.copy()));
            else if (!stack.isEmpty() && !Rig.syringe(stack) && (Fan.model(stack)>0)==fans && Rig.supported(stack) && rig.fits(stack))
                rows.add(new Row(i,stack.copy()));
        }
        showBuild=installed || rig.canFinish() && rows.isEmpty() && !fansOnly && !disks;
        if (showBuild) {
            rows.clear();
            for (int i=0;i<rig.size();i++) rows.add(new Row(i,rig.component(i)));
            for (int i=0;i<=Fan.CPU;i++) if (rig.mountAvailable(i) && !rig.fan(i).isEmpty())
                rows.add(new Row(6+i,rig.fan(i)));
            if (!rig.ssd().isEmpty()) rows.add(new Row(12,rig.ssd()));
        }
        category=disks?"SSD M.2":showBuild?tr("installed"):rig.needsPaste() && !fans && !rows.isEmpty() && Rig.syringe(rows.getFirst().stack)?tr("pasteTitle"):fans?(!rig.fan(Fan.CPU).isEmpty() || !rig.mountAvailable(Fan.CPU)
            ?tr("fans"):ui("cpuFan")):ui(switch(rig.stage()) {
                case 0 -> "chassis";
                case 1 -> "motherboard";
                case 2 -> "processor";
                case 3 -> "memory";
                case 4 -> rig.hint().equals("more")?"choice":"graphics";
                default -> "graphics";
            });
        selected=null;
        if (!showBuild && !rows.isEmpty()) {
            for (Row r:rows) if (r.slot==chosen) selected=r;
            if (selected==null) selected=rows.getFirst();
        }
        offset=Math.clamp(offset,0,Math.max(0,rows.size()-VISIBLE));
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void tick() {
        if (minecraft.player==null || minecraft.level==null || !minecraft.player.isAlive()
                || !minecraft.player.isWithinBlockInteractionRange(pos,.5)
                || !Assembly.bench(minecraft.level.getBlockState(pos))) { onClose(); return; }
        if (waiting>0 && --waiting==0) {
            if (job!=null) endJob();
            notice="changed";
            autoWire=false;
        }
        if (toolTicks>0) toolTicks--;
        if (panelTicks>0 && --panelTicks==0) {
            stopEffect();
            send(Assembly.FINISH,-1,ItemStack.EMPTY);
        }
        if (waiting==0 && quick && job!=null && job!=Fitting.DOTS && ++jobTicks>=9 && jobTicks%2==1) {
            int point=job.nextPoint(phase);
            if (point>=0) turnPoint(point,true);
        }
        if (autoWire && waiting==0 && ticks%3==0) {
            int i=Cables.missing(rig.required(),rig.cables());
            if (!wiring || i<0) autoWire=false;
            else cableAction(i,i,rear?Cables.REAR_ROUTE:Cables.FRONT_ROUTE);
        }
        if (desk && tested>0 && tested<70) {
            tested++;
            if (tested>=21 && (tested-21)%5==0 && (tested-21)/5<Workshop.beeps(fault()))
                sound(SoundEvents.NOTE_BLOCK_BIT.value(),fault().isEmpty()?1.8f:1.35f);
        }
        if (++ticks%20==0 && waiting==0) send(Assembly.SYNC,-1,ItemStack.EMPTY);
    }
    private void send(int slot,int mount,ItemStack stack) {
        if (waiting>0 || minecraft.getConnection()==null) return;
        if (slot>=0) {
            if (Rig.syringe(stack) && rig.canMountCooler()) {
                beginJob(Fitting.DOTS,new Row(slot,stack.copy()));
                return;
            }
            var fitting=Fitting.of(stack,mount);
            if (fitting!=null) {
                if (fitting==Fitting.COOLER && !rig.canMountCooler()) { notice="remove"; return; }
                if (!rig.fits(stack)) { notice="changed"; return; }
                if (fitting==Fitting.CASE_FAN) {
                    if (!rig.mountAvailable(mount)) return;
                    caseSlot=mount;
                }
                beginJob(fitting,new Row(slot,stack.copy()));
                return;
            }
        }
        if (slot!=Assembly.SYNC) waiting=80;
        ClientPlayNetworking.send(new Assembly.Action(pos,revision,slot,mount,BuiltInRegistries.ITEM.getId(stack.getItem())));
    }
    private float scale() { return Math.min(width/(W+8f),height/(H+8f)); }
    private int sx(double x) { return (int)((x-width*.5)/scale()+W*.5); }
    private int sy(double y) { return (int)((y-height*.5)/scale()+H*.5); }
    private static String tr(String k) { return Component.translatable("gui.pixelpc.pc."+k).getString(); }
    private static boolean hit(int x,int y,int l,int t,int w,int h) { return x>=l && y>=t && x<l+w && y<t+h; }
    private static boolean viewport(int x,int y) { return hit(x,y,LEFT,TOP,VW,VH); }
    private Component type(String text) {
        return Component.literal(text).withStyle(style->style.withFont(FACE));
    }
    private void text(GuiGraphicsExtractor g,String str,int x,int y,int max,int color,boolean center) {
        Component line=type(str);
        if (font.width(line)>max) {
            int len=Math.min(str.length(),Math.max(0,max/5));
            while (len>0 && font.width(type(str.substring(0,len)+"…"))>max) len--;
            line=type(str.substring(0,len)+"…");
        }
        g.text(font,line,x+(center?(max-font.width(line))/2:0),y,color,false);
    }
    private void label(GuiGraphicsExtractor g,String str,int x,int y,int max,int color) {
        text(g,str,x,y,max,color,false);
    }
    private void centered(GuiGraphicsExtractor g,String str,int x,int y,int w,int color) {
        float factor=.81f;
        g.pose().pushMatrix();
        g.pose().translate(x,y+1).scale(factor,factor);
        text(g,str,2,0,Math.round(w/factor)-4,color,true);
        g.pose().popMatrix();
    }
    private void caption(GuiGraphicsExtractor g,String value,int x,int y,int width,float size,int color,boolean bold,boolean right) {
        var line=Component.literal(value).withStyle(style->style.withFont(bold?HEAVY:FACE));
        int length=font.width(line);
        float factor=Math.min(size,(float)width/Math.max(1,length));
        g.pose().pushMatrix();
        g.pose().translate(right?x+width-length*factor:x,y).scale(factor,factor);
        g.text(font,line,0,0,color,false);
        g.pose().popMatrix();
    }
    private String title(ItemStack stack) {
        String name=stack.getHoverName().getString().split(" · ",2)[0];
        for (String prefix:List.of("Orbit ","Classic Tower","Shadow Glass","Prism V10")) {
            int index=name.indexOf(prefix);
            if (index>=0) return name.substring(index);
        }
        return name.replace("Mine Core ","").replace("MCI ","");
    }
    private void spec(GuiGraphicsExtractor g,int y,String key,String value) {
        caption(g,key,8,y,38,.66f,DIM,false,false);
        caption(g,value,45,y,92,.66f,INK,true,true);
    }
    private String memory() {
        if (rig.memory()==0) return "—";
        int count=rig.size()-3-(rig.ready()?1:0);
        if (count==2 && rig.component(3).is(rig.component(4).getItem()))
            return "2 × "+rig.memory()/2+" "+ui("gb");
        return rig.memory()+" "+ui("gb");
    }
    private void sidebar(GuiGraphicsExtractor g,Row focus,int x,int y) {
        String source=showBuild?ui("build"):tr("inventory");
        String count=(rows.size()<10?"0":"")+rows.size();
        caption(g,source.toUpperCase(Locale.ROOT)+" / "+count,7,41,89,.56f,DIM,true,false);
        if (!rig.empty()) caption(g,showBuild || fansOnly || disks?tr("inventory"):tr("installed"),94,41,43,.54f,
            hit(x,y,5,32,135,20)?AMBER:DIM,false,true);
        caption(g,category,7,57,132,1.02f,INK,true,false);
        for (int i=0;i<VISIBLE && offset+i<rows.size();i++) {
            var row=rows.get(offset+i);
            int top=FIRST+i*ROW;
            boolean active=row==selected,hover=focus!=null && focus.slot==row.slot;
            int edge=active?AMBER:hover?DIM:LINE;
            g.fill(6,top+1,137,top+32,edge);
            g.fill(7,top,136,top+33,edge);
            g.fill(7,top+1,136,top+32,active?0xff2b2018:BG);
            g.pose().pushMatrix();
            g.pose().translate(11,top+5).scale(1.4f,1.4f);
            g.item(row.stack,0,0);
            g.pose().popMatrix();
            String[] name=row.stack.getHoverName().getString().split(" · ",2);
            String detail=name.length>1?name[1].replace("mm",ui("mm"))+" · ":"";
            detail+=Rig.syringe(row.stack)?ui("doses")+" "+ThermalPaste.remaining(row.stack)+"/"+ThermalPaste.CAPACITY:row.stack.getCount()+" "+ui("units");
            if (showBuild && row.slot>=6) detail=(row.slot==12?"M.2":row.slot==6+Fan.CPU?"CPU":"F"+(row.slot-5))+" · "+detail;
            caption(g,title(row.stack),39,top+7,82,.73f,INK,true,false);
            caption(g,detail,39,top+19,83,.61f,DIM,false,false);
            if (active) for (int d=0;d<7;d++) {
                int py=top+16+(d<2?d:4-d);
                g.fill(125+d,py,126+d,py+2,AMBER);
            }
        }
        if (rows.isEmpty()) caption(g,tr("stock"),9,118,124,.72f,DIM,false,false);
        if (rows.size()>VISIBLE) {
            int top=FIRST+83*offset/(rows.size()-VISIBLE);
            g.fill(140,top,141,top+24,AMBER);
        }
        g.fill(6,190,137,191,LINE);
        spec(g,198,ui("plate"),rig.size()>=2?title(rig.component(1)):"—");
        spec(g,211,"CPU",rig.size()>=3?"Mine Core M"+(rig.chip()+1):"—");
        spec(g,224,ui("dimm"),memory());
        spec(g,237,"GPU",rig.ready()?title(rig.component(rig.size()-1)):"—");
    }
    private void outline(GuiGraphicsExtractor g,int x,int y,int w,int h,int c) {
        g.fill(x,y,x+w,y+1,c); g.fill(x,y+h-1,x+w,y+h,c);
        g.fill(x,y,x+1,y+h,c); g.fill(x+w-1,y,x+w,y+h,c);
    }
    // Preview-only fitting. Every mechanical step is replayed against the
    // server's slot, item and bench revision before anything is consumed.
    private int caseSlot;
    private Fitting job;
    private Row part;
    private Rig trial;
    private int phase;
    private boolean secondFirst;
    private boolean chooseDimm() {
        return job==Fitting.MEMORY && rig.size()==3 && rig.memorySlots()==2 && !quick;
    }
    String diagnostic() {
        if (job==Fitting.MEMORY && secondFirst) return "M01";
        if (job!=null && job.openClips(phase)!=0) return "M02";
        if (job!=null && job.looseCorner(phase)>=0) return "C01";
        if (rig.canFinish()) return Cables.fault(Cables.missing(rig.required(),rig.cables()));
        return "";
    }
    private String cableHint(int socket) {
        return Cables.fault(socket)+" · "+ui("connectLead")+" "+CableMesh.NAME[socket];
    }
    private float focusX,focusY,focusZ,focusZoom,turn,tilt,detailZoom;
    private float blend,fromBlend,viewYaw,viewPitch,viewZoom=1,panX,panY;
    private long transition,lastTurn;
    private float pressure;

    private void beginJob(Fitting fitting,Row row) {
        job=fitting;
        secondFirst=false;
        inspect=false;
        lastPoint=-1;
        jobTicks=0;
        brushing=fitting==Fitting.DOTS && row.slot<0;
        part=row;
        trial=job==Fitting.DOTS?rig:job.preview(rig,row.stack,caseSlot);
        pressure=0;
        lastTurn=System.nanoTime();
        phase=0;
        rotate=false;
        dragged=null;
        turn=tilt=0;
        detailZoom=1;
        notice="";
        int c=rig.chassis();
        float dy=c==2?0:-.55f,dz=c==2?0:-.86f;
        var cpu=Fan.mount(c,Fan.CPU);
        switch (job) {
            case PSU -> focus(8,8,8,1);
            case CASE_FAN -> focus(8,8,8,1);
            case M2 -> focus(6.8f,8.06f+dy,11+dz,3.6f);
            case GPU -> focus(8,6.72f+dy,10+dz,2.55f);
            case DOTS -> focus(7.34f,cpu.y(),cpu.z(),6.5f);
            case BOARD -> focus(6.15f,9.48f+dy,11.15f+dz,1.98f);
            case MEMORY -> focus(6.82f,10.87f+dy,(rig.size()==3?9.75f:9.06f)+dz,3.46f);
            case SOCKET -> focus(6.5f,cpu.y(),cpu.z(),4.08f);
            case COOLER -> focus(cpu.x(),cpu.y(),cpu.z(),4.38f);
        }
        fromBlend=blend;
        transition=System.nanoTime();
    }
    private void focus(float x,float y,float z,float zoom) {
        focusX=x; focusY=y; focusZ=z; focusZoom=zoom;
    }
    private void endJob() {
        stopEffect();
        brushing=false;
        inspect=false;
        lastPoint=-1;
        job=null;
        secondFirst=false;
        trial=null;
        part=null;
        rotate=false;
        fromBlend=blend;
        transition=System.nanoTime();
    }
    private void camera(long now) {
        float t=Math.min(1,(now-transition)/300_000_000f);
        blend=fromBlend+((job==null?0:1)-fromBlend)*t*t*(3-2*t);
        viewZoom=zoom+(focusZoom*detailZoom-zoom)*blend;
        float delta=(float)Math.IEEEremainder(-Math.PI/2+turn-yaw,Math.PI*2);
        viewYaw=yaw+delta*blend;
        viewPitch=pitch+(.065f+tilt-pitch)*blend;
        var center=new Vector3f(focusX-8,focusY-8,focusZ-8).rotateY(viewYaw).rotateX(viewPitch);
        panX=-center.x*blend/16;
        panY=-center.y*blend/16;
    }
    private boolean driving() {
        return job.screws() || (job==Fitting.GPU || job==Fitting.M2) && job.seated(phase);
    }
    private Target control(int i) {
        if (job==Fitting.PSU) return new Target(CX+(i%2==0?-89:89),CY+(i<2?-52:52),i);
        if (job==Fitting.CASE_FAN) return new Target(CX+(i%2==0?-63:63),CY+(i<2?-63:63),i);
        if (job==Fitting.M2) {
            int x=CX-70,y=CY+16;
            if (i==0) return new Target(x,y,i);
            return phase==1?new Target(x+129,y-54,i):new Target(x+140,y,i);
        }
        float u=0,v=0;
        if (job==Fitting.GPU && i<2) {
            u=-4.55f; v=i==0?.8f:-.8f;
        } else if (job.screws()) {
            u=(i%2==0?-1:1)*(job==Fitting.BOARD?3.04f:1.22f);
            v=(i<2?1:-1)*(job==Fitting.BOARD?3.72f:1.22f);
        } else if (job==Fitting.SOCKET && i==0) {
            u=1.68f; v=phase==0?1.04f:-.92f;
        } else if (job==Fitting.MEMORY && i!=2) v=i==0?1.98f:-1.98f;
        return project(focusX,focusY+v,focusZ-u,i);
    }
    private int controlAt(int x,int y) {
        if (!viewport(x,y) || blend<.94f) return -1;
        for (int i=0;i<4;i++) {
            if (job.advance(phase,i)==phase) continue;
            var c=control(i);
            int radius=job==Fitting.SOCKET && i>0?34:13;
            if (job==Fitting.GPU && !job.seated(phase)) {
                if (Math.abs(x-c.x)<=(i==2?70:24) && Math.abs(y-c.y)<=13) return i;
            } else if (job==Fitting.MEMORY && i==2) {
                if (Math.abs(x-c.x)<=14 && Math.abs(y-c.y)<=42) return i;
            } else if (Math.abs(x-c.x)<=radius && Math.abs(y-c.y)<=radius) return i;
        }
        return -1;
    }
    private boolean operate(int x,int y) {
        int point=controlAt(x,y);
        if (point<0 || waiting>0 || minecraft.getConnection()==null) return false;
        if (quick || inspect) return false;
        if (secondFirst && job.seated(phase)) return true;
        turnPoint(point,electric);
        return true;
    }
    private void turnPoint(int point,boolean powered) {
        boolean screw=driving();
        lastPoint=point;
        lastPhase=phase;
        movement=System.nanoTime();
        for (int n=0;n<(powered && screw?3:1);n++) {
            int next=job.advance(phase,point);
            if (next==phase) break;
            int code=(phase==0?Assembly.START:Assembly.STEP)+point;
            if (job==Fitting.CASE_FAN) code=Assembly.fanStep(caseSlot,(trial.reversed()&(1<<caseSlot))!=0,code);
            phase=next;
            // DIMM 2 alone is a local trial. Switching back starts a fresh server fitting.
            if (secondFirst) continue;
            ClientPlayNetworking.send(new Assembly.Action(pos,revision,part.slot,code,BuiltInRegistries.ITEM.getId(part.stack.getItem())));
        }
        if (job.progress(phase)==job.total()) {
            waiting=80;
            stopEffect();
        } else if (screw) sound(powered?SoundEvents.CRAFTER_CRAFT:SoundEvents.STONE_BUTTON_CLICK_ON,powered?1.9f:1.15f+job.turns(phase,point)*.16f);
        else if (job==Fitting.GPU && point!=2) sound(SoundEvents.CHAIN_PLACE,1.65f);
        else sound(job.seated(phase)?SoundEvents.ITEM_FRAME_ADD_ITEM:SoundEvents.TRIPWIRE_ATTACH,1.4f);
    }
    private float motion() {
        return Math.clamp((System.nanoTime()-movement)/145_000_000f,0,1);
    }
    private void startBrush() {
        beginJob(Fitting.DOTS,new Row(-1,brushItem));
    }
    private void hintTool(String key) {
        toolTip=key;
        toolTicks=48;
    }
    private String instruction() {
        if (quick) return "automatic";
        if (inspect) return "inspect";
        if (driving()) return electric?"powerTurn":"tighten";
        if (job==Fitting.M2) return phase==0?"insertM2":"pressM2";
        if (job==Fitting.GPU) return phase==3?"seatGpu":"covers";
        if (job==Fitting.SOCKET) return switch(phase) {
            case 0 -> "liftLever";
            case 1 -> "align";
            case 2 -> "seatCpu";
            default -> "lockLever";
        };
        return phase<3?"openClips":phase==3?"seatRam":"lockClips";
    }
    private static final int CX=LEFT+VW/2, CY=TOP+VH/2;
    private int dotAt(int x,int y) {
        for (int i=0;i<9;i++) {
            int dx=x-(CX+4*(ThermalPaste.x(i)-18)),dy=y-(CY+4*(ThermalPaste.y(i)-18));
            if (Math.abs(dx)<=16 && Math.abs(dy)<=16) return 1<<i;
        }
        return 0;
    }
    private void pasteClick(int x,int y) {
        if (blend<.94f) return;
        if (brushing) {
            int bit=dotAt(x,y);
            if ((rig.pasteMask()&bit)!=0) send(Assembly.BRUSH,Integer.numberOfTrailingZeros(bit),ItemStack.EMPTY);
            return;
        }
        if (phase!=0 && hit(x,y,265,255,107,21)) {
            waiting=80;
            ClientPlayNetworking.send(new Assembly.Action(pos,revision,part.slot,Assembly.PASTE+phase,
                BuiltInRegistries.ITEM.getId(part.stack.getItem())));
            return;
        }
        int bit=dotAt(x,y);
        if ((rig.pasteMask()&bit)!=0) return;
        if (bit!=0 && ((phase&bit)!=0 || Integer.bitCount(phase)<ThermalPaste.remaining(part.stack))) {
            phase^=bit;
            sound(SoundEvents.SLIME_BLOCK_PLACE,(phase&bit)==0?1.25f:1.85f);
        }
    }
    private void renderPaste(GuiGraphicsExtractor g,int x,int y) {
        int left=ThermalPaste.remaining(part.stack)-Integer.bitCount(phase);
        int mask=rig.pasteMask()|phase,percent=ThermalPaste.coverage(mask);
        caption(g,ui("mount"),9,43,125,.68f,DIM,true,false);
        caption(g,brushing?ui("brush"):tr("pasteTitle"),9,62,126,.98f,INK,true,false);
        g.fill(9,80,136,147,BG);
        g.pose().pushMatrix();
        g.pose().translate(47,88).scale(3.2f,3.2f);
        g.item(part.stack,0,0);
        g.pose().popMatrix();
        if (!brushing) {
            caption(g,ui("doses"),9,156,75,.82f,DIM,false,false);
            caption(g,left+" / "+ThermalPaste.CAPACITY,85,156,50,.82f,INK,true,true);
            for (int i=0;i<ThermalPaste.CAPACITY;i++)
                g.fill(9+8*i,171,15+8*i,179,i<left?AMBER:i<ThermalPaste.remaining(part.stack)?0xff80502c:LINE);
        }
        caption(g,ui("spread"),9,193,126,.75f,DIM,false,false);
        caption(g,percent+"%",9,209,125,1.25f,percent==100?0xff77d7ab:INK,true,false);
        caption(g,ui(brushing?"brushDot":"pickDots"),157,233,323,.84f,AMBER,true,false);
        g.fill(0,250,W,251,LINE);
        if (brushing) caption(g,ui("noRefund"),10,262,356,.73f,DIM,false,false);
        else {
            caption(g,ui(left==0?"emptyDose":"undoDose"),10,262,247,.74f,DIM,false,false);
            g.fill(265,255,372,276,phase==0?LINE:AMBER);
            centered(g,tr("applyPaste"),265,261,107,phase==0?DIM:BG);
        }
        g.fill(377,255,484,276,LINE);
        centered(g,ui("cancel"),377,261,107,INK);
        outline(g,0,0,W,H,LINE);
        if (blend<.94f) return;
        contact(g,mask,3,4);
        int hover=dotAt(x,y);
        for (int i=0;i<9;i++) {
            int bit=1<<i,u=CX+(ThermalPaste.x(i)-18)*4,v=CY+(ThermalPaste.y(i)-18)*4;
            if ((mask&bit)==0) {
                g.fill(u-5,v-1,u+6,v+1,0xff515d68);
                g.fill(u-1,v-5,u+1,v+6,0xff515d68);
            }
            if (hover==bit || (mask&bit)!=0)
                outline(g,u-15,v-15,31,31,(rig.pasteMask()&bit)!=0?0xff79e6c5:hover==bit?INK:AMBER);
        }
    }
    // Draw contiguous scanline runs, using the same distance field as the thermal model.
    private int contact(GuiGraphicsExtractor g,int mask,float radius,int scale) {
        int covered=0;
        int l=CX-18*scale,t=CY-18*scale;
        g.fill(l-4,t-4,CX+18*scale+4,CY+18*scale+4,0xff33434b);
        outline(g,l-3,t-3,36*scale+6,36*scale+6,0xffc9d6d9);
        for (int y=0;y<36;y++) {
            int start=0,color=0;
            for (int x=0;x<=36;x++) {
                int d=ThermalPaste.distanceSquared(mask,x,y);
                if (x<36 && d<=radius*radius) covered++;
                int next=x==36?0:d>radius*radius?0xff8f9da6+y/5*0x010101:
                    d>(radius-1)*(radius-1)?0xff646975:d<=radius*radius/3?0xffe8e8ed:0xffc6c7cf;
                if (next!=color) {
                    if (x>start) g.fill(l+start*scale,t+y*scale,l+x*scale,t+(y+1)*scale,color);
                    color=next;
                    start=x;
                }
            }
        }
        return covered*100/(36*36);
    }

    private void renderJob(GuiGraphicsExtractor g,int x,int y) {
        if (job==Fitting.DOTS) { renderPaste(g,x,y); return; }
        int done=job.progress(phase),total=job.total(),hover=controlAt(x,y);
        int green=0xff77d7ab;
        caption(g,ui("mount"),9,43,125,.68f,DIM,true,false);
        caption(g,title(part.stack),9,62,126,.95f,INK,true,false);
        g.fill(9,80,136,152,BG);
        g.pose().pushMatrix();
        g.pose().translate(47,91).scale(3.2f,3.2f);
        g.item(part.stack,0,0);
        g.pose().popMatrix();
        caption(g,driving()?ui(electric || quick?"electric":"driver"):job==Fitting.GPU?"PCIe":job==Fitting.M2?"M.2":ui(job==Fitting.SOCKET?"socket":"clips"),9,166,125,.88f,AMBER,true,false);
        caption(g,ui("steps"),9,189,82,.7f,DIM,false,false);
        caption(g,done+" / "+total,90,189,45,.72f,INK,true,true);
        for(int i=0;i<total;i++) g.fill(9+127*i/total,204,7+127*(i+1)/total,209,i<done?green:LINE);
        if (job==Fitting.CASE_FAN) renderFlow(g);
        else if (job!=Fitting.M2 && (job!=Fitting.COOLER || rig.pasteMask()==0)) caption(g,ui("look"),9,227,125,.65f,DIM,false,false);
        int loose=job.looseCorner(phase),clips=job.openClips(phase);
        boolean warn=!quick && (secondFirst || loose>=0 || clips!=0);
        String action=warn?diagnostic()+" · "+ui(secondFirst?"moveDimm":loose>=0?"levelCooler":
            clips==3?"lockClips":clips==1?"clipTop":"clipBottom"):ui(instruction());
        caption(g,waiting>0?"...":action,157,233,322,.85f,warn?RED:AMBER,true,false);
        g.fill(0,250,W,251,LINE);
        if (job==Fitting.CASE_FAN) {
            for (int i=0;i<2;i++) {
                boolean active=trial.intake(caseSlot)==(i==0);
                int l=9+i*90;
                g.fill(l,255,l+86,276,active?AMBER:LINE);
                centered(g,ui(i==0?"intake":"exhaust"),l,261,86,active?BG:INK);
            }
            caption(g,ui(phase==0?"chooseFlow":"resetTurns"),193,262,178,.68f,DIM,false,false);
        } else if (chooseDimm()) {
            for (int i=0;i<2;i++) {
                int l=9+i*73;
                boolean active=secondFirst==(i==1);
                g.fill(l,255,l+69,276,active?(secondFirst?RED:AMBER):LINE);
                centered(g,"DIMM "+(i+1),l,261,69,active?BG:INK);
            }
            caption(g,ui("firstDimm"),161,262,207,.72f,DIM,false,false);
        } else caption(g,ui("reserve"),10,262,355,.72f,DIM,false,false);
        g.fill(377,255,484,276,LINE);
        centered(g,ui("cancel"),377,261,107,INK);
        outline(g,0,0,W,H,LINE);
        if (blend<.94f) return;
        if (job==Fitting.COOLER && rig.pasteMask()!=0) {
            // Cutaway under the fan. Interpolate the contact radius between turns.
            long now=System.nanoTime();
            pressure=Math.min(done,pressure+(now-lastTurn)/46_000_000f);
            lastTurn=now;
            g.pose().pushMatrix();
            g.pose().translate(CX,CY).scale(detailZoom,detailZoom).translate(-CX,-CY);
            int covered=contact(g,rig.pasteMask(),Math.min(ThermalPaste.RADIUS,3+pressure),2);
            g.pose().popMatrix();
            caption(g,ui("spread")+" "+covered+"%",9,227,126,.7f,INK,false,false);
        }
        g.enableScissor(LEFT,TOP,W,TOP+VH);
        if (job==Fitting.PSU) {
            g.fill(CX-107,CY-69,CX+107,CY+69,0xff20262e);
            outline(g,CX-105,CY-67,210,134,LINE);
            for (int i=-7;i<=7;i++) g.fill(CX-67,CY+i*7,CX+14,CY+i*7+4,BG);
            caption(g,"ORBIT",CX+24,CY-28,52,.88f,INK,true,false);
            caption(g,trial.watts()+" W",CX+24,CY-11,59,.98f,AMBER,true,false);
            g.fill(CX+25,CY+10,CX+74,CY+15,AMBER);
            g.fill(CX+25,CY+23,CX+52,CY+38,BG);
        }
        if (job==Fitting.M2) renderM2(g,hover);
        if (job==Fitting.GPU && !driving()) {
            for (int i=0;i<2;i++) {
                var p=control(i);
                boolean open=(phase&(1<<i))!=0;
                g.fill(p.x-24,p.y-11,p.x+24,p.y+11,open?BG:0xff485868);
                outline(g,p.x-24,p.y-11,48,22,open?LINE:hover==i?INK:AMBER);
                if (!open || lastPoint==i && motion()<1) {
                    g.pose().pushMatrix();
                    if (open) g.pose().translate(-65*motion(),0);
                    g.fill(p.x-23,p.y-10,p.x+23,p.y+10,0xff485868);
                    for (int k=-12;k<20;k+=5) g.fill(p.x+k,p.y-6,p.x+k+2,p.y+6,BG);
                    g.fill(p.x-20,p.y-2,p.x-16,p.y+2,INK);
                    g.pose().popMatrix();
                }
            }
            var p=control(2);
            int edge=phase!=3?DIM:hover==2?INK:AMBER;
            g.fill(p.x-70,p.y-12,p.x+70,p.y+12,BG);
            outline(g,p.x-70,p.y-12,140,24,edge);
            for (int k=-65;k<65;k+=4) if (k!=-45)
                g.fill(p.x+k,p.y+5,p.x+k+2,p.y+9,edge);
            centered(g,"PCIe  x16",p.x-70,p.y-8,140,edge);
        } else if (driving()) {
            int screws=job==Fitting.GPU || job==Fitting.M2?2:4;
            for (int i=job==Fitting.M2?1:0;i<screws;i++) {
                var p=control(i);
                int count=job.turns(phase,i),c=count==3?green:AMBER;
                if (!quick && loose==i) outline(g,p.x-13,p.y-13,26,26,RED);
                int r=9-count;
                g.fill(p.x-r,p.y-r,p.x+r,p.y+r,0xff242b31);
                outline(g,p.x-r,p.y-r,r*2,r*2,i==hover?INK:c);
                g.pose().pushMatrix();
                float travel=i==lastPoint && count>0?(1-motion())*(count-job.turns(lastPhase,i)):0;
                g.pose().translate(p.x,p.y).rotate(count*.53f-travel*2.1f);
                g.fill(-4,-1,4,1,c);
                g.fill(-1,-4,1,4,c);
                g.pose().popMatrix();
                for (int n=0;n<3;n++) g.fill(p.x-7+5*n,p.y+11,p.x-3+5*n,p.y+13,n<count?green:LINE);
            }
            if (quick && lastPoint>=0 && lastPoint<screws) hover=lastPoint;
            if (hover>=0 && !inspect) {
                var p=control(hover);
                g.pose().pushMatrix();
                g.pose().translate(p.x,p.y).rotate(p.y<TOP+45?1.04f:.72f);
                if (hover==lastPoint) g.pose().translate(0,-4*(1-motion()));
                g.fill(-2,-25,2,-1,0xff889aa7);
                g.fill(-1,-25,0,-2,INK);
                g.fill(-5,-49,5,-23,BG);
                g.fill(-4,-47,4,-26,AMBER);
                g.fill(-2,-45,1,-30,0xff84431a);
                if (electric || quick) {
                    g.fill(-8,-48,8,-24,0xff316984);
                    g.fill(-7,-44,7,-39,0xff82d9ee);
                    g.fill(7,-46,14,-31,0xff273746);
                    g.fill(-6,-28,6,-26,lastPoint==hover && motion()<1?0xff76f7a9:AMBER);
                }
                int grip=job.turns(phase,hover)-1;
                g.fill(grip-1,-44,grip+1,-31,0xffffd4a2);
                g.pose().popMatrix();
            }
        } else if (job==Fitting.SOCKET) {
            var p=control(0);
            int base=control(2).y+47;
            g.fill(p.x-3,p.y,p.x+3,base,0xff8797a5);
            g.fill(p.x-2,p.y,p.x,base,INK);
            g.fill(p.x-7,p.y-6,p.x+7,p.y+6,hover==0?INK:phase==1 || phase==2?DIM:AMBER);
            if (phase==1 || phase==2) {
                var center=control(2);
                g.pose().pushMatrix();
                g.pose().translate(center.x,center.y);
                outline(g,-38,-38,76,76,AMBER);
                for (int k=0;k<9;k++) g.fill(-37,-37+k,-28-k,-36+k,AMBER);
                if (phase==1) g.pose().rotate(1.5708f);
                g.fill(-28,-28,28,28,0xff175851);
                outline(g,-28,-28,56,56,hover>0?INK:green);
                g.fill(-19,-19,19,19,0xffa8b6c1);
                g.fill(-17,-17,17,17,0xff647483);
                for (int k=0;k<8;k++) g.fill(-26,-26+k,-18-k,-25+k,AMBER);
                if (phase==1) g.pose().rotate(-1.5708f);
                centered(g,phase==1?"90°":"CPU",-18,-4,36,INK);
                g.pose().popMatrix();
            }
        } else if (job==Fitting.MEMORY) {
            var p=control(2);
            for (int i=0;i<2;i++) {
                var end=control(i);
                boolean closed=(phase&(8<<i))!=0;
                boolean open=(phase&(1<<i))!=0 && !closed;
                int c=closed?green:hover==i?INK:open && phase<7?DIM:AMBER;
                if (!quick && (clips&(1<<i))!=0) c=RED;
                float slide=open?1:0;
                if (lastPoint==i) slide=open?motion():1-motion();
                int cy=end.y+Math.round(slide*(i==0?-5:5));
                g.fill(end.x-10,cy-6,end.x+10,cy+6,BG);
                outline(g,end.x-10,cy-6,20,12,c);
                if (open) {
                    g.fill(end.x-7,cy-3,end.x-4,cy+3,c);
                    g.fill(end.x+4,cy-3,end.x+7,cy+3,c);
                } else g.fill(end.x-6,cy-2,end.x+6,cy+2,c);
            }
            if (!job.seated(phase)) {
                g.fill(p.x-6,p.y-45,p.x+6,p.y+45,0xad121a24);
                outline(g,p.x-6,p.y-45,12,90,phase==3?AMBER:DIM);
                if (phase==3) centered(g,"+",p.x-10,p.y-4,20,AMBER);
            }
        }
        g.disableScissor();
    }
    private String location(int slot) {
        return "F"+(slot+1)+" · "+ui(slot==0?"rear":rig.chassis()!=2?"front":slot<3?"top":"bottom");
    }
    private void renderFlow(GuiGraphicsExtractor g) {
        boolean intake=trial.intake(caseSlot);
        int color=intake?0xff67d6f2:AMBER;
        caption(g,location(caseSlot),9,225,125,.78f,INK,true,false);
        centered(g,ui(intake?"intake":"exhaust"),400,69,85,color);
        // Side view: case interior on the right, arrows across the vent.
        g.fill(439,91,476,161,0xff1e2b38);
        outline(g,439,91,37,70,0xff728695);
        for (int y=108;y<=144;y+=18) {
            g.fill(414,y-1,461,y+2,color);
            for (int k=0;k<8;k++) {
                int x=intake?461-k:414+k;
                g.fill(x,y-k,x+2,y+k+1,color);
            }
        }
        centered(g,"PC",439,166,37,INK);
        int in=0,out=0;
        for (int i=0;i<trial.fanCount();i++) if (!trial.fan(i).isEmpty()) {
            if (trial.intake(i)) in++; else out++;
        }
        caption(g,ui("intake")+"  "+in,155,105,77,.78f,0xff67d6f2,true,false);
        caption(g,ui("exhaust")+"  "+out,155,126,77,.78f,AMBER,true,false);
        caption(g,ui("suggest")+" "+ui(Fan.intake(rig.chassis(),caseSlot,0)?"intake":"exhaust"),155,37,240,.7f,DIM,false,false);
    }
    private void renderM2(GuiGraphicsExtractor g,int hover) {
        var socket=control(0);
        int x=socket.x,y=socket.y;
        g.fill(x-13,y-24,x+156,y+24,0xe0121d25);
        g.fill(x-10,y-20,x+4,y+20,0xff697680);
        g.fill(x-6,y-17,x+4,y+17,BG);
        outline(g,x+133,y-7,14,14,0xffdca85f);
        g.pose().pushMatrix();
        g.pose().translate(x,y);
        if (phase<2) g.pose().rotate(-.3927f);
        if (phase==0) g.pose().translate(21,0);
        g.fill(1,-17,146,17,0xff176556);
        g.fill(1,15,146,18,0xff0a3731);
        for (int i=-15;i<16;i+=3) if (i!=6) g.fill(0,i,9,i+2,0xffffca65);
        for (int k=0;k<4;k++) {
            int l=14+k*29;
            g.fill(l,-13,l+26,13,0xff0f151b);
            g.fill(l+1,-12,l+25,10,0xff272e36);
            g.fill(l+3,-10,l+6,-7,DIM);
        }
        g.fill(32,-10,115,10,0xff121b24);
        g.fill(32,-10,35,10,0xff51c9bd);
        centered(g,"M.2   /   SSD",36,-5,78,INK);
        g.fill(135,-5,146,5,BG);
        outline(g,134,-6,12,12,0xffffca65);
        g.pose().popMatrix();
        if (phase<2) {
            var p=control(phase);
            outline(g,p.x-13,p.y-13,26,26,hover==phase?INK:AMBER);
            g.fill(p.x-4,p.y-1,p.x+5,p.y+1,AMBER);
            g.fill(p.x-1,p.y-4,p.x+1,p.y+5,AMBER);
        }
    }
    private float pixels() { return 146*viewZoom*(1-.49f*approach); }
    private float lift() { return rig.empty() && dragged==null ? .34f : (.039f+.22f*approach)*(1-blend)+panY; }
    private record Target(int x,int y,int fan) {}
    private Target project(float x,float y,float z,int fan) {
        var p=new Vector3f(x-8,y-8,z-8).rotateY(viewYaw).rotateX(viewPitch).mul(pixels()/16);
        return new Target(Math.round(LEFT+VW*.5f+p.x+pixels()*panX),Math.round(TOP+VH*.5f-p.y-pixels()*lift()),fan);
    }
    private List<Target> targets(Row row) {
        if (row==null) return List.of();
        int c=rig.chassis();
        if (Rig.syringe(row.stack)) {
            var cpu=Fan.mount(c,Fan.CPU);
            return List.of(project(7.2f,cpu.y(),cpu.z(),Fan.CPU));
        }
        if (Fan.model(row.stack)!=0) {
            var result=new ArrayList<Target>();
            for (int i=0;i<=Fan.CPU;i++) if (rig.mountAvailable(i)) {
                var m=Fan.mount(c,i);
                result.add(project(m.x(),m.y(),m.z(),i));
            }
            return result;
        }
        float dy=c!=2?-.55f:0,dz=c!=2?-.86f:0;
        if (Rig.isSsd(row.stack)) return List.of(project(6.8f,8.06f+dy,11+dz,-1));
        return List.of(switch(rig.stage()) {
            case 0 -> project(8,8,8,-1);
            case 1 -> project(6,9,10,-1);
            case 2 -> project(6.4f,10.99f+dy,12+dz,-1);
            default -> rig.graphics(row.stack)
                ?project(8,6.72f+dy,11,-1)
                :project(7.65f,10.8f+dy,(rig.stage()==3?9.75f:9.06f)+dz,-1);
        });
    }
    private Target nearest(Row row,int x,int y) {
        if (!viewport(x,y)) return null;
        Target found=null;
        double limit=rig.empty()?86:Math.max(16,19*zoom);
        for (var t:targets(row)) {
            double dist=Math.hypot(t.x-x,t.y-y);
            if (dist<limit) { limit=dist;found=t; }
        }
        return found;
    }
    private Row rowAt(int x,int y) {
        if (showBuild || !hit(x,y,6,FIRST,131,VISIBLE*ROW)) return null;
        int i=offset+(y-FIRST)/ROW;
        return i<rows.size()?rows.get(i):null;
    }
    private int mountLeft(int i) { return i==Fan.CPU?302:333+30*i; }
    private int mountAt(int x,int y) {
        for (int i=0;i<=Fan.CPU;i++) if (rig.mountAvailable(i)) if (hit(x,y,mountLeft(i),227,27,20)) return i;
        return -1;
    }
    private boolean toolClick(int x,int y) {
        if (!hit(x,y,95,3,232,23)) return false;
        if (waiting>0 || panelTicks>0) return true;
        if (x>=249) {
            quick=!quick;
            if (quick && secondFirst) beginJob(Fitting.MEMORY,part);
            inspect=autoWire=false;
            jobTicks=0;
            hintTool(quick?"quickHint":"manualHint");
            sound(SoundEvents.LEVER_CLICK,quick?1.6f:1.1f);
            return true;
        }
        int i=(x-95)/25;
        if (i>=6) return true;
        if (i==5) {
            lamp=!lamp;
            sound(SoundEvents.COPPER_BULB_TURN_ON,1.65f);
            return true;
        }
        if (wiring) return true;
        if (i<=2) {
            if (job==Fitting.DOTS) endJob();
            quick=false;
            inspect=i==0 && job!=null;
            if (i>0) electric=i==2;
            if (i==0 && job==null) { electric=false; inspect=true; panel(false,false); }
            hintTool(i==0?"handHint":i==1?"tighten":"powerTurn");
        } else {
            if (job!=null && job!=Fitting.DOTS) { hintTool("finishJob"); return true; }
            if (!rig.canMountCooler()) { hintTool("exposeCpu"); return true; }
            if (i==3) {
                if (rig.pasteMask()==0) { hintTool("nothingToClean"); return true; }
                startBrush();
            } else {
                for (int n=0;n<36;n++) if (Rig.syringe(inventory(n))) {
                    send(n,Fan.CPU,inventory(n));
                    return true;
                }
                hintTool("syringeNeeded");
                return true;
            }
        }
        sound(SoundEvents.STONE_BUTTON_CLICK_ON,1.65f);
        return true;
    }
    private void toolbar(GuiGraphicsExtractor g,int x,int y) {
        String tip=toolTicks>0?ui(toolTip):"";
        for (int i=0;i<6;i++) {
            int l=95+i*25;
            boolean hover=hit(x,y,l,3,23,23);
            boolean active=switch(i) {
                case 0 -> inspect;
                case 1 -> !quick && !inspect && !electric && job!=Fitting.DOTS;
                case 2 -> !quick && !inspect && electric && job!=Fitting.DOTS;
                case 3 -> brushing;
                case 4 -> job==Fitting.DOTS && !brushing;
                default -> lamp;
            };
            if (hover && toolTicks==0) tip=ui(TOOL_NAMES[i]);
            g.fill(l,3,l+23,26,active?0xff463123:BG);
            if (active || hover) outline(g,l,3,23,23,hover?INK:AMBER);
            if (i==3) g.item(brushItem,l+4,6);
            else if (i==0) {
                for (int k=0;k<4;k++) g.fill(l+7+3*k,7+Math.abs(1-k)*2,l+9+3*k,17,INK);
                g.fill(l+7,14,l+18,20,INK);
                g.fill(l+4,13,l+7,17,INK);
                g.fill(l+9,20,l+16,22,AMBER);
            } else {
                g.pose().pushMatrix();
                g.pose().translate(l+11,14).rotate(.7f);
                g.fill(-1,0,1,10,DIM);
                if (i==5) {
                    g.fill(-3,-3,3,9,0xff748797);
                    g.fill(-2,-3,0,8,0xff3a4d5b);
                    g.fill(-4,-6,4,-2,DIM);
                    g.fill(-5,-8,5,-5,0xff82929b);
                    g.fill(-5,-9,5,-7,lamp?0xffffdc7e:INK);
                    g.fill(0,-1,2,2,AMBER);
                } else if (i==4) {
                    g.fill(-3,-5,3,6,INK);
                    g.fill(-3,-3,3,4,0xff36989c);
                    g.fill(-1,-9,1,-4,DIM);
                    g.fill(-4,-10,4,-8,INK);
                    g.fill(-5,-6,5,-5,INK);
                } else if (i==2) {
                    g.fill(-4,-9,4,4,0xff54bfe6);
                    g.fill(-4,-8,4,-6,LINE);
                    g.fill(-3,3,3,6,DIM);
                } else {
                    g.fill(-3,-9,3,1,AMBER);
                    g.fill(-1,-7,1,-1,0xff924721);
                    g.fill(-4,0,4,2,INK);
                }
                g.pose().popMatrix();
            }
        }
        g.fill(249,3,327,26,quick?AMBER:LINE);
        centered(g,ui(quick?"quick":"manual"),249,10,78,quick?BG:INK);
        if (hit(x,y,249,3,78,23)) tip=ui(quick?"quickHint":"manualHint");
        if (!tip.isEmpty()) {
            g.fill(93,29,327,45,0xff101318);
            caption(g,tip,99,33,222,.7f,INK,false,false);
        }
    }
    private void beam(GuiGraphicsExtractor g,int x,int y) {
        if (!lamp || !viewport(x,y)) return;
        g.enableScissor(LEFT,TOP,W,TOP+VH);
        for (int i=-49;i<50;i++) {
            int radius=(int)Math.sqrt(2500-i*i);
            int tint=(int)(44*(1-Math.abs(i)/52f))<<24;
            g.fill(x-radius,y+i,x+radius,y+i+1,tint|0xffedb6);
        }
        for (int d=-1;d<=1;d+=2) {
            g.fill(x-1,y+d*48-2,x+1,y+d*48+2,AMBER);
            g.fill(x+d*48-2,y-1,x+d*48+2,y+1,AMBER);
        }
        g.disableScissor();
    }
    private void preview(GuiGraphicsExtractor g,float s) {
        int x=Math.round((width-W*s)/2+LEFT*s),y=Math.round((height-H*s)/2+TOP*s);
        Rig show=job!=null && job.seated(phase)?trial:rig;
        if (rig.empty() && dragged!=null) {
            show=new Rig();
            show.insert(dragged.stack);
        }
        int visuals=show.visuals();
        if (secondFirst && show==trial) visuals=(visuals&~(3<<20)) | ((visuals&(3<<20))<<2);
        var frame=new AssemblyRenderer.Frame(x,y,x+Math.round(VW*s),y+Math.round(VH*s),(wiring?320:job==Fitting.CASE_FAN?190:pixels())*s,
            wiring?-1.5707964f:viewYaw,wiring?0:viewPitch,Assembly.preview(show),show.chassis(),visuals,show.canMountCooler()?show.pasteMask():0,
            wiring?-1f/16:lift(),wiring?2f/16:panX,job==Fitting.CASE_FAN?caseSlot:-1,show.visibleCables(),
            panelTicks==0?-1:Math.min(1,(System.nanoTime()-panelStart)/285_000_000f));
        ((AssemblyGuiAccess)g).pixelpc$assemblyGui().addPicturesInPictureState(frame);
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g,int mouseX,int mouseY,float dt) {
        refresh();
        int x=sx(mouseX),y=sy(mouseY);
        float s=scale();
        Row focus=dragged!=null?dragged:rowAt(x,y);
        long now=System.nanoTime();
        if (opened==0) opened=now;
        float remaining=Math.max(0,1-(now-opened)/560_000_000f);
        approach=remaining*remaining*remaining;
        g.fill(0,0,width,height,0xc4050608);
        g.pose().pushMatrix();
        g.pose().translate((width-W*s)/2,(height-H*s)/2).scale(s,s);
        g.fill(0,0,W,H,CARD);
        g.fill(LEFT,TOP,W,TOP+VH,BG);
        for (int i=LEFT+6;i<W;i+=10) for (int j=TOP+6;j<TOP+VH;j+=10)
            g.fill(i,j,i+1,j+1,0xff30343a);
        camera(now);
        preview(g,s);
        beam(g,x,y);
        for (int i=0;i<3;i++) g.fill(8+5*i,i==1?8:i==0?12:10,11+5*i,21,AMBER);
        caption(g,ui("title"),29,10,56,.89f,INK,true,false);
        g.fill(87,10,88,20,LINE);

        int progress=(rig.canMountCooler() && !rig.needsPaste() || !rig.fan(Fan.CPU).isEmpty()?1:0)+Math.min(4,rig.size())+(rig.ready()?1:0)+(rig.fan(Fan.CPU).isEmpty()?0:1);
        if (rig.canFinish() && rig.wired()) progress++;
        caption(g,progress+" / 8",335,11,35,.75f,DIM,false,true);
        for (int i=0;i<8;i++) g.fill(378+i*9,13,385+i*9,16,i<progress?AMBER:LINE);
        centered(g,"×",460,10,22,hit(x,y,460,5,22,21)?RED:INK);
        g.fill(0,29,W,30,LINE);
        g.fill(LEFT-1,30,LEFT,250,LINE);
        if (job!=null) {
            renderJob(g,x,y);
            toolbar(g,x,y);
            g.pose().popMatrix();
            return;
        }
        if (wiring) {
            renderWiring(g,x,y);
            toolbar(g,x,y);
            g.pose().popMatrix();
            return;
        }
        if (desk) {
            renderDesk(g);
            g.pose().popMatrix();
            return;
        }
        sidebar(g,focus,x,y);
        g.fill(335,34,403,52,LINE);
        centered(g,"PSU / POST",335,39,68,AMBER);
        g.fill(149,34,180,52,LINE);
        g.item(new ItemStack(Items.EMERALD),157,35);
        if (rig.canFinish()) {
            g.fill(242,34,332,52,rig.wired()?LINE:AMBER);
            centered(g,ui("cables"),242,39,90,rig.wired()?INK:BG);
        }
        centered(g,tr("reset"),183,39,51,hit(x,y,183,32,51,21)?AMBER:DIM);
        g.fill(406,34,485,52,CARD);
        outline(g,406,34,79,18,LINE);
        centered(g,"−",406,39,18,INK);
        centered(g,Math.round(100*zoom)+"%",424,39,43,DIM);
        centered(g,"+",467,39,18,INK);
        if (rig.empty() && dragged==null) {
            centered(g,tr("case"),200,92,270,AMBER);
        }
        if (focus==null && selected!=null && Rig.syringe(selected.stack)) focus=selected;
        var nearest=nearest(focus,x,y);
        for (var t:targets(focus)) if (viewport(t.x,t.y)) {
            boolean near=t.equals(nearest);
            g.fill(t.x-11,t.y-10,t.x+12,t.y+11,near?AMBER:0xf02a201a);
            outline(g,t.x-12,t.y-11,25,23,AMBER);
            centered(g,t.fan<0?"+":t.fan==Fan.CPU?"CPU":"F"+(t.fan+1),t.x-12,t.y-4,25,near?BG:AMBER);
        }
        g.fill(LEFT,224,W,225,LINE);
        if (!rig.empty()) caption(g,fansOnly?"‹ "+tr("inventory"):tr("fans")+" ›",157,234,115,.76f,hit(x,y,LEFT,225,120,25)?AMBER:DIM,false,false);
        else centered(g,tr("controls"),LEFT,233,VW,DIM);
        if (rig.size()>=2) {
            g.fill(270,227,299,247,BG);
            if (rig.ssd().isEmpty()) centered(g,"M.2",270,233,29,AMBER);
            else g.item(rig.ssd(),276,229);
            outline(g,270,227,29,20,disks || hit(x,y,270,227,29,20)?AMBER:LINE);
        }
        int m=mountAt(x,y);
        for (int i=0;i<=Fan.CPU;i++) if (rig.mountAvailable(i)) {
            int l=mountLeft(i);
            var stack=rig.fan(i);
            g.fill(l,227,l+27,247,BG);
            if (stack.isEmpty()) centered(g,i==Fan.CPU?"CPU":"F"+(i+1),l,233,27,i==Fan.CPU?AMBER:DIM);
            else g.item(stack,l+5,229);
            if (i<Fan.CPU && !stack.isEmpty()) g.fill(l+2,244,l+25,246,rig.intake(i)?0xff67d6f2:AMBER);
            outline(g,l,227,27,20,i==m || focus!=null && Fan.model(focus.stack)>0?AMBER:LINE);
        }
        String status=waiting>0?"...":!notice.isEmpty()?tr(notice):rig.canFinish()?tr("complete"):tr(rig.hint());
        if (rig.empty() && notice.isEmpty() && waiting==0) status=tr("case");
        if (rig.ready() && !rig.canFinish() && waiting==0 && notice.isEmpty()) status=ui("last");
        if (rig.needsPaste() && waiting==0 && notice.isEmpty()) status=rows.stream().anyMatch(row->Rig.syringe(row.stack))?tr("paste"):tr("needSyringe");
        if (rig.canMountCooler() && !rig.needsPaste() && waiting==0 && notice.isEmpty()) status=ui("spread")+" "+rig.coverage()+"% · "+ui("topUp");
        if (rig.dryCooler() && waiting==0 && notice.isEmpty()) status=tr("dryCooler");
        if (panelTicks>0) status=ui("closing");
        if (rig.canFinish() && !rig.wired()) status=quick?ui("quickHint"):cableHint(Cables.missing(rig.required(),rig.cables()));
        if (rig.canFinish() && rig.wired() && !rig.post(true).isEmpty()) status=rig.post(true)+" · "+ui(rig.post(true))+" · PSU / POST";
        if (disks) status=ui(rows.isEmpty()?"needM2":"selectM2");
        if (!rig.ssd().isEmpty() && hit(x,y,270,227,29,20)) status=tr("undo")+" · "+rig.ssd().getHoverName().getString();
        if (m>=0 && m<Fan.CPU && !rig.fan(m).isEmpty())
            status=location(m)+" · "+ui(rig.intake(m)?"intake":"exhaust")+" · "+tr("undo");
        if (dragged!=null) status=tr("drop");
        if (m>=0 && !rig.fan(m).isEmpty()) status=tr("remove");
        g.fill(0,250,W,251,LINE);
        g.fill(10,263,15,268,AMBER);
        caption(g,status,20,262,270,.72f,rig.dryCooler() || rig.needsPaste()?AMBER:INK,true,false);
        g.fill(301,255,372,276,hit(x,y,301,255,71,21)?LINE:BG);
        centered(g,tr("undo"),301,261,71,rig.empty()?DIM:INK);
        boolean enabled=rig.canFinish() && !disks || installable();
        g.fill(377,255,484,276,enabled?AMBER:LINE);
        centered(g,rig.canFinish() && !disks?(rig.wired()?tr("take"):ui(quick?"autoWire":"cables")):selected!=null && Rig.syringe(selected.stack)?tr("applyPaste"):ui("install"),377,261,107,enabled?BG:DIM);
        outline(g,0,0,W,H,LINE);
        toolbar(g,x,y);
        if (dragged!=null) g.item(dragged.stack,x+5,y+4);
        g.pose().popMatrix();
    }
    private int portX(int i) { return CX+Math.round((10-CableMesh.z(rig.chassis(),i))*20); }
    private int portY(int i) { return CY+Math.round((9-CableMesh.y(rig.chassis(),i))*20); }
    private int socketAt(int x,int y) {
        for (int i=0;i<Cables.COUNT;i++) if (Cables.has(rig.required(),i)
                && hit(x,y,portX(i)-29,portY(i)-11,58,22)) return i;
        return -1;
    }
    private void cableAction(int source,int target,int mode) {
        if (waiting!=0 || minecraft.getConnection()==null) return;
        if (Cables.change(rig.cables(),rig.required(),source,target,mode)==rig.cables()) return;
        snapSocket=target;
        snapMode=mode;
        snapTime=System.nanoTime();
        sound(mode==Cables.TOGGLE_TIE?SoundEvents.TRIPWIRE_ATTACH:SoundEvents.ITEM_FRAME_ADD_ITEM,
            mode==Cables.UNPLUG?.9f:1.55f);
        waiting=80;
        ClientPlayNetworking.send(new Assembly.Action(pos,revision,Assembly.CABLE,mode*8+target,source));
    }
    private boolean desk,orders,confirmSale;
    private int tested;
    private String ticket="";
    private void openDesk(boolean work) {
        desk=true;
        orders=work;
        tested=0;
        confirmSale=false;
        ticket="";
        rotate=false;
        dragged=null;
        notice="";
    }
    private boolean customer() { return ticket.startsWith("check") || ticket.startsWith("repair"); }
    String fault() { return customer()?ticket.substring(ticket.length()-3):rig.post(true); }
    private void keycap(GuiGraphicsExtractor g,int x,int y,int w,String label,boolean active) {
        g.fill(x,y,x+w,y+21,active?AMBER:LINE);
        centered(g,label,x,y+6,w,active?BG:INK);
    }
    private int supplySlot(int watts) {
        for (int i=0;i<36;i++) if (Workshop.watts(inventory(i))==watts) return i;
        return -1;
    }
    private void deskClick(int x,int y,int button) {
        if (button==1 || hit(x,y,374,250,108,21) || hit(x,y,460,5,22,21)) {
            desk=false;
            notice="";
            stopEffect();
            return;
        }
        if (button!=0) return;
        if (hit(x,y,10,38,126,21) || hit(x,y,10,64,126,21)) { openDesk(y>=64); return; }
        if (orders) {
            if (customer()) {
                if (tested==0 && hit(x,y,158,223,312,21)) tested=1;
                else if (tested>20) for (int i=0;i<Cables.COUNT;i++)
                    if (hit(x,y,158+(i%4)*79,168+i/4*26,75,21)) send(Assembly.ORDER,10+i,ItemStack.EMPTY);
            } else {
                for (int i=0;i<3;i++) if (hit(x,y,158,75+i*46,312,21)) {
                    if (i==2 && !confirmSale) { confirmSale=true; return; }
                    send(Assembly.ORDER,i,ItemStack.EMPTY);
                    confirmSale=false;
                }
            }
            return;
        }
        if (hit(x,y,158,223,312,21)) { tested=1; return; }
        if (rig.size()<2) return;
        if (!rig.supply().isEmpty()) {
            if (hit(x,y,10,173,126,21)) send(Assembly.REMOVE_PSU,0,ItemStack.EMPTY);
        } else for (int i=0;i<2;i++) if (hit(x,y,10,173+i*26,126,21)) {
            int slot=supplySlot(i==0?450:750);
            if (slot>=0) { desk=false; send(slot,-1,inventory(slot)); }
        }
    }
    private void renderDesk(GuiGraphicsExtractor g) {
        int green=0xff79e6bc;
        g.fill(0,30,W,H,CARD);
        g.fill(145,30,W,249,BG);
        keycap(g,10,38,126,"PSU / POST",!orders);
        keycap(g,10,64,126,ui("orders"),orders);
        keycap(g,374,250,108,ui("backBench"),false);
        caption(g,waiting>0?"...":orders?ui("payInfo"):ui("rewire"),11,257,354,.73f,DIM,false,false);
        if (orders) {
            g.item(new ItemStack(Items.EMERALD),12,104);
            caption(g,"1 / 3 / 24",36,108,98,.86f,green,true,false);
            caption(g,ui("cooldown"),10,137,126,.7f,DIM,false,false);
            if (!customer()) {
                caption(g,ui("orders"),158,47,302,1.1f,INK,true,false);
                for (int i=0;i<3;i++) {
                    int top=75+i*46;
                    keycap(g,158,top,312,ui(i==2 && confirmSale?"sellSure":"order"+i),i==2 && confirmSale);
                    caption(g,ui("brief"+i),159,top+26,311,.68f,DIM,false,false);
                }
                if (!ticket.isEmpty()) caption(g,ui(ticket),158,224,312,.77f,ticket.startsWith("paid")?green:RED,true,false);
                return;
            }
        } else {
            caption(g,"ORBIT  /  PSU",10,101,126,.86f,INK,true,false);
            caption(g,rig.empty()?"—":rig.watts()+" W",10,120,126,1.1f,AMBER,true,false);
            caption(g,ui(rig.size()<2?"boardFirst":"fromBag"),10,149,126,.67f,DIM,false,false);
            if (rig.size()>=2) {
                if (rig.supply().isEmpty()) for (int i=0;i<2;i++) {
                    int w=i==0?450:750;
                    boolean ok=supplySlot(w)>=0;
                    keycap(g,10,173+i*26,126,(ok?"+ ":"— ")+w+" W",ok);
                } else keycap(g,10,173,126,tr("undo")+" PSU",false);
            }
        }
        String code=fault();
        boolean done=tested>20, ok=code.isEmpty();
        int edge=done?(ok?green:RED):AMBER;
        g.fill(158,42,470,157,0xff0c1c22);
        outline(g,158,42,312,115,LINE);
        g.fill(168,54,174,60,edge);
        caption(g,"ORBIT   /   "+(orders?"SERVICE":"POST"),182,53,160,.85f,INK,true,false);
        if (!orders && !rig.empty()) caption(g,rig.demand(0,0)+" → "+rig.demand(100,100)+" W",330,53,129,.76f,INK,false,true);
        caption(g,tested==0?ui("standby"):!done?"POST  ...":ok?"POST  OK":code,169,77,280,1.32f,edge,true,false);
        if (done) caption(g,ui(ok?"passed":orders?"symptom"+code:code),169,102,287,.8f,edge,true,false);
        for (int i=0;i<5;i++) {
            int l=169+i*58;
            String id=new String[]{"CPU","RAM","GPU","FAN","PSU"}[i];
            boolean bad=done && !ok && i==switch(code.charAt(0)) { case 'M' -> 1; case 'V' -> 2; case 'F' -> 3; case 'P' -> 4; default -> 0; };
            g.fill(l,125,l+51,128,tested<4*(i+1)?LINE:bad?RED:green);
            centered(g,id,l,134,51,DIM);
        }
        if (orders && done) {
            for (int i=0;i<Cables.COUNT;i++) keycap(g,158+i%4*79,168+i/4*26,75,CableMesh.NAME[i],false);
            caption(g,ui(ticket.startsWith("check")?"identify":"fix"),158,227,315,.8f,AMBER,true,false);
        } else {
            if (!orders) {
                for (int i=0;i<=Fan.CPU;i++) {
                    int x=181+i*53,y=183;
                    boolean present=!rig.fan(i).isEmpty();
                    boolean spins=tested>0 && present && Cables.has(rig.cables(),i==Fan.CPU?Cables.CPU:Cables.SYS)
                        && Cables.has(rig.cables(),Cables.ATX) && !code.equals("P06");
                    g.pose().pushMatrix();
                    g.pose().translate(x,y).rotate(spins?ticks*.22f:0);
                    for (int b=0;b<4;b++) {
                        g.fill(1,-4,12,2,!present?LINE:spins?green:DIM);
                        g.pose().rotate(1.5707964f);
                    }
                    g.pose().popMatrix();
                    centered(g,i==Fan.CPU?"CPU":"F"+(i+1),x-20,201,40,present?INK:DIM);
                }
            }
            keycap(g,158,223,312,ui(tested==0?"connectMonitor":"retest"),tested==0);
        }
    }
    private void renderWiring(GuiGraphicsExtractor g,int x,int y) {
        int mask=rig.cables(),required=rig.required(),hover=socketAt(x,y);
        int missing=Cables.missing(required,mask);
        if (missing>=0 && quick) {
            g.fill(6,33,96,51,autoWire?LINE:AMBER);
            centered(g,autoWire?ui("cancel"):ui("autoWire"),6,38,90,autoWire?INK:BG);
        } else caption(g,ui("cables"),9,39,84,.85f,INK,true,false);
        int row=hit(x,y,6,55,133,189)?(y-55)/27:-1;
        int trace=plug<0 && !autoWire && row>=0 && Cables.has(mask,row) && Cables.has(required,row)?row:-1;
        int guide=plug>=0?plug:trace>=0?trace:missing;
        caption(g,Integer.bitCount(mask&required)+" / "+Integer.bitCount(required),97,39,40,.76f,AMBER,true,true);
        for (int i=0;i<Cables.COUNT;i++) {
            int top=55+27*i,color=CableMesh.COLOR[i];
            boolean active=Cables.has(required,i),connected=Cables.has(mask,i);
            boolean tied=Cables.has(mask,i+Cables.TIE);
            g.fill(6,top,139,top+24,i==plug?0xff384456:BG);
            g.fill(6,top,9,top+24,active?color:LINE);
            caption(g,CableMesh.NAME[i],15,top+4,87,.75f,active?INK:DIM,true,false);
            caption(g,!active?ui("noFans"):!connected?ui("unplugged"):
                ui(Cables.has(mask,i+Cables.REAR)?"rearRoute":"frontRoute"),15,top+14,86,.57f,connected?color:DIM,false,false);
            if (!active) continue;
            if (connected) {
                int edge=tied?0xff80d9ae:hit(x,y,106,top,32,24)?INK:DIM;
                outline(g,108,top+3,28,18,edge);
                g.fill(113,top+11,131,top+13,edge);
                outline(g,119,top+7,6,10,edge);
                if (tied) g.fill(120,top+8,124,top+16,edge);
            } else {
                g.fill(110,top+8,126,top+16,color);
                for (int p=0;p<3;p++) g.fill(126,top+8+3*p,132,top+10+3*p,INK);
            }
            if (trace>=0) {
                if (trace==i) outline(g,6,top,133,24,color);
                continue;
            }
            int px=portX(i),py=portY(i);
            if (snapSocket==i) {
                float f=(System.nanoTime()-snapTime)/240_000_000f;
                if (f<1) {
                    int margin=(int)(7*(1-f));
                    px-=margin;
                    outline(g,px-31-margin,py-12-margin,62+2*margin,24+2*margin,color);
                }
            }
            g.fill(px-29,py-10,px+29,py+10,0xf4151a21);
            outline(g,px-29,py-10,58,20,i==hover && plug>=0 && plug!=i?RED:plug==i?INK:color);
            if (guide==i) {
                int edge=plug>=0?INK:color;
                outline(g,6,top,133,24,edge);
                outline(g,px-31,py-12,62,24,edge);
                if (plug>=0) {
                    outline(g,px-33,py-14,66,28,color);
                    for (int k=0;k<5;k++) g.fill(px-39-k,py-k,px-38-k,py+k+1,INK);
                }
            }
            if (connected) g.fill(px-26,py-6,px-23,py+6,color);
            caption(g,CableMesh.NAME[i],px-20,py-4,46,.73f,connected?color:INK,false,false);
            if (plug>=0 && i!=plug && i!=hover) g.fill(px-29,py-10,px+29,py+10,0x990e141b);
        }
        if (trace>=0) traceCable(g,trace,mask);
        else if (plug>=0) {
            int sy=67+27*plug;
            if (leadHeld) drawLead(g,plug,120,sy,x,y);
            else {
                int dx=portX(plug)-164,dy=portY(plug)-sy;
                for (int k=0;k<dx;k+=8) {
                    int v=sy+dy*k/dx;
                    g.fill(142+k,v-1,146+k,v+1,CableMesh.COLOR[plug]);
                }
            }
        }
        else if (snapSocket>=0 && snapMode!=Cables.TOGGLE_TIE) {
            float t=(System.nanoTime()-snapTime)/180_000_000f;
            if (t<1) {
                int i=snapSocket,px=portX(i),py=portY(i);
                float slide=1-(1-t)*(1-t);
                int sx=120+Math.round((px-120)*slide),sy=67+27*i+Math.round((py-67-27*i)*slide);
                if (snapMode==Cables.UNPLUG) drawLead(g,i,px,py,sx,sy);
                else drawLead(g,i,sx,sy,px,py);
            }
        }
        int blocked=Cables.obstruction(mask);
        caption(g,ui("blocked")+" "+blocked+"%",156,232,133,.7f,blocked==0?0xff80d9ae:AMBER,true,false);
        String hint=trace>=0?ui(Cables.has(mask,trace+Cables.REAR)?"hiddenSpan":"frontRoute"):autoWire?ui("autoWire")+" · "+ui(rear?"rearRoute":"frontRoute"):
            wrongPort && plug>=0?ui("wrongPort")+" · "+CableMesh.NAME[plug]:
            plug>=0?ui("clickPort")+" "+CableMesh.NAME[plug]:missing>=0?cableHint(missing):"OK · "+ui("tieHelp");
        caption(g,hint,291,232,192,.68f,wrongPort?RED:guide>=0?CableMesh.COLOR[guide]:0xff80d9ae,true,false);
        for (int i=0;i<2;i++) {
            int l=7+96*i;
            boolean selected=rear==(i==1);
            g.fill(l,255,l+92,276,selected?AMBER:LINE);
            centered(g,ui(i==1?"rearRoute":"frontRoute"),l,261,92,selected?BG:INK);
        }
        caption(g,plug>=0?ui("cancelLead"):hover>=0 && Cables.has(mask,hover)?ui("unplug"):ui("wireDrag"),202,262,166,.68f,INK,false,false);
        g.fill(377,255,484,276,rig.wired()?AMBER:LINE);
        centered(g,ui("backBench"),377,261,107,rig.wired()?BG:INK);
        outline(g,0,0,W,H,LINE);
    }
    // Use the same side projection and 3D path as the installed cable.
    private void traceCable(GuiGraphicsExtractor g,int i,int mask) {
        var run=CableMesh.route(rig.chassis(),i,Cables.has(mask,i+Cables.REAR),Cables.has(mask,i+Cables.TIE),rig.visuals());
        int color=CableMesh.COLOR[i];
        g.fill(LEFT,TOP,W,225,0x98070d12);
        var pts=run.points();
        for (int k=1;k<pts.length;k++) {
            var a=pts[k-1];
            var b=pts[k];
            int ax=CX+Math.round((10-a.z)*20),ay=CY+Math.round((9-a.y)*20);
            int bx=CX+Math.round((10-b.z)*20),by=CY+Math.round((9-b.y)*20);
            int steps=Math.max(1,Math.max(Math.abs(bx-ax),Math.abs(by-ay)));
            boolean hidden=k-1==run.hidden();
            for (int n=0;n<=steps;n++) {
                if (hidden && n%9>=5) continue;
                int u=ax+(bx-ax)*n/steps,v=ay+(by-ay)*n/steps;
                g.fill(u-1,v-1,u+2,v+2,hidden?INK:color);
            }
        }
        for (int k=0;k<pts.length;k++) {
            boolean end=k==0 || k==pts.length-1;
            if (!end && (run.hidden()<0 || k!=run.hidden() && k!=run.hidden()+1)) continue;
            int u=CX+Math.round((10-pts[k].z)*20),v=CY+Math.round((9-pts[k].y)*20);
            int radius=end?7:3;
            g.fill(u-radius,v-radius,u+radius+1,v+radius+1,end?color:BG);
            outline(g,u-radius,v-radius,radius*2+1,radius*2+1,INK);
            if (end) centered(g,k==0?"1":"2",u-6,v-4,13,BG);
        }
        String from=i<=Cables.SATA?"PSU":ui(i==Cables.CPU?"coolerLead":i==Cables.SYS?"caseLead":"buttonLead");
        String to=i==Cables.GPU?"GPU":i==Cables.SATA?"SATA":ui("boardLead");
        caption(g,"1  "+from+"   →   2  "+to+"  /  "+CableMesh.NAME[i],158,211,320,.79f,color,true,false);
    }
    private void drawLead(GuiGraphicsExtractor g,int i,int x0,int y0,int x,int y) {
        int dx=x-x0,dy=y-y0,n=Math.max(1,Math.min(500,Math.max(Math.abs(dx),Math.abs(dy))));
        int sag=Math.min(32,n);
        for (int k=0;k<=n;k++) {
            int u=x0+dx*k/n,v=y0+dy*k/n+sag*k*(n-k)/(n*n);
            g.fill(u-1,v-1,u+2,v+2,CableMesh.COLOR[i]);
        }
        g.fill(x-6,y-4,x+6,y+4,INK);
    }
    private void joinLead(int target) {
        leadHeld=false;
        wrongPort=target!=plug;
        if (wrongPort) return;
        cableAction(plug,target,rear?Cables.REAR_ROUTE:Cables.FRONT_ROUTE);
        plug=-1;
    }
    private void openWiring() {
        leadHeld=false;
        snapSocket=-1;
        wiring=true;
        wrongPort=rotate=false;
        plug=-1;
        dragged=null;
    }
    private boolean installable() {
        return selected!=null && (Fan.model(selected.stack)==0 ||
            rig.mountAvailable(Fan.CPU) && rig.fan(Fan.CPU).isEmpty());
    }
    private void panel(boolean build,boolean fans) {
        disks=false;
        installed=build;
        fansOnly=fans;
        chosen=-1;
        offset=0;
        refresh();
    }
    @Override public boolean mouseClicked(MouseButtonEvent e,boolean twice) {
        int x=sx(e.x()),y=sy(e.y());
        if (panelTicks>0) {
            if (e.button()==1) { panelTicks=0; stopEffect(); }
            return true;
        }
        if (desk) {
            if (waiting==0) deskClick(x,y,e.button());
            return true;
        }
        if (job==null && !wiring && waiting==0 && e.button()==0 && (hit(x,y,335,34,68,18) || hit(x,y,149,34,31,18))) {
            openDesk(x<180);
            return true;
        }
        if (e.button()==0 && toolClick(x,y)) return true;
        if (wiring) {
            if (autoWire && e.button()==1) { autoWire=false; stopEffect(); return true; }
            if (waiting>0) return true;
            wrongPort=leadHeld=false;
            if (e.button()==1 && plug>=0) { plug=-1; return true; }
            if (hit(x,y,460,5,22,21)) onClose();
            else if (e.button()==1 || hit(x,y,377,255,107,21)) {
                plug=-1;
                wiring=autoWire=false;
                stopEffect();
            } else if (quick && !rig.wired() && hit(x,y,6,33,90,18)) {
                plug=-1;
                autoWire=!autoWire;
            } else if (hit(x,y,7,255,188,21)) {
                rear=x>=103;
            } else if (hit(x,y,6,55,133,189)) {
                int i=(y-55)/27;
                if (!Cables.has(rig.required(),i)) return true;
                autoWire=false;
                if (x>=106 && Cables.has(rig.cables(),i)) {
                    plug=-1;
                    cableAction(i,i,Cables.TOGGLE_TIE);
                } else {
                    plug=i;
                    leadHeld=true;
                }
            } else {
                autoWire=false;
                int target=socketAt(x,y);
                if (target<0) plug=-1;
                else if (plug>=0) joinLead(target);
                else if (Cables.has(rig.cables(),target)) cableAction(target,target,Cables.UNPLUG);
                else plug=target;
            }
            return true;
        }
        if (job!=null) {
            if (waiting>0) return true;
            if (e.button()==1 || hit(x,y,377,255,107,21)) { endJob(); return true; }
            if (hit(x,y,460,5,22,21)) { onClose(); return true; }
            if (quick && job!=Fitting.DOTS) return true;
            if (chooseDimm() && e.button()==0 && hit(x,y,9,255,142,21)) {
                boolean second=x>=82;
                if (secondFirst!=second) {
                    secondFirst=second;
                    phase=0;
                    lastPoint=-1;
                    focusZ=(second?9.06f:9.75f)+(rig.chassis()==2?0:-.86f);
                    sound(SoundEvents.TRIPWIRE_ATTACH,second?.8f:1.4f);
                }
                return true;
            }
            if (job==Fitting.CASE_FAN && e.button()==0 && hit(x,y,9,255,176,21)) {
                boolean intake=x<99;
                if (trial.intake(caseSlot)!=intake) {
                    trial.mountFan(caseSlot,part.stack,intake!=Fan.intake(rig.chassis(),caseSlot,0));
                    phase=0;
                    lastPoint=-1;
                    sound(SoundEvents.BUNDLE_INSERT,1.4f);
                }
                return true;
            }
            if (job==Fitting.DOTS) { pasteClick(x,y); return true; }
            if (e.button()==0 && !operate(x,y) && job!=Fitting.M2 && job!=Fitting.CASE_FAN && viewport(x,y)) rotate=true;
            return true;
        }
        if (e.button()==1 && rig.canMountCooler() && waiting==0 && viewport(x,y)) {
            for (int i=0;i<36;i++) if (Rig.syringe(inventory(i))) {
                var row=new Row(i,inventory(i));
                if (nearest(row,x,y)!=null) send(i,Fan.CPU,row.stack);
                return true;
            }
            notice="needSyringe";
            return true;
        }
        if (e.button()!=0) return false;
        notice="";
        if (hit(x,y,460,5,22,21)) onClose();
        else if (waiting==0 && rig.canFinish() && hit(x,y,242,34,90,18)) openWiring();
        else if (hit(x,y,183,32,51,21)) { yaw=-1.29f; pitch=.24f; zoom=1; }
        else if (hit(x,y,406,34,79,18)) {
            zoom=x<424?Math.max(.55f,zoom/1.14f):x>=467?Math.min(2.4f,zoom*1.14f):1;
        }
        else if (hit(x,y,5,32,135,20) && !rig.empty()) panel(!showBuild && !fansOnly && !disks,false);
        else if (waiting==0 && rig.size()>=2 && hit(x,y,270,227,29,20)) {
            if (!rig.ssd().isEmpty()) send(Assembly.REMOVE_SSD,-1,ItemStack.EMPTY);
            else {
                boolean open=!disks;
                panel(false,false);
                disks=open;
                refresh();
            }
        }
        else if (hit(x,y,LEFT,225,120,25) && !rig.empty()) panel(false,!fansOnly);
        else if (viewport(x,y)) rotate=true;
        else if (waiting==0) {
            int m=mountAt(x,y);
            if (m>=0 && !rig.fan(m).isEmpty()) send(Assembly.REMOVE,m,ItemStack.EMPTY);
            else if (!rig.empty() && hit(x,y,301,255,71,21)) send(Assembly.UNDO,-1,ItemStack.EMPTY);
            else if (m>=0) {
                if (selected!=null && (Fan.model(selected.stack)>0 && chosen==selected.slot || m==Fan.CPU && Rig.syringe(selected.stack)))
                    send(selected.slot,m,selected.stack);
                else panel(false,true);
            } else if (hit(x,y,377,255,107,21)) {
                if (rig.canFinish() && !disks && !rig.wired()) {
                    openWiring();
                    autoWire=quick;
                    if (quick) rear=true;
                }
                else if (rig.canFinish() && !disks) {
                    if (!rig.post(false).isEmpty()) { openDesk(false); tested=1; return true; }
                    panelTicks=7;
                    panelStart=System.nanoTime();
                    sound(SoundEvents.IRON_TRAPDOOR_CLOSE,1.2f);
                }
                else if (installable()) send(selected.slot,Fan.model(selected.stack)>0?Fan.CPU:-1,selected.stack);
            }
            else {
                Row row=rowAt(x,y);
                if (row!=null) { dragged=row; chosen=row.slot; }
            }
        }
        return true;
    }
    @Override public boolean mouseDragged(MouseButtonEvent e,double dx,double dy) {
        if (rotate && job!=null) {
            turn=Math.clamp(turn+(float)(dx/scale()*.009),-.52f,.52f);
            tilt=Math.clamp(tilt+(float)(dy/scale()*.009),-.38f,.38f);
        } else if (rotate) {
            yaw+=(float)(dx/scale()*.016);
            pitch=Math.clamp(pitch+(float)(dy/scale()*.016),-1.48f,1.48f);
        }
        return true;
    }
    @Override public boolean mouseReleased(MouseButtonEvent e) {
        if (e.button()!=0) return false;
        rotate=false;
        if (wiring) {
            if (leadHeld && plug>=0) {
                leadHeld=false;
                int target=socketAt(sx(e.x()),sy(e.y()));
                if (target>=0) joinLead(target);
            }
            return true;
        }
        if (dragged!=null) {
            int x=sx(e.x()),y=sy(e.y());
            Target t=nearest(dragged,x,y);
            int m=mountAt(x,y);
            if (m>=0 && (Fan.model(dragged.stack)>0 || m==Fan.CPU && Rig.syringe(dragged.stack))) send(dragged.slot,m,dragged.stack);
            else if (t!=null) send(dragged.slot,t.fan,dragged.stack);
            dragged=null;
        }
        return true;
    }
    @Override public boolean mouseScrolled(double x,double y,double h,double v) {
        if (wiring || desk) return true;
        if (job!=null) {
            if (job==Fitting.DOTS || quick) return true;
            if (driving() && v!=0 && operate(sx(x),sy(y))) return true;
            if (job==Fitting.M2 || job==Fitting.CASE_FAN) return true;
            if (viewport(sx(x),sy(y))) detailZoom=Math.clamp((float)(detailZoom*Math.pow(1.1,v)),.68f,1.12f);
            return true;
        }
        if (viewport(sx(x),sy(y))) zoom=Math.clamp((float)(zoom*Math.pow(1.14,v)),.55f,2.4f);
        else {
            offset=Math.clamp(offset-(int)Math.signum(v),0,Math.max(0,rows.size()-VISIBLE));
            if (selected!=null && !rows.subList(offset,Math.min(offset+VISIBLE,rows.size())).contains(selected))
                chosen=rows.get(offset).slot;
        }
        return true;
    }
}
