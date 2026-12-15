package pixelpc.client;

import pixelpc.Voice;

/** Local pad assignments. Send one short PCM frame per tick through the call. */
public final class Soundboard {
    private static final int[][] NOTES={
        {523,659,784},{784,659,523},{440,440,880},{330,494,659},
        {988,784,988},{294,220,147},{880,1175,1568},{659,554,440}
    };
    private final int[] pads={0,1,2,3};
    private int current, frame, cooldown;
    public int pad(int i) { return pads[i]; }
    public void cycle(int i,int step) { pads[i]=Math.floorMod(pads[i]+step,NOTES.length); }
    public void trigger(int i) {
        if (cooldown>0) return;
        current=pads[i];
        frame=0;
        cooldown=20;
    }
    public void stop() { frame=6; }
    public byte[] tick() {
        if (cooldown==0) return null;
        cooldown--;
        if (frame>=6) return null;
        int hz=NOTES[current][frame/2];
        byte[] pcm=new byte[Voice.SIZE];
        for (int i=0;i<pcm.length;i+=2) {
            double phase=(frame%2*Voice.SIZE+i)/(2.0*Voice.SIZE);
            int sample=(int)(5500*Math.sin(Math.PI*phase)*Math.sin(Math.PI*.2*hz*phase));
            pcm[i]=(byte)sample;
            pcm[i+1]=(byte)(sample>>8);
        }
        frame++;
        return pcm;
    }
}
