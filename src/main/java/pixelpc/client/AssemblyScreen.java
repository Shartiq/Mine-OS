package pixelpc.client;

import java.util.*;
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
    private boolean fansOnly;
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
        revision=view.revision();
        rig=Rig.load(view.contents());
        notice=switch(view.status()) { case "open","" -> ""; default -> view.status(); };
        waiting=0;
        dragged=null;
        offset=0;
        chosen=-1;
        fansOnly=false;
        if (rig.empty()) installed=false;
    }
    protected ItemStack inventory(int i) { return minecraft.player.getInventory().getItem(i); }
    private void refresh() {
        rows.clear();
        boolean fans=fansOnly || rig.ready();
        for (int i=0;i<36;i++) {
            var stack=inventory(i);
            if (Rig.syringe(stack) && rig.needsPaste() && (rows.isEmpty() || !Rig.syringe(rows.getFirst().stack))) rows.addFirst(new Row(i,stack.copy()));
            else if (!stack.isEmpty() && !Rig.syringe(stack) && (Fan.model(stack)>0)==fans && Rig.supported(stack) && rig.fits(stack))
                rows.add(new Row(i,stack.copy()));
        }
        showBuild=installed || rig.canFinish() && rows.isEmpty() && !fansOnly;
        if (showBuild) {
            rows.clear();
            for (int i=0;i<rig.size();i++) rows.add(new Row(i,rig.component(i)));
            for (int i=0;i<=Fan.CPU;i++) if (rig.mountAvailable(i) && !rig.fan(i).isEmpty())
                rows.add(new Row(6+i,rig.fan(i)));
        }
        category=showBuild?tr("installed"):rig.needsPaste() && !fans && !rows.isEmpty() && Rig.syringe(rows.getFirst().stack)?tr("pasteTitle"):fans?(!rig.fan(Fan.CPU).isEmpty() || !rig.mountAvailable(Fan.CPU)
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
        if (waiting>0 && --waiting==0) notice="changed";
        if (++ticks%20==0 && waiting==0) send(Assembly.SYNC,-1,ItemStack.EMPTY);
    }
    private void send(int slot,int mount,ItemStack stack) {
        if (waiting>0 || minecraft.getConnection()==null) return;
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
        if (!rig.empty()) caption(g,showBuild || fansOnly?tr("inventory"):tr("installed"),94,41,43,.54f,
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
            detail+=row.stack.getCount()+" "+ui("units");
            if (showBuild && row.slot>=6) detail=(row.slot==6+Fan.CPU?"CPU":"F"+(row.slot-5))+" · "+detail;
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
    private float pixels() { return 146*zoom*(1-.49f*approach); }
    private float lift() { return rig.empty() && dragged==null ? .34f : .039f+.22f*approach; }
    private record Target(int x,int y,int fan) {}
    private Target project(float x,float y,float z,int fan) {
        var p=new Vector3f(x-8,y-8,z-8).rotateY(yaw).rotateX(pitch).mul(pixels()/16);
        return new Target(Math.round(LEFT+VW*.5f+p.x),Math.round(TOP+VH*.5f-p.y-pixels()*lift()),fan);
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
    private void preview(GuiGraphicsExtractor g,float s) {
        int x=Math.round((width-W*s)/2+LEFT*s),y=Math.round((height-H*s)/2+TOP*s);
        Rig show=rig;
        if (rig.empty() && dragged!=null) {
            show=new Rig();
            show.insert(dragged.stack);
        }
        var frame=new AssemblyRenderer.Frame(x,y,x+Math.round(VW*s),y+Math.round(VH*s),pixels()*s,
            yaw,pitch,Assembly.preview(show),show.chassis(),show.visuals(),lift());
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
        preview(g,s);
        for (int i=0;i<3;i++) g.fill(8+5*i,i==1?8:i==0?12:10,11+5*i,21,AMBER);
        caption(g,ui("title"),29,10,56,.89f,INK,true,false);
        g.fill(87,10,88,20,LINE);
        caption(g,rig.empty()?Component.translatable("block.pixelpc.assembly_bench").getString():title(rig.component(0)),98,11,206,.73f,DIM,false,false);
        int progress=(rig.canMountCooler() && !rig.needsPaste() || !rig.fan(Fan.CPU).isEmpty()?1:0)+Math.min(4,rig.size())+(rig.ready()?1:0)+(rig.fan(Fan.CPU).isEmpty()?0:1);
        caption(g,progress+" / 7",344,11,35,.75f,DIM,false,true);
        for (int i=0;i<7;i++) g.fill(382+i*10,13,390+i*10,16,i<progress?AMBER:LINE);
        centered(g,"×",460,10,22,hit(x,y,460,5,22,21)?RED:INK);
        g.fill(0,29,W,30,LINE);
        g.fill(LEFT-1,30,LEFT,250,LINE);
        sidebar(g,focus,x,y);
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
        int m=mountAt(x,y);
        for (int i=0;i<=Fan.CPU;i++) if (rig.mountAvailable(i)) {
            int l=mountLeft(i);
            var stack=rig.fan(i);
            g.fill(l,227,l+27,247,BG);
            if (stack.isEmpty()) centered(g,i==Fan.CPU?"CPU":"F"+(i+1),l,233,27,i==Fan.CPU?AMBER:DIM);
            else g.item(stack,l+5,229);
            outline(g,l,227,27,20,i==m || focus!=null && Fan.model(focus.stack)>0?AMBER:LINE);
        }
        String status=waiting>0?"...":!notice.isEmpty()?tr(notice):rig.canFinish()?tr("complete"):tr(rig.hint());
        if (rig.empty() && notice.isEmpty() && waiting==0) status=tr("case");
        if (rig.ready() && !rig.canFinish() && waiting==0 && notice.isEmpty()) status=ui("last");
        if (rig.needsPaste() && waiting==0 && notice.isEmpty()) status=rows.stream().anyMatch(row->Rig.syringe(row.stack))?tr("paste"):tr("needSyringe");
        if (rig.canMountCooler() && !rig.needsPaste() && waiting==0 && notice.isEmpty()) status=tr("pasteDone");
        if (rig.dryCooler() && waiting==0 && notice.isEmpty()) status=tr("dryCooler");
        if (dragged!=null) status=tr("drop");
        if (m>=0 && !rig.fan(m).isEmpty()) status=tr("remove");
        g.fill(0,250,W,251,LINE);
        g.fill(10,263,15,268,AMBER);
        caption(g,status,20,262,270,.72f,rig.dryCooler() || rig.needsPaste()?AMBER:INK,true,false);
        g.fill(301,255,372,276,hit(x,y,301,255,71,21)?LINE:BG);
        centered(g,tr("undo"),301,261,71,rig.empty()?DIM:INK);
        boolean enabled=rig.canFinish() || installable();
        g.fill(377,255,484,276,enabled?AMBER:LINE);
        centered(g,rig.canFinish()?tr("take"):selected!=null && Rig.syringe(selected.stack)?tr("applyPaste"):ui("install"),377,261,107,enabled?BG:DIM);
        outline(g,0,0,W,H,LINE);
        if (dragged!=null) g.item(dragged.stack,x+5,y+4);
        g.pose().popMatrix();
    }
    private boolean installable() {
        return selected!=null && (Fan.model(selected.stack)==0 ||
            rig.mountAvailable(Fan.CPU) && rig.fan(Fan.CPU).isEmpty());
    }
    private void panel(boolean build,boolean fans) {
        installed=build;
        fansOnly=fans;
        chosen=-1;
        offset=0;
        refresh();
    }
    @Override public boolean mouseClicked(MouseButtonEvent e,boolean twice) {
        int x=sx(e.x()),y=sy(e.y());
        if (e.button()==1 && rig.needsPaste() && waiting==0 && viewport(x,y)) {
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
        else if (hit(x,y,183,32,51,21)) { yaw=-1.29f; pitch=.24f; zoom=1; }
        else if (hit(x,y,406,34,79,18)) {
            zoom=x<424?Math.max(.55f,zoom/1.14f):x>=467?Math.min(2.4f,zoom*1.14f):1;
        }
        else if (hit(x,y,5,32,135,20) && !rig.empty()) panel(!showBuild && !fansOnly,false);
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
                if (rig.canFinish()) send(Assembly.FINISH,-1,ItemStack.EMPTY);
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
        if (rotate) {
            yaw+=(float)(dx/scale()*.016);
            pitch=Math.clamp(pitch+(float)(dy/scale()*.016),-1.48f,1.48f);
        }
        return true;
    }
    @Override public boolean mouseReleased(MouseButtonEvent e) {
        if (e.button()!=0) return false;
        rotate=false;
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
        if (viewport(sx(x),sy(y))) zoom=Math.clamp((float)(zoom*Math.pow(1.14,v)),.55f,2.4f);
        else {
            offset=Math.clamp(offset-(int)Math.signum(v),0,Math.max(0,rows.size()-VISIBLE));
            if (selected!=null && !rows.subList(offset,Math.min(offset+VISIBLE,rows.size())).contains(selected))
                chosen=rows.get(offset).slot;
        }
        return true;
    }
}
