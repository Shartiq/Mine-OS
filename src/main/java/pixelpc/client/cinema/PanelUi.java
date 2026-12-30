package pixelpc.client.cinema;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.resources.Identifier;

// Drawing kit of the projector panel. It has its own size of a unit, independent of the interface
// scale of the game: a unit is a fixed number of screen pixels, so letters and edges stay sharp.
// Every control also leaves a zone, which later receives the clicks.
final class PanelUi {
    enum Icon { DISC, BACK, FORWARD, RELOAD, CLOSE, EXPAND, SHRINK, PLAY, PAUSE, REWIND, SKIP, VOLUME, MUTE, POWER, PICTURE, SCREEN, SPEAKER,
        PEOPLE, LIVE, PERSON, SEARCH, LOCK, EYE, HIDE, PLUS, MINUS, CHECK, WARNING, TRASH, TURN, MAGIC, GLOBE, HAND, SHIELD, PROJECTOR }
    enum Kind { NORMAL, PRIMARY, DANGER }

    static final int BACK=0xff0c1220, CARD=0xff151e31, RAISED=0xff1f2b43, HOVER=0xff2a3957, LINE=0xff2a3853, INK=0xff080d18,
        WHITE=0xffeaf2ff, TEXT=0xffc5d1e8, MUTED=0xff8595b3, NOTE=0xff7484a4, FAINT=0xff56647f, AQUA=0xff5ce2d6, VIOLET=0xff8e8bff, RED=0xffe5484d, GREEN=0xff3fcf8e, AMBER=0xfff5b84b;
    private static final Identifier SHEET=Identifier.fromNamespaceAndPath("pixelpc","textures/gui/cinema_icons.png");
    private static final int CELL=48, SIZE=384;
    // Pixels of one unit. For each of them there is a font of exactly this sharpness.
    private static final float[] SCALES={9,6,4,3,2.5f,2,1.5f,1.25f,1};
    private static final String[] TAGS={"36","24","16","12","10","8","6","5","4"};
    static final int LEAST_WIDTH=620, LEAST_HEIGHT=338;

    record Zone(String id,int x,int y,int w,int h,Runnable click,IntConsumer slide,Runnable done,int min,int max) {
        boolean contains(double px,double py) { return px>=x && px<x+w && py>=y && py<y+h; }
    }

    GuiGraphicsExtractor g;
    final Font font=Minecraft.getInstance().font;
    float unit=1;
    int width,height;
    double mx=-1,my=-1;
    // Controls under a dialog are drawn, but they do not react.
    boolean locked;
    private List<Zone> zones=new ArrayList<>(),building=new ArrayList<>();
    private int clipX,clipY,clipW=-1,clipH;
    private String sliding="",tip="";
    private final Map<String,Local> local=new HashMap<>();
    // What the player set just now. It is shown until the server has answered.
    private record Local(int value,long until) {}

    // ---------------------------------------------------------------- frame

    static float unit(int w,int h) {
        double fit=Math.min(w/(double)LEAST_WIDTH,h/(double)LEAST_HEIGHT);
        for (float s:SCALES) if (fit>=s) return s;
        return (float)Math.max(.2,fit);
    }
    // Pixels of the window for one unit of the game's interface.
    private static double gui() { return Minecraft.getInstance().getWindow().getGuiScale(); }
    void measure() {
        var window=Minecraft.getInstance().getWindow();
        unit=unit(window.getWidth(),window.getHeight());
        width=(int)(window.getWidth()/unit);
        height=(int)(window.getHeight()/unit);
    }
    void mouse(double x,double y) { mx=x*gui()/unit; my=y*gui()/unit; }
    // The place of a control in the coordinates of the game, for tests.
    double[] place(String id,double across) {
        for (var z:zones) if (z.id.equals(id)) return new double[]{(z.x+z.w*across)*unit/gui(),(z.y+z.h*.5)*unit/gui()};
        return null;
    }
    double[] outside(double x,double y) { return new double[]{x*unit/gui(),y*unit/gui()}; }

    void begin(GuiGraphicsExtractor graphics) {
        g=graphics;
        measure();
        building=new ArrayList<>();
        locked=false;
        tip="";
        g.pose().pushMatrix();
        g.pose().scale((float)(1/gui()));
    }
    void end() {
        if (!tip.isEmpty()) {
            int w=Math.min(width(tip,false)+10,200),lines=wrapped(tip,w-10).size(),h=lines*10+5;
            int x=Math.clamp((int)mx-w/2,3,Math.max(3,width-w-3)),y=(int)my-h-5;
            if (y<3) y=(int)my+14;
            g.nextStratum();
            frame(x,y,w,h,3,LINE,0xff0a101d);
            wrap(tip,x+5,y+4,w-10,TEXT);
        }
        g.pose().popMatrix();
        zones=building;
    }
    int px(double v) { return (int)Math.round(v*unit); }

    void clip(int x,int y,int w,int h) {
        clipX=x; clipY=y; clipW=w; clipH=h;
        g.enableScissor(px(x),px(y),px(x+w),px(y+h));
    }
    void unclip() { clipW=-1; g.disableScissor(); }

    // ---------------------------------------------------------------- shapes

    void rect(double x,double y,double w,double h,int color) { g.fill(px(x),px(y),px(x+w),px(y+h),color); }
    void round(double x,double y,double w,double h,double r,int color) { roundPixels(px(x),px(y),px(x+w),px(y+h),px(r),color); }
    private void roundPixels(int l,int t,int r,int b,int c,int color) {
        c=Math.min(c,Math.min(r-l,b-t)/2);
        if (c<1) { g.fill(l,t,r,b,color); return; }
        g.fill(l+c,t,r-c,b,color);
        g.fill(l,t+c,l+c,b-c,color);
        g.fill(r-c,t+c,r,b-c,color);
        int half=CELL/2;
        g.blit(RenderPipelines.GUI_TEXTURED,SHEET,l,t,0f,0f,c,c,half,half,SIZE,SIZE,color);
        g.blit(RenderPipelines.GUI_TEXTURED,SHEET,r-c,t,half,0f,c,c,half,half,SIZE,SIZE,color);
        g.blit(RenderPipelines.GUI_TEXTURED,SHEET,l,b-c,0f,half,c,c,half,half,SIZE,SIZE,color);
        g.blit(RenderPipelines.GUI_TEXTURED,SHEET,r-c,b-c,half,half,c,c,half,half,SIZE,SIZE,color);
    }
    // A filled shape with a thin edge.
    void frame(double x,double y,double w,double h,double r,int edge,int color) {
        int l=px(x),t=px(y),right=px(x+w),b=px(y+h),thin=Math.max(1,Math.round(unit*.4f));
        roundPixels(l,t,right,b,px(r),edge);
        roundPixels(l+thin,t+thin,right-thin,b-thin,Math.max(0,px(r)-thin),color);
    }
    void icon(Icon icon,double x,double y,double size,int color) {
        int i=icon.ordinal(),s=px(size);
        g.blit(RenderPipelines.GUI_TEXTURED,SHEET,px(x),px(y),i%8*CELL,i/8*CELL,s,s,CELL,CELL,SIZE,SIZE,color);
    }
    void image(Identifier id,double x,double y,double w,double h) {
        int l=px(x),t=px(y),pw=px(x+w)-l,ph=px(y+h)-t;
        g.blit(RenderPipelines.GUI_TEXTURED,id,l,t,0f,0f,pw,ph,pw,ph);
    }
    // A solid color between two others.
    static int mix(int a,int b,double part) {
        int out=0xff;
        for (int i=16;i>=0;i-=8) out=out<<8|(int)Math.round((a>>i&255)*(1-part)+(b>>i&255)*part);
        return out;
    }
    static int alpha(int color,double a) { return color&0xffffff|(int)(Math.clamp(a,0,1)*(color>>>24))<<24; }

    // ---------------------------------------------------------------- text

    private static FontDescription face(float sharp,boolean bold) {
        String tag=TAGS[0];
        for (int i=0;i<SCALES.length;i++) if (SCALES[i]>=sharp-.01f) tag=TAGS[i];
        return new FontDescription.Resource(Identifier.fromNamespaceAndPath("pixelpc",(bold?"panel_bold":"panel")+tag));
    }
    // The game draws letters seven units below the line. With a fractional scale that point falls
    // between two pixels and thin strokes vanish, so the text moves to the next whole pixel.
    private static float snap(float scale) { return (float)(Math.ceil(7*scale-.01)-7*scale); }
    private Component styled(String s,boolean bold,float size) {
        var face=face(unit*size,bold);
        return Component.literal(s).withStyle(style->style.withFont(face));
    }
    // Names and titles come from other people and pages.
    static String clean(String s) {
        var b=new StringBuilder(s.length());
        s.codePoints().limit(400).forEach(c->{ if (c=='\n' || c=='\t') b.append(' '); else if (c!='§' && !Character.isISOControl(c)) b.appendCodePoint(c); });
        return b.toString().strip();
    }
    int width(String s,boolean bold) { return font.width(styled(s,bold,1)); }
    String fit(String s,int max,boolean bold) {
        if (max<=0) return "";
        if (width(s,bold)<=max) return s;
        int low=0,high=s.length();
        while (low<high) {
            int mid=(low+high+1)/2;
            if (width(s.substring(0,mid).stripTrailing()+"…",bold)<=max) low=mid; else high=mid-1;
        }
        if (low>0 && Character.isHighSurrogate(s.charAt(low-1))) low--;
        return low==0?"":s.substring(0,low).stripTrailing()+"…";
    }
    void text(String s,double x,double y,int color,boolean bold) { text(s,x,y,color,bold,1); }
    void text(String s,double x,double y,int color,boolean bold,float size) {
        if (s.isEmpty()) return;
        g.pose().pushMatrix();
        g.pose().translate(px(x),px(y)+snap(unit*size)).scale(unit*size);
        g.text(font,styled(s,bold,size),0,0,color,false);
        g.pose().popMatrix();
    }
    void label(String s,int x,int y,int max,int color,boolean bold) { text(fit(s,max,bold),x,y,color,bold); }
    void right(String s,int x,int y,int max,int color,boolean bold) { s=fit(s,max,bold); text(s,x-width(s,bold),y,color,bold); }
    void center(String s,int x,int y,int max,int color,boolean bold) { s=fit(s,max,bold); text(s,x-width(s,bold)/2.0,y,color,bold); }
    void heading(String s,int x,int y,int max,int color) {
        // One of the sizes that has its own sharp letters, up to two thirds larger than the text.
        float size=1;
        for (float f:SCALES) if (f<=unit*1.67f && f>unit && Math.ceil(width(s,true)*f/unit)<=max) { size=f/unit; break; }
        if (size==1) s=fit(s,max,true);
        text(s,x-width(s,true)*size/2.0,y,color,true,size);
    }
    private List<net.minecraft.util.FormattedCharSequence> wrapped(String s,int max) { return font.split(styled(s,false,1),Math.max(20,max)); }
    int wrap(String s,double x,double y,int max,int color) {
        var lines=wrapped(s,max);
        for (int i=0;i<lines.size();i++) {
            g.pose().pushMatrix();
            g.pose().translate(px(x),px(y+i*10)+snap(unit)).scale(unit);
            g.text(font,lines.get(i),0,0,color,false);
            g.pose().popMatrix();
        }
        return lines.size()*10;
    }
    int wrapCentered(String s,int x,int y,int max,int color) {
        var lines=wrapped(s,max);
        for (int i=0;i<lines.size();i++) {
            g.pose().pushMatrix();
            g.pose().translate(px(x-font.width(lines.get(i))/2.0),px(y+i*10)+snap(unit)).scale(unit);
            g.text(font,lines.get(i),0,0,color,false);
            g.pose().popMatrix();
        }
        return lines.size()*10;
    }
    int lines(String s,int max) { return wrapped(s,max).size()*10; }

    // ---------------------------------------------------------------- controls

    boolean hover(int x,int y,int w,int h) {
        if (locked || !sliding.isEmpty() || clipW>=0 && (mx<clipX || mx>=clipX+clipW || my<clipY || my>=clipY+clipH)) return false;
        return mx>=x && mx<x+w && my>=y && my<y+h;
    }
    private void add(Zone z) {
        if (locked) return;
        if (clipW<0) { building.add(z); return; }
        // Only the visible part of a scrolled control can be clicked.
        int x0=Math.max(z.x,clipX),y0=Math.max(z.y,clipY),x1=Math.min(z.x+z.w,clipX+clipW),y1=Math.min(z.y+z.h,clipY+clipH);
        if (x1>x0 && y1>y0) building.add(new Zone(z.id,z.slide!=null?z.x:x0,y0,z.slide!=null?z.w:x1-x0,y1-y0,z.click,z.slide,z.done,z.min,z.max));
    }
    void zone(String id,int x,int y,int w,int h,Runnable click) { add(new Zone(id,x,y,w,h,click,null,null,0,0)); }
    void tip(String text) { if (!locked) tip=text; }

    void button(String id,int x,int y,int w,int h,Icon icon,String text,Kind kind,boolean enabled,Runnable click) {
        boolean hover=enabled && hover(x,y,w,h);
        int fill=!enabled?CARD:switch (kind) {
            case PRIMARY -> hover?0xff86efe6:AQUA;
            case DANGER -> hover?0xfff26a6e:RED;
            default -> hover?HOVER:RAISED;
        };
        int ink=!enabled?FAINT:kind==Kind.PRIMARY?0xff06211f:WHITE;
        if (kind==Kind.NORMAL || !enabled) frame(x,y,w,h,4,enabled?hover?0xff3d5078:LINE:0xff1d2740,fill); else round(x,y,w,h,4,fill);
        int size=icon==null?0:10,gap=icon!=null && !text.isEmpty()?4:0;
        String shown=fit(text,w-10-size-gap,kind!=Kind.NORMAL);
        if (hover && !shown.equals(text)) tip(text);
        int length=width(shown,kind!=Kind.NORMAL)+size+gap;
        double left=x+(w-length)/2.0;
        if (icon!=null) icon(icon,left,y+(h-10)/2.0,10,ink);
        text(shown,left+size+gap,y+(h-8)/2.0,ink,kind!=Kind.NORMAL);
        if (enabled) zone(id,x,y,w,h,click);
    }
    int buttonWidth(Icon icon,String text,Kind kind) { return width(text,kind!=Kind.NORMAL)+(icon==null?14:28); }

    // A square with just a symbol. The meaning is told by a hint under the pointer.
    void symbol(String id,int x,int y,int size,Icon icon,String hint,int color,boolean enabled,Runnable click) {
        boolean hover=enabled && hover(x,y,size,size);
        if (hover) { round(x,y,size,size,4,HOVER); tip(hint); }
        double s=size>=20?11:9;
        icon(icon,x+(size-s)/2,y+(size-s)/2,s,enabled?hover && color==TEXT?WHITE:color:FAINT);
        if (enabled) zone(id,x,y,size,size,click);
    }

    int toggle(String id,int x,int y,int w,String text,boolean on,boolean enabled,Runnable click) {
        boolean hover=enabled && hover(x,y,w,16);
        int max=w-30,lines=lines(text,max),h=Math.max(16,lines+6);
        wrap(text,x,y+(h-lines)/2.0+1,max,enabled?hover?WHITE:TEXT:FAINT);
        double top=y+(h-11)/2.0;
        round(x+w-21,top,21,11,5.5,!enabled?RAISED:on?hover?0xff86efe6:AQUA:hover?HOVER:0xff33425f);
        round(on?x+w-10.5:x+w-19.5,top+1.5,8,8,4,on && enabled?0xff06211f:0xffb9c6de);
        if (enabled) zone(id,x,y,w,h,click);
        return h+2;
    }

    int segments(String id,int x,int y,int w,String[] names,int chosen,boolean enabled,IntConsumer pick) {
        frame(x,y,w,17,4,LINE,INK);
        // Wide words get more room than short ones.
        double[] size=new double[names.length];
        double sum=0;
        for (int i=0;i<names.length;i++) { size[i]=width(names[i],false)+8; sum+=size[i]; }
        double left=x+1.5,room=w-3;
        for (int i=0;i<names.length;i++) {
            double part=sum>room?room*size[i]/sum:size[i]+(room-sum)/names.length;
            int a=(int)Math.round(left),b=(int)Math.round(left+part),index=i;
            boolean hover=enabled && hover(a,y,b-a,17);
            if (i==chosen) round(a,y+1.5,b-a,14,3,enabled?AQUA:RAISED); else if (hover) round(a,y+1.5,b-a,14,3,RAISED);
            String shown=fit(names[i],b-a-2,false);
            if (hover && !shown.equals(names[i])) tip(names[i]);
            text(shown,a+(b-a-width(shown,false))/2.0,y+4.5,i==chosen?enabled?0xff06211f:TEXT:enabled?hover?WHITE:TEXT:FAINT,false);
            if (enabled) zone(id+"."+i,a,y,b-a,17,()->pick.accept(index));
            left+=part;
        }
        return 20;
    }

    int shown(String id,int value) {
        var l=local.get(id);
        if (l==null) return value;
        if (!sliding.equals(id) && (Clock.now()>l.until || l.value==value)) { local.remove(id); return value; }
        return l.value;
    }
    void hold(String id,int value) { local.put(id,new Local(value,Clock.now()+1500)); }
    // Moves live while it is dragged. The last value always arrives through "done".
    int slider(String id,int x,int y,int w,String text,String unitText,int current,int min,int max,int step,boolean enabled,IntConsumer live,Runnable done) {
        int value=shown(id,current);
        String amount=value+unitText;
        int top=0;
        if (!text.isEmpty()) {
            label(text,x,y,w-width(amount,false)-6,enabled?TEXT:FAINT,false);
            right(amount,x+w,y,60,enabled?WHITE:FAINT,false);
            top=11;
        }
        bar(id,x,y+top,w,value,min,max,step,enabled,live,done);
        return top+13;
    }
    void bar(String id,int x,int y,int w,int value,int min,int max,int step,boolean enabled,IntConsumer live,Runnable done) {
        boolean active=sliding.equals(id),hover=enabled && (active || hover(x-2,y,w+4,11));
        double part=(double)(value-min)/(max-min),at=x+4+(w-8)*part;
        round(x,y+4,w,3,1.5,0xff33425f);
        if (part>0) round(x,y+4,Math.max(3,at-x),3,1.5,enabled?AQUA:FAINT);
        double r=active?5:hover?4.5:4;
        round(at-r,y+5.5-r,r*2,r*2,r,enabled?WHITE:MUTED);
        if (enabled) add(new Zone(id,x,y-1,w,13,null,v->{
            int next=Math.clamp(Math.round((float)v/step)*step,min,max);
            var old=local.put(id,new Local(next,Clock.now()+1500));
            if (old==null || old.value!=next) live.accept(next);
        },done,min,max));
    }

    // ---------------------------------------------------------------- pointer

    boolean press() {
        for (int i=zones.size()-1;i>=0;i--) {
            var z=zones.get(i);
            if (!z.contains(mx,my)) continue;
            if (z.slide!=null) { sliding=z.id; slide(z); } else z.click.run();
            return true;
        }
        return false;
    }
    private void slide(Zone z) { z.slide.accept((int)Math.round(z.min+(z.max-z.min)*Math.clamp((mx-z.x-4)/(z.w-8),0,1))); }
    boolean sliding() { return !sliding.isEmpty(); }
    void drag() { for (var z:zones) if (z.id.equals(sliding)) { slide(z); return; } }
    void release() {
        if (sliding.isEmpty()) return;
        String id=sliding;
        sliding="";
        for (var z:zones) if (z.id.equals(id) && z.done!=null) { z.done.run(); return; }
    }
}
