package pixelpc.client;

// One transform for drawing, hit testing, drags and scrolling in phone coordinates.
record PhoneViewport(int left,int top,int width,int height,float zoom,float pan) {
    static final int WIDTH=192, TOP=44, HEIGHT=226;
    float scale() { return Math.min((float)HEIGHT/height,zoom*WIDTH/width); }
    float overflow() { return Math.max(0,width*scale()-WIDTH); }
    float x() { return (WIDTH-width*scale())*.5f+overflow()*(.5f-pan); }
    float y() { return TOP+(HEIGHT-height*scale())*.5f; }
    double localX(double px) { return left+(px-x())/scale(); }
    double localY(double py) { return top+(py-y())/scale(); }
    boolean inside(double px,double py) {
        return px>=0 && px<WIDTH && px>=x() && px<x()+width*scale()
            && py>=y() && py<y()+height*scale();
    }
}
