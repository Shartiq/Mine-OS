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
    private static final int W=492,H=280, BG=0xff0d1420, CARD=0xff192739, INK=0xffedf6ff,
        DIM=0xff96abc1, MINT=0xff5df2c3, BLUE=0xff77bbff, LINE=0xff2c4058, RED=0xffff917e;
    private static final int LEFT=10,TOP=34,VW=280,VH=190;
    private final BlockPos pos;
    private UUID revision;
    protected Rig rig;
    private final Rig sample=new Rig();
    private record Row(int slot,ItemStack stack,boolean compatible) {}
    private final List<Row> rows=new ArrayList<>();
    private Row dragged;
    private int offset,ticks,waiting;
    private boolean rotate,installed,showBuild;
    private float yaw=-1.29f,pitch=.18f,zoom=1;
    private String notice="";
    private static final int VISIBLE=6;
    AssemblyScreen(Assembly.View view) {
        super(Component.literal("PC Assembly 2.0"));
        pos=view.pos();
        sample.insert(item("tower_pro"));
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
    private void label(GuiGraphicsExtractor g,String str,int x,int y,int max,int color) {
        g.text(font,font.plainSubstrByWidth(str,max),x,y,color,false);
    }
    private void centered(GuiGraphicsExtractor g,String str,int x,int y,int w,int color) {
        var s=font.plainSubstrByWidth(str,w-4);
        g.text(font,s,x+(w-font.width(s))/2,y,color,false);
    }
    private void outline(GuiGraphicsExtractor g,int x,int y,int w,int h,int c) {
        g.fill(x,y,x+w,y+1,c); g.fill(x,y+h-1,x+w,y+h,c);
        g.fill(x,y,x+1,y+h,c); g.fill(x+w-1,y,x+w,y+h,c);
    }
    private float pixels() { return 153*zoom; }
    private record Target(int x,int y,int fan) {}
    private Target project(float x,float y,float z,int fan) {
        var p=new Vector3f(x-8,y-8,z-8).rotateY(yaw).rotateX(pitch).mul(pixels()/16);
        return new Target(Math.round(LEFT+VW*.5f+p.x),Math.round(TOP+VH*.5f-p.y),fan);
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
        if (showBuild || !hit(x,y,301,57,180,VISIBLE*27)) return null;
        int i=offset+(y-57)/27;
        return i<rows.size()?rows.get(i):null;
    }
    private int mountAt(int x,int y) {
        for (int i=0;i<=Fan.CPU;i++) if (rig.mountAvailable(i)) if (hit(x,y,i==Fan.CPU?116:145+29*i,229,27,20)) return i;
        return -1;
    }
    private void preview(GuiGraphicsExtractor g,float s) {
        int x=Math.round((width-W*s)/2+LEFT*s),y=Math.round((height-H*s)/2+TOP*s);
        Rig show=rig;
        if (rig.empty()) {
            show=sample;
            if (dragged!=null && dragged.compatible) { show=new Rig(); show.insert(dragged.stack); }
        }
        var frame=new AssemblyRenderer.Frame(x,y,x+Math.round(VW*s),y+Math.round(VH*s),pixels()*s,
            yaw,pitch,Assembly.preview(show),show.chassis(),show.visuals());
        ((AssemblyGuiAccess)g).pixelpc$assemblyGui().addPicturesInPictureState(frame);
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g,int mouseX,int mouseY,float dt) {
        refresh();
        int x=sx(mouseX),y=sy(mouseY);
        float s=scale();
        Row focus=dragged!=null?dragged:rowAt(x,y);
        g.fill(0,0,width,height,0xbd030811);
        g.pose().pushMatrix();
        g.pose().translate((width-W*s)/2,(height-H*s)/2).scale(s,s);
        g.fill(0,0,W,H,BG); outline(g,0,0,W,H,LINE);
        g.fill(11,10,15,22,MINT); g.fill(18,7,22,22,MINT); g.fill(25,12,29,22,MINT);
        label(g,"PC ASSEMBLY",37,11,90,INK);
        label(g,"2.0",116,11,23,MINT);
        label(g,rig.empty()?tr("preview"):rig.component(0).getHoverName().getString(),151,11,210,DIM);
        for (int i=0;i<5;i++) g.fill(374+i*15,13,386+i*15,17,(i<Math.min(4,rig.size()) || rig.canFinish())?MINT:LINE);
        centered(g,"X",461,11,20,hit(x,y,460,5,22,21)?RED:INK);
        g.fill(LEFT,TOP,LEFT+VW,TOP+VH,0xff111d2b);
        for (int i=18;i<290;i+=12) for (int j=43;j<224;j+=12) g.fill(i,j,i+1,j+1,0xff304156);
        preview(g,s);
        outline(g,LEFT,TOP,VW,VH,LINE);
        label(g,Math.round(100*zoom)+"%",19,43,48,DIM);
        centered(g,tr("reset"),230,43,56,hit(x,y,230,37,56,18)?MINT:BLUE);
        if (rig.empty() && dragged==null) {
            g.fill(52,113,248,143,0xe60d1827);
            centered(g,tr("case"),52,124,196,MINT);
        }
        var nearest=nearest(focus,x,y);
        for (var t:targets(focus)) if (viewport(t.x,t.y)) {
            int c=t.equals(nearest)?MINT:BLUE;
            g.fill(t.x-10,t.y-10,t.x+11,t.y+11,0xdf102236);
            outline(g,t.x-11,t.y-11,23,23,c);
            centered(g,t.fan<0?"+":t.fan==Fan.CPU?"CPU":"F"+(t.fan+1),t.x-10,t.y-4,21,c);
        }
        label(g,tr("fans"),12,235,100,DIM);
        for (int i=0;i<=Fan.CPU;i++) if (rig.mountAvailable(i)) {
            int l=i==Fan.CPU?116:145+29*i;
            var stack=rig.fan(i);
            g.fill(l,229,l+27,249,CARD);
            if (stack.isEmpty()) centered(g,i==Fan.CPU?"CPU":"F"+(i+1),l,235,27,i==Fan.CPU?BLUE:DIM);
            else g.item(stack,l+5,231);
            if (i==mountAt(x,y) || focus!=null && focus.compatible && Fan.model(focus.stack)>0)
                outline(g,l,229,27,20,MINT);
        }
        centered(g,tr("inventory"),301,38,90,showBuild?DIM:INK);
        centered(g,tr("installed"),391,38,89,showBuild?INK:DIM);
        int tab=showBuild?391:301;
        g.fill(tab,51,tab+89,53,MINT);
        for (int i=0;i<VISIBLE && offset+i<rows.size();i++) {
            var row=rows.get(offset+i);
            int top=57+i*27;
            boolean hover=focus!=null && focus.slot==row.slot;
            g.fill(301,top,480,top+24,hover?0xff29415b:CARD);
            g.fill(301,top,303,top+24,row.compatible?MINT:LINE);
            g.item(row.stack,308,top+4);
            label(g,row.stack.getHoverName().getString(),331,top+8,125,row.compatible?INK:DIM);
            centered(g,showBuild?"#"+(i+1):""+row.stack.getCount(),457,top+8,22,showBuild?MINT:DIM);
        }
        if (rows.isEmpty()) centered(g,tr("stock"),301,104,180,DIM);
        if (rows.size()>VISIBLE) {
            int top=57+134*offset/(rows.size()-VISIBLE);
            g.fill(482,top,484,top+24,MINT);
        }
        label(g,rig.empty()?tr("controls"):rig.memory()+" GB RAM   /   "+tr("controls"),12,261,280,DIM);
        int m=mountAt(x,y);
        String status=waiting>0?"...":!notice.isEmpty()?tr(notice):rig.canFinish()?tr("complete"):tr(rig.hint());
        if (focus!=null) status=focus.compatible?tr("drop"):tr("incompatible");
        if (m>=0 && !rig.fan(m).isEmpty()) status=tr("remove");
        label(g,status,302,232,180,focus!=null && !focus.compatible?RED:BLUE);
        g.fill(301,249,372,272,hit(x,y,301,249,71,23)?LINE:CARD);
        centered(g,tr("undo"),301,257,71,rig.empty()?DIM:INK);
        g.fill(377,249,481,272,rig.canFinish()?MINT:LINE);
        centered(g,tr("take"),377,257,104,rig.canFinish()?BG:DIM);
        if (dragged!=null) g.item(dragged.stack,x+5,y+4);
        g.pose().popMatrix();
    }
    @Override public boolean mouseClicked(MouseButtonEvent e,boolean twice) {
        int x=sx(e.x()),y=sy(e.y());
        if (e.button()!=0) return false;
        notice="";
        if (hit(x,y,460,5,22,21)) onClose();
        else if (hit(x,y,230,37,56,18)) { yaw=-1.29f; pitch=.18f; zoom=1; }
        else if (hit(x,y,301,33,179,21)) {
            installed=x>=391 && !rig.empty();
            offset=0;
            refresh();
        }
        else if (viewport(x,y)) rotate=true;
        else if (waiting==0) {
            int m=mountAt(x,y);
            if (m>=0 && !rig.fan(m).isEmpty()) send(Assembly.REMOVE,m,ItemStack.EMPTY);
            else if (!rig.empty() && hit(x,y,301,249,71,23)) send(Assembly.UNDO,-1,ItemStack.EMPTY);
            else if (rig.canFinish() && hit(x,y,377,249,104,23)) send(Assembly.FINISH,-1,ItemStack.EMPTY);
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
