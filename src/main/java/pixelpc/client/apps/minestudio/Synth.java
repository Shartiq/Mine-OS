package pixelpc.client.apps.minestudio;

import java.util.ArrayList;

// 16 kHz mono. A frame spans one game tick. All note starts are sample timed.
final class Synth {
    static final int RATE=16000;
    static int stepSamples(Project p) { return RATE*15/p.bpm; }
    private static final double TAU=2*Math.PI;
    private static final class Voice {
        final int lane, sound, length;
        final double hz;
        int age;
        Voice(int lane,int sound,int pitch,int length) {
            this.lane=lane; this.sound=sound; this.length=length;
            hz=440*Math.pow(2,(pitch-21)/12.0)*(sound==5?.25:1);
        }
        double sample(double noise) {
            double t=age++/(double)RATE, x=TAU*hz*t;
            double env=Math.min(1,t*240)*Math.min(1,(length-age)/180.0);
            return env*switch(sound) {
                case 0 -> 1.7*Math.sin(TAU*(49*t+2.6*(1-Math.exp(-48*t))))*Math.exp(-14*t);
                case 1 -> (noise+Math.sin(1140*t)*.55)*Math.exp(-19*t);
                case 2 -> noise*Math.exp(-62*t);
                case 3 -> noise*(t<.045?(.55+.45*Math.cos(t*420)):Math.exp(-18*(t-.045)));
                case 4 -> (Math.sin(x)+.4*Math.sin(2*x)+.16*Math.sin(3*x))*Math.exp(-3*t);
                case 5 -> Math.sin(x)+.35*Math.sin(2*x);
                case 6 -> .65*Math.sin(x)+.32*Math.sin(3*x)+.18*Math.sin(5*x);
                case 7 -> (Math.sin(x)+.48*Math.sin(2*x))*Math.exp(-11*t);
                case 8 -> (Math.sin(x)+.45*Math.sin(2.76*x))*Math.exp(-5*t);
                case 9 -> .7*Math.sin(x)+.35*Math.sin(2*x)+.25*Math.sin(4*x);
                case 10 -> Math.min(1,t*9)*(.55*Math.sin(x)+.5*Math.sin(1.006*x));
                default -> Math.sin(x+1.7*Math.exp(-8*t)*Math.sin(2*x));
            };
        }
    }
    private final ArrayList<Voice> voices=new ArrayList<>();
    private int remaining, next, noise=9187;
    int step=-1;
    boolean playing;
    void stop() { voices.clear(); playing=false; remaining=next=0; step=-1; }
    void start(int bar) { stop(); next=bar*16; playing=true; }
    void note(Project p,int lane,int key,int duration) {
        if (!p.audible(lane)) return;
        if (voices.size()>=48) voices.removeFirst();
        voices.add(new Voice(lane,p.sound[lane],key,p.drum(lane)?3600:duration));
    }
    boolean active() { return playing || !voices.isEmpty(); }
    byte[] frame(Project p) {
        byte[] pcm=new byte[1600];
        for (int i=0;i<pcm.length;i+=2) {
            if (playing && remaining==0) {
                step=next%(16*p.bars);
                next=step+1;
                remaining=stepSamples(p);
                for (int lane=0;lane<8;lane++) for (int k=0;k<36;k++) {
                    int d=p.notes[lane][step][k];
                    if (d>0) note(p,lane,k,d*remaining);
                }
            }
            if (playing) remaining--;
            double mix=0;
            noise=noise*1664525+1013904223;
            for (int j=voices.size()-1;j>=0;j--) {
                Voice v=voices.get(j);
                if (v.age>=v.length || !p.audible(v.lane)) { voices.remove(j); continue; }
                mix+=v.sample(noise/2147483648.0)*p.volume[v.lane]*.01;
            }
            int sample=(int)(29500*Math.tanh(mix*.34));
            pcm[i]=(byte)sample;
            pcm[i+1]=(byte)(sample>>8);
        }
        return pcm;
    }
}
