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
    private static final int LEFT=177,TOP=30,VW=W-LEFT,VH=195,ROW=26,FIRST=56;
    private static final net.minecraft.network.chat.FontDescription FACE=
        new net.minecraft.network.chat.FontDescription.Resource(Identifier.fromNamespaceAndPath("pixelpc","workshop"));
    private long opened;
    private float approach;
    private final BlockPos pos;
    private UUID revision;
    protected Rig rig;
    private record Row(int slot,ItemStack stack,boolean compatible) {}
    private final List<Row> rows=new ArrayList<>();
    private Row dragged;
    private int offset,ticks,waiting;
    private boolean rotate,installed,showBuild;
    private float yaw=-1.29f,pitch=.24f,zoom=1;
    private String notice="";
    private static final int VISIBLE=6;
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
        if (rig.empty()) installed=false;
    }
    protected ItemStack inventory(int i) { return minecraft.player.getInventory().getItem(i); }
    private void refresh() {
        rows.clear();
        for (int i=0;i<36;i++) {
            var stack=inventory(i);
            if (!stack.isEmpty() && Rig.supported(stack)) rows.add(new Row(i,stack.copy(),rig.fits(stack)));
        }
        rows.sort(Comparator.comparing(Row::compatible).reversed());
        showBuild=installed || rows.isEmpty() && !rig.empty();
        if (showBuild) {
            rows.clear();
            for (int i=0;i<rig.size();i++) rows.add(new Row(i,rig.component(i),true));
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
        text(g,str,x+2,y,w-4,color,true);
    }
    private void partName(GuiGraphicsExtractor g,ItemStack stack,int x,int y,int max,int color) {
        String name=stack.getHoverName().getString().replace("Mine Core ","");
        int orbit=name.indexOf("Orbit ");
        if (orbit>0) name=name.substring(orbit);
        float ratio=Math.clamp((float)max/Math.max(1,font.width(type(name))),.77f,.92f);
        g.pose().pushMatrix();
        g.pose().translate(x,y+4*(1-ratio)).scale(ratio,ratio);
        label(g,name,0,0,(int)Math.ceil(max/ratio),color);
        g.pose().popMatrix();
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
        if (row==null || !row.compatible) return List.of();
        int c=rig.chassis();
        if (Fan.model(row.stack)!=0) {
            var result=new ArrayList<Target>();
            for (int i=0;i<=Fan.CPU;i++) if (rig.mountAvailable(i)) {
                var m=Fan.mount(c,i);
                result.add(project(m.x(),m.y(),m.z(),i));
            }
            return result;
        }
        boolean classic=c==1;
        float dy=c==0?-.55f:0,dz=c==0?-.86f:0;
        return List.of(switch(rig.stage()) {
            case 0 -> project(8,8,8,-1);
            case 1 -> project(6,9,10,-1);
            case 2 -> project(6.4f,classic?10.66f:10.99f+dy,classic?11.08f:12+dz,-1);
            default -> rig.graphics(row.stack)
                ?project(8,classic?6.5f:6.72f+dy,11,-1)
                :project(7.65f,10.8f+dy,classic?(rig.stage()==3?7.52f:8.5f):(rig.stage()==3?9.75f:9.06f)+dz,-1);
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
        if (showBuild || !hit(x,y,7,FIRST,162,VISIBLE*ROW)) return null;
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
        if (rig.empty() && dragged!=null && dragged.compatible) {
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
        for (int i=0;i<3;i++) g.fill(10+6*i,i==1?7:i==0?12:10,14+6*i,22,AMBER);
        label(g,"PC ASSEMBLY",35,10,88,INK);
        g.fill(114,8,115,21,LINE);
        label(g,rig.empty()?Component.translatable("block.pixelpc.assembly_bench").getString():rig.component(0).getHoverName().getString(),126,10,206,DIM);
        int progress=Math.min(4,rig.size())+(rig.ready()?1:0)+(rig.fan(Fan.CPU).isEmpty()?0:1);
        label(g,progress+" / 6",344,10,42,DIM);
        for (int i=0;i<6;i++) g.fill(382+i*12,13,391+i*12,16,i<progress?AMBER:LINE);
        centered(g,"×",460,10,22,hit(x,y,460,5,22,21)?RED:INK);
        g.fill(0,29,W,30,LINE);
        g.fill(LEFT-1,30,LEFT,250,LINE);
        centered(g,tr("inventory"),5,38,83,showBuild?DIM:INK);
        centered(g,tr("installed"),88,38,83,showBuild?INK:DIM);
        int tab=showBuild?88:5;
        g.fill(tab,50,tab+83,52,AMBER);
        for (int i=0;i<VISIBLE && offset+i<rows.size();i++) {
            var row=rows.get(offset+i);
            int top=FIRST+i*ROW;
            boolean hover=focus!=null && focus.slot==row.slot;
            g.fill(7,top,169,top+23,hover?0xff35291f:BG);
            outline(g,7,top,162,23,hover?(row.compatible?AMBER:RED):LINE);
            g.item(row.stack,11,top+3);
            partName(g,row.stack,31,top+7,117,row.compatible?INK:DIM);
            centered(g,showBuild?"#"+(offset+i+1):""+row.stack.getCount(),148,top+7,22,showBuild?AMBER:DIM);
        }
        if (rows.isEmpty()) centered(g,tr("stock"),4,115,168,DIM);
        if (rows.size()>VISIBLE) {
            int top=FIRST+130*offset/(rows.size()-VISIBLE);
            g.fill(171,top,173,top+23,AMBER);
        }
        g.fill(8,214,168,215,LINE);
        label(g,"CPU",11,220,28,DIM);
        label(g,rig.size()>=3?"M"+(rig.chip()+1):"—",43,220,38,INK);
        label(g,"RAM",88,220,26,DIM);
        label(g,rig.memory()>0?rig.memory()+" GB":"—",121,220,48,INK);
        label(g,"GPU",11,234,28,DIM);
        if (rig.ready()) partName(g,rig.component(rig.size()-1),43,234,126,INK);
        else label(g,"—",43,234,126,INK);
        centered(g,tr("reset"),183,39,51,hit(x,y,183,32,51,21)?AMBER:DIM);
        g.fill(406,34,485,52,CARD);
        outline(g,406,34,79,18,LINE);
        centered(g,"−",406,39,18,INK);
        centered(g,Math.round(100*zoom)+"%",424,39,43,DIM);
        centered(g,"+",467,39,18,INK);
        if (rig.empty() && dragged==null) {
            centered(g,tr("case"),200,92,270,AMBER);
        }
        var nearest=nearest(focus,x,y);
        for (var t:targets(focus)) if (viewport(t.x,t.y)) {
            boolean near=t.equals(nearest);
            g.fill(t.x-11,t.y-10,t.x+12,t.y+11,near?AMBER:0xf02a201a);
            outline(g,t.x-12,t.y-11,25,23,AMBER);
            centered(g,t.fan<0?"+":t.fan==Fan.CPU?"CPU":"F"+(t.fan+1),t.x-12,t.y-4,25,near?BG:AMBER);
        }
        g.fill(LEFT,224,W,225,LINE);
        if (!rig.empty()) label(g,tr("fans"),188,233,105,DIM);
        else centered(g,tr("stock"),LEFT,233,VW,DIM);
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
        if (rig.empty() && notice.isEmpty() && waiting==0) status=tr("controls");
        if (focus!=null) status=focus.compatible?tr("drop"):tr("incompatible");
        if (m>=0 && !rig.fan(m).isEmpty()) status=tr("remove");
        g.fill(0,250,W,251,LINE);
        g.fill(10,263,15,268,focus!=null && !focus.compatible?RED:AMBER);
        label(g,status,23,261,270,INK);
        g.fill(301,255,372,276,hit(x,y,301,255,71,21)?LINE:BG);
        centered(g,tr("undo"),301,261,71,rig.empty()?DIM:INK);
        g.fill(377,255,484,276,rig.canFinish()?AMBER:LINE);
        centered(g,tr("take"),377,261,107,rig.canFinish()?BG:DIM);
        outline(g,0,0,W,H,LINE);
        if (dragged!=null) g.item(dragged.stack,x+5,y+4);
        g.pose().popMatrix();
    }
    @Override public boolean mouseClicked(MouseButtonEvent e,boolean twice) {
        int x=sx(e.x()),y=sy(e.y());
        if (e.button()!=0) return false;
        notice="";
        if (hit(x,y,460,5,22,21)) onClose();
        else if (hit(x,y,183,32,51,21)) { yaw=-1.29f; pitch=.24f; zoom=1; }
        else if (hit(x,y,406,34,79,18)) {
            zoom=x<424?Math.max(.55f,zoom/1.14f):x>=467?Math.min(2.4f,zoom*1.14f):1;
        }
        else if (hit(x,y,5,32,166,21)) {
            installed=x>=88 && !rig.empty();
            offset=0;
            refresh();
        }
        else if (viewport(x,y)) rotate=true;
        else if (waiting==0) {
            int m=mountAt(x,y);
            if (m>=0 && !rig.fan(m).isEmpty()) send(Assembly.REMOVE,m,ItemStack.EMPTY);
            else if (!rig.empty() && hit(x,y,301,255,71,21)) send(Assembly.UNDO,-1,ItemStack.EMPTY);
            else if (rig.canFinish() && hit(x,y,377,255,107,21)) send(Assembly.FINISH,-1,ItemStack.EMPTY);
            else {
                Row row=rowAt(x,y);
                if (row!=null && row.compatible) dragged=row;
                else if (row!=null) notice="incompatible";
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
            if (m>=0 && Fan.model(dragged.stack)>0) send(dragged.slot,m,dragged.stack);
            else if (t!=null) send(dragged.slot,t.fan,dragged.stack);
            dragged=null;
        }
        return true;
    }
    @Override public boolean mouseScrolled(double x,double y,double h,double v) {
        if (viewport(sx(x),sy(y))) zoom=Math.clamp((float)(zoom*Math.pow(1.14,v)),.55f,2.4f);
        else offset=Math.clamp(offset-(int)Math.signum(v),0,Math.max(0,rows.size()-VISIBLE));
        return true;
    }
}
