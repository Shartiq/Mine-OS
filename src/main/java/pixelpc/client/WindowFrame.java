package pixelpc.client;

// The shell owns the title bar. Each app still draws into its original logical rectangle.
final class WindowFrame {
    static final int WIDTH=424, HEIGHT=220, BAR=17, MIN_W=164, MIN_H=108;
    static final int MOVE=1, SIZE=2, LEFT=3, RIGHT=4, MAX=5;
    record Bounds(int x,int y,int w,int h) {
        int right() { return x+w; }
        int bottom() { return y+h; }
        boolean contains(double px,double py) {
            return px>=x && px<right() && py>=y && py<bottom();
        }
    }
    private static final Bounds FULL=new Bounds(0,0,WIDTH,HEIGHT);
    final int origin,baseWidth;
    Bounds box;
    private Bounds normal,start;
    private int mode,snap;
    private double downX,downY;
    private boolean moved;
    private long opened;
    void show(long now) { opened=now; }
    void settle() { opened=0; }
    float reveal(long now) {
        if (opened==0) return 1;
        float remaining=1-Math.clamp((now-opened)/155_000_000f,0f,1f);
        return 1-remaining*remaining*remaining;
    }

    WindowFrame(DesktopApp.Window kind,int index) {
        origin=kind.left+2;
        baseWidth=kind.right-kind.left-4;
        int w=Math.min(baseWidth+4,370), h=index==0?212:190;
        int step=index%4;
        int x=Math.clamp(kind.left-15*step,4,WIDTH-w-2);
        normal=new Bounds(x,4+step*7,w,h);
        box=kind==DesktopApp.Window.FULL?FULL:normal;
    }
    String encode() {
        Bounds b=maximized()?normal:box;
        return b.x+","+b.y+","+b.w+","+b.h+","+(maximized()?1:0);
    }
    void restore(String value) {
        String[] parts=value.split(",",-1);
        if (parts.length!=5) return;
        try {
            int x=Integer.parseInt(parts[0]),y=Integer.parseInt(parts[1]);
            int w=Integer.parseInt(parts[2]),h=Integer.parseInt(parts[3]);
            if (x<0 || y<0 || w<MIN_W || h<MIN_H || x>WIDTH-w || y>HEIGHT-h
                    || !(parts[4].equals("0") || parts[4].equals("1"))) return;
            var saved=new Bounds(x,y,w,h);
            if (!saved.equals(FULL)) normal=saved;
            box=parts[4].equals("1")?FULL:saved;
        } catch (NumberFormatException ignored) {}
    }
    void dock(int side) {
        if (side==MAX) { if (!maximized()) toggle(); }
        else if (side==LEFT || side==RIGHT)
            normal=box=new Bounds(side==LEFT?0:WIDTH/2,0,WIDTH/2,HEIGHT);
    }
    boolean maximized() { return box.equals(FULL); }
    boolean title(double x,double y) { return box.contains(x,y) && y<box.y+BAR; }
    boolean grip(double x,double y) {
        return !maximized() && box.contains(x,y) && x>=box.right()-9 && y>=box.bottom()-9;
    }
    boolean content(double x,double y) {
        return x>=box.x+2 && x<box.right()-2 && y>=box.y+BAR && y<box.bottom()-2 && !grip(x,y);
    }
    float scaleX() { return (box.w-4)/(float)baseWidth; }
    float scaleY() { return (box.h-BAR-2)/193f; }
    double localX(double x) { return origin+(x-box.x-2)*baseWidth/(box.w-4); }
    double localY(double y) { return 21+(y-box.y-BAR)*193/(box.h-BAR-2); }
    void toggle() {
        if (maximized()) box=normal;
        else { normal=box; box=FULL; }
    }
    void begin(int mode,double x,double y) {
        this.mode=mode;
        downX=x;
        downY=y;
        start=box;
        snap=0;
        moved=false;
    }
    void drag(double x,double y) {
        if (start==null) return;
        if (!moved && Math.hypot(x-downX,y-downY)<2) return;
        moved=true;
        int dx=(int)Math.round(x-downX),dy=(int)Math.round(y-downY);
        if (mode==SIZE) {
            box=new Bounds(start.x,start.y,Math.clamp(start.w+dx,MIN_W,WIDTH-start.x),
                Math.clamp(start.h+dy,MIN_H,HEIGHT-start.y));
            return;
        }
        int w=start.w,h=start.h,left=start.x+dx;
        if (start.equals(FULL)) {
            w=normal.w;
            h=normal.h;
            left=(int)Math.round(x-downX*w/WIDTH);
        }
        box=new Bounds(Math.clamp(left,0,WIDTH-w),Math.clamp(start.y+dy,0,HEIGHT-h),w,h);
        snap=x<=4?LEFT:x>=WIDTH-4?RIGHT:y<=2?MAX:0;
    }
    Bounds preview() {
        return switch (snap) {
            case LEFT -> new Bounds(0,0,WIDTH/2,HEIGHT);
            case RIGHT -> new Bounds(WIDTH/2,0,WIDTH/2,HEIGHT);
            case MAX -> FULL;
            default -> null;
        };
    }
    void finish(boolean cancel) {
        if (start==null) return;
        if (cancel) box=start;
        else if (preview()!=null) box=preview();
        if (!maximized()) normal=box;
        start=null;
        snap=0;
    }
}
