package pixelpc.client.apps.minecord;

// Logical desktop coordinates. Both drawing and hit testing use the desktop GUI transform.
record CallPreview(int x,int y,int width,int height) {
    static final CallPreview VIDEO=new CallPreview(317,130,100,70);
    static final CallPreview MIC=new CallPreview(317,184,100,16);

    boolean hit(double px,double py) {
        return px>=x && px<x+width && py>=y && py<y+height;
    }
}
