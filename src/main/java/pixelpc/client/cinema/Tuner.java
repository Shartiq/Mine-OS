package pixelpc.client.cinema;

import pixelpc.cinema.CinemaState.Quality;

// Chooses bitrate, resolution and frame rate of a show. It reacts quickly to trouble and
// slowly to good conditions, so the picture does not swing.
final class Tuner {
    record Plan(int height,int fps,int kbps) {}
    private static final int[] HEIGHTS={360,480,720,1080,1440};

    private Quality quality=Quality.AUTO;
    private int maxHeight=1080,maxFps=60,maxKbps=8000,personalHeight=1440;
    private double scale=1;
    private int automatic=720,calm,strain,patience=45;
    private boolean hardware=true;

    void limits(int height,int fps,int kbps) { maxHeight=height; maxFps=fps; maxKbps=kbps; }
    void personal(int height) { personalHeight=height; }
    void quality(Quality next) { if (next!=quality) { quality=next; scale=1; calm=strain=0; automatic=720; } }
    void hardware(boolean present) { hardware=present; }

    // Enough for films at this size and rate with a modern encoder.
    static int full(int height,int fps) {
        int base=height<=480?1400:height<=720?2800:height<=1080?5200:9000;
        return fps>40?base*3/2:base;
    }

    Plan plan() {
        int height=quality==Quality.AUTO?automatic:quality.height;
        int limit=Math.min(maxHeight,personalHeight);
        if (!hardware) limit=Math.min(limit,720);
        int chosen=HEIGHTS[0];
        for (int h:HEIGHTS) if (h<=height && h<=limit) chosen=h;
        int fps=Math.min(quality.fps,maxFps);
        if (!hardware) fps=Math.min(fps,30);
        int kbps=(int)Math.min(maxKbps,full(chosen,fps)*scale);
        return new Plan(chosen,fps,Math.min(maxKbps,Math.max(350,kbps)));
    }

    // Once a second: share of viewers who fall behind, own upload queue, and time per frame.
    void feedback(int watching,int congested,int skips,boolean uploadFull,double frameMillis) {
        var plan=plan();
        boolean slowNetwork=uploadFull || watching>0 && congested*2>=watching || skips>=Math.max(1,watching);
        boolean slowEncoder=frameMillis>900.0/plan.fps;
        if (slowNetwork) {
            scale=Math.max(.2,scale*.72);
            calm=0;
            strain=Math.min(4,strain+1);
            if (strain>=4 && quality==Quality.AUTO && scale<.45 && automatic>480) {
                automatic=lower(automatic);
                var next=plan();
                if (next.height!=plan.height) scale=Math.min(.8,scale*full(plan.height,plan.fps)/full(next.height,next.fps));
                strain=0;
            }
        } else if (slowEncoder && quality==Quality.AUTO && automatic>480) {
            if (++strain>=5) { automatic=lower(automatic); strain=0; calm=0; patience=Math.min(3600,patience*2); }
        } else {
            strain=Math.max(0,strain-1);
            calm++;
            if (scale<1 && calm>=3) { scale=Math.min(1,scale*1.08+.01); }
            // Full HD is worth it only with a hardware encoder and a quiet line for a while.
            if (quality==Quality.AUTO && scale>=1 && calm>=patience && hardware && automatic<1080) { automatic=automatic<720?720:1080; calm=0; }
        }
    }
    private static int lower(int height) { return height>720?720:480; }
}
