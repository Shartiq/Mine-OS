package pixelpc.client.cinema;

import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.lwjgl.system.MemoryUtil;
import pixelpc.cinema.Channel;

// Renders cinema sound with the real OpenAL library into memory and measures both ears.
public final class SpeakerTest {
    private static final float[] QUIET=new float[Opus.FRAME];
    private static float[] tone(int block,double hz) {
        var out=new float[Opus.FRAME];
        for (int i=0;i<out.length;i++) out[i]=(float)(Math.sin((block*(long)Opus.FRAME+i)*2*Math.PI*hz/Opus.RATE)*.25);
        return out;
    }
    private static SpeakerSystem.Listener ear(double x,double y,double z,double yaw,float reverb) {
        // Yaw 0 looks along -z, where the screen is.
        return new SpeakerSystem.Listener(x,y,z,(float)Math.sin(yaw),0,(float)-Math.cos(yaw),0,1,0,reverb,1.2f);
    }
    private static SpeakerSystem.Speaker speaker(long id,double x,double z,Channel c,float occlusion) {
        return new SpeakerSystem.Speaker(id,x,1.5,z,c,1,occlusion);
    }
    private record Level(double left,double right) {
        double total() { return Math.sqrt(left*left+right*right); }
        @Override public String toString() { return String.format(Locale.ROOT,"L %.4f R %.4f",left,right); }
    }

    // Plays 500 ms and returns the level of the second half.
    private static Level play(List<SpeakerSystem.Speaker> speakers,SpeakerSystem.Listener listener,boolean left,boolean right,float bass) {
        var system=new SpeakerSystem(true);
        system.output("",2);
        system.listener(listener);
        var stream=system.open(60);
        stream.scene=new SpeakerSystem.Scene(speakers,1,bass,1,true,48);
        var pcm=MemoryUtil.memAllocShort(Opus.RATE/50*2);
        double l=0,r=0;
        int n=0;
        // The sound arrives in real time with a reserve of three blocks.
        for (int i=0;i<28;i++) {
            stream.push(1000+i*20,new float[][]{left?tone(i,440):QUIET,right?tone(i,440):QUIET});
            if (i<3) continue;
            system.step();
            pcm.clear();
            system.render(pcm);
            if (i<15) continue;
            for (int k=0;k<pcm.capacity();k+=2) { double a=pcm.get(k)/32768.0,b=pcm.get(k+1)/32768.0; l+=a*a; r+=b*b; n++; }
        }
        assert system.failure().isEmpty() : system.failure();
        assert stream.clock()!=Long.MIN_VALUE && stream.underruns==0;
        MemoryUtil.memFree(pcm);
        system.shutdown();
        return new Level(Math.sqrt(l/n),Math.sqrt(r/n));
    }

    private static void placement() {
        var pair=List.of(speaker(1,-6,-8,Channel.LEFT,0),speaker(2,6,-8,Channel.RIGHT,0));
        var front=play(pair,ear(0,1.6,0,0,0),true,false,1);
        System.out.println("Left channel, facing the screen: "+front);
        assert front.left>front.right*1.6;
        var back=play(pair,ear(0,1.6,0,Math.PI,0),true,false,1);
        System.out.println("Same place, facing away:         "+back);
        assert back.right>back.left*1.6;
        var both=play(pair,ear(0,1.6,0,0,0),true,true,1);
        assert Math.abs(both.left/both.right-1)<.05 : both;
        // Distance: loud inside, quieter in the back rows, silent beyond the range.
        double close=both.total(),far=play(pair,ear(0,1.6,18,0,0),true,true,1).total(),gone=play(pair,ear(0,1.6,60,0,0),true,true,1).total();
        System.out.printf(Locale.ROOT,"Level near %.4f, 26 blocks away %.4f, 68 blocks away %.4f%n",close,far,gone);
        assert close>far*1.8 && far>.004 && gone<.0005;
        // World border: positions stay exact because they are relative to the listener.
        double edge=2.9e7;
        var remote=play(List.of(new SpeakerSystem.Speaker(1,edge-6,1.5,edge-8,Channel.LEFT,1,0),new SpeakerSystem.Speaker(2,edge+6,1.5,edge-8,Channel.RIGHT,1,0)),ear(edge,1.6,edge,0,0),true,false,1);
        assert Math.abs(remote.left/front.left-1)<.03 : remote+" "+front;
    }

    private static void quantity() {
        var two=List.of(speaker(1,-6,-8,Channel.LEFT,0),speaker(2,6,-8,Channel.RIGHT,0));
        var six=List.of(speaker(1,-6,-8,Channel.LEFT,0),speaker(2,6,-8,Channel.RIGHT,0),speaker(3,-7,-8,Channel.LEFT,0),speaker(4,7,-8,Channel.RIGHT,0),
            speaker(5,-6,-7,Channel.LEFT,0),speaker(6,6,-7,Channel.RIGHT,0));
        double a=play(two,ear(0,1.6,0,0,0),true,true,1).total(),b=play(six,ear(0,1.6,0,0,0),true,true,1).total();
        System.out.printf(Locale.ROOT,"Two speakers %.4f, six speakers %.4f%n",a,b);
        // Three in-phase copies sum to sqrt(3), never to three times the level.
        assert b<a*1.95 : "speakers add up too much";
    }

    private static void walls() {
        var open=play(List.of(speaker(1,0,-6,Channel.MONO,0)),ear(0,1.6,0,0,0),true,true,1).total();
        var shut=play(List.of(speaker(1,0,-6,Channel.MONO,1)),ear(0,1.6,0,0,0),true,true,1).total();
        System.out.printf(Locale.ROOT,"Free line %.4f, behind a wall %.4f%n",open,shut);
        assert shut<open*.7;
        var echo=play(List.of(speaker(1,0,-6,Channel.MONO,0)),ear(0,1.6,0,0,.5f),true,true,1).total();
        assert echo<open*1.6 : "reverberation is too loud";
    }

    private static void roles() {
        var mixer=new Mixer();
        var l=tone(0,440);
        var plain=mixer.split(new float[][]{l,l},EnumSet.of(Channel.LEFT,Channel.RIGHT),true);
        assert java.util.Arrays.equals(plain.get(Channel.LEFT),l) : "a plain pair must be exact stereo";
        var full=Set.of(Channel.LEFT,Channel.RIGHT,Channel.CENTER,Channel.SUB,Channel.SIDE_LEFT,Channel.SIDE_RIGHT);
        double[] sum=new double[7];
        for (int b=0;b<20;b++) {
            var t=tone(b,440);
            var out=mixer.split(new float[][]{t,t},full,true);
            out.forEach((c,x)->{ for (float v:x) sum[c.ordinal()]+=v*v; });
        }
        // A voice in the middle comes from the center, not from behind and not from the bass box.
        assert sum[Channel.CENTER.ordinal()]>sum[Channel.LEFT.ordinal()]*2 && sum[Channel.SIDE_LEFT.ordinal()]<sum[Channel.CENTER.ordinal()]*.1
            && sum[Channel.SUB.ordinal()]<sum[Channel.CENTER.ordinal()]*.05 : java.util.Arrays.toString(sum);
        var low=new Mixer();
        double sub=0,in=0;
        for (int b=0;b<20;b++) { var t=tone(b,50); var x=low.split(new float[][]{t,t},Set.of(Channel.SUB),true).get(Channel.SUB); for (int i=0;i<x.length;i++) { sub+=x[i]*x[i]; in+=t[i]*t[i]; } }
        assert sub>in*.4 : "subwoofer loses bass";
        // 5.1 without a center or rear speakers keeps every channel audible.
        var c=tone(3,440);
        var folded=new Mixer().split(new float[][]{QUIET,QUIET,c,QUIET,c,QUIET},EnumSet.of(Channel.LEFT,Channel.RIGHT),true);
        double fl=0,fr=0;
        for (int i=0;i<c.length;i++) { fl+=folded.get(Channel.LEFT)[i]*folded.get(Channel.LEFT)[i]; fr+=folded.get(Channel.RIGHT)[i]*folded.get(Channel.RIGHT)[i]; }
        assert fl>fr && fr>0;
        System.out.println("Speaker roles and fold down OK");
    }

    // Sound that arrives in bursts must not make the show late for good.
    private static void delay() {
        for (boolean loud:new boolean[]{false,true}) {
            var system=new SpeakerSystem(true);
            system.output("",2);
            system.listener(ear(0,1.5,0,0,0));
            var stream=system.open(100);
            stream.scene=new SpeakerSystem.Scene(List.of(speaker(1,-5,0,Channel.LEFT,0),speaker(2,5,0,Channel.RIGHT,0)),1,1,1,true,48);
            var pcm=MemoryUtil.memAllocShort(480*2);
            int block=0;
            // A guest joins and gets 600 ms at once.
            for (;block<30;block++) stream.push(block*20,new float[][]{tone(block,440),tone(block,440)});
            long begin=0,burst=0,later=0;
            for (int i=0;i<800;i++) {
                if (i%2==0) { var x=loud?tone(block,440):QUIET; stream.push(block++*20,new float[][]{x,x}); }
                // Later 240 ms arrive early.
                if (i==200) for (int k=0;k<12;k++) { var x=loud?tone(block,440):QUIET; stream.push(block++*20,new float[][]{x,x}); }
                system.step();
                pcm.clear();
                system.render(pcm);
                long late=block*20L-stream.clock();
                if (i==20) begin=late;
                if (i==204) burst=late;
                if (i==799) later=late;
            }
            MemoryUtil.memFree(pcm);
            System.out.println((loud?"Loud":"Quiet")+" sound is late by "+begin+" ms after joining, "+burst+" ms after a burst, "+later+" ms six seconds later");
            assert begin<150 : begin;
            assert burst>250 && later<(loud?burst-40:170) : burst+" "+later;
            assert stream.underruns==0;
            system.shutdown();
        }
    }

    // All sources of a show must play the same sample at the same time, also over a gap.
    private static void step() {
        var system=new SpeakerSystem(true);
        system.output("",2);
        system.listener(ear(0,1.5,0,0,0));
        var stream=system.open(60);
        stream.scene=new SpeakerSystem.Scene(List.of(speaker(1,-5,0,Channel.LEFT,0),speaker(2,5,0,Channel.RIGHT,0)),1,1,1,true,48);
        var click=new float[Opus.FRAME];
        for (int i=100;i<148;i++) click[i]=.5f;
        // The blocks between 100 and 300 ms are left out like silence from the browser.
        java.util.function.IntConsumer send=i->{ if (i<5 || i>=15) stream.push(i*20,i==20?new float[][]{click,click}:new float[][]{QUIET,QUIET}); };
        for (int i=0;i<4;i++) send.accept(i);
        var pcm=MemoryUtil.memAllocShort(480*2);
        int left=-1,right=-1;
        long stamp=0;
        for (int i=0;i<55;i++) {
            if (i%2==0) send.accept(4+i/2);
            system.step();
            pcm.clear();
            long clock=stream.clock();
            system.render(pcm);
            for (int k=0;k<480;k++) {
                if (left<0 && Math.abs(pcm.get(k*2))>800) { left=i*480+k; stamp=clock+k/48; }
                if (right<0 && Math.abs(pcm.get(k*2+1))>800) right=i*480+k;
            }
            // The gap must not stop the clock.
            if (i==30) assert Math.abs(stream.clock()-300)<60 : "clock "+stream.clock();
        }
        MemoryUtil.memFree(pcm);
        System.out.println("Click heard after "+left/48+" ms on the left and "+right/48+" ms on the right");
        assert left>0 && Math.abs(left-right)<3 : left+" "+right;
        // The picture follows this clock, so it must name the very sound that is heard.
        assert Math.abs(stamp-402)<15 : "sound of 402 ms is heard at "+stamp;
        system.shutdown();
    }

    public static void main(String[] args) {
        roles();
        placement();
        quantity();
        walls();
        step();
        delay();
        System.out.println("Cinema speakers OK");
    }
}
