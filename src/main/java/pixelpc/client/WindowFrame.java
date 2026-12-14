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

    WindowFrame(DesktopApp.Window kind,int index) {
        origin=kind.left+2;
        baseWidth=kind.right-kind.left-4;
        int w=Math.min(baseWidth+4,370), h=index==0?212:190;
        int step=index%4;
        int x=Math.clamp(kind.left-15*step,4,WIDTH-w-2);
        normal=new Bounds(x,4+step*7,w,h);
        box=kind==DesktopApp.Window.FULL?FULL:normal;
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
