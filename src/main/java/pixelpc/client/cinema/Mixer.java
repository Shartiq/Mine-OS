package pixelpc.client.cinema;

import java.util.EnumMap;
import java.util.Map;
import java.util.Set;
import pixelpc.cinema.Channel;

// Splits a stereo or 5.1 signal into the roles of the speakers that are present. Each speaker
// plays only its own part, so more speakers make the room fuller and not louder.
final class Mixer {
    // Second order filter, Audio EQ Cookbook form.
    static final class Filter {
        private final double b0,b1,b2,a1,a2;
        private double x1,x2,y1,y2;
        Filter(boolean low,double frequency) {
            double w=2*Math.PI*frequency/Opus.RATE,cos=Math.cos(w),alpha=Math.sin(w)/Math.sqrt(2),a0=1+alpha;
            double side=low?(1-cos)/2:(1+cos)/2;
            b0=side/a0; b1=(low?1-cos:-(1+cos))/a0; b2=b0; a1=-2*cos/a0; a2=(1-alpha)/a0;
        }
        double next(double x) {
            double y=b0*x+b1*x1+b2*x2-a1*y1-a2*y2;
            x2=x1; x1=x; y2=y1; y1=y;
            // Keep silence exact: denormal numbers are very slow on some processors.
            if (Math.abs(y1)<1e-18) y1=0;
            return y;
        }
    }
    private static final int DELAY=(int)(.012*Opus.RATE);
    private final Filter subA=new Filter(true,110),subB=new Filter(true,110),rearLow=new Filter(true,7000),rearHigh=new Filter(false,140);
    private final float[] late=new float[DELAY];
    private int position;

    // Input is {L,R} or {L,R,C,LFE,SL,SR}. The result has an entry for every requested role.
    Map<Channel,float[]> split(float[][] in,Set<Channel> roles,boolean surround) {
        int n=in[0].length;
        var out=new EnumMap<Channel,float[]>(Channel.class);
        for (var role:roles) out.put(role,new float[n]);
        float[] left=out.get(Channel.LEFT),right=out.get(Channel.RIGHT),center=out.get(Channel.CENTER),sub=out.get(Channel.SUB),
            sideLeft=out.get(Channel.SIDE_LEFT),sideRight=out.get(Channel.SIDE_RIGHT),mono=out.get(Channel.MONO);
        boolean six=in.length>=6,sides=sideLeft!=null || sideRight!=null;
        for (int i=0;i<n;i++) {
            double l=in[0][i],r=in[1][i],c=0,low=0,sl=0,sr=0;
            if (six) { c=in[2][i]; low=in[3][i]; sl=in[4][i]; sr=in[5][i]; }
            double all=(l+r)*.5+c*.7+(sl+sr)*.35;
            double bass=subB.next(subA.next(all))+low;
            if (!six) {
                // The part common to both sides moves to the center speaker, voices above all.
                double middle=(l+r)*.5;
                if (center!=null) { c=middle; l-=middle*.5; r-=middle*.5; }
                if (sides) {
                    if (surround) {
                        // The difference between the sides carries the room. A short delay and the
                        // opposite phase keep it behind the listener.
                        double room=rearHigh.next(rearLow.next((in[0][i]-in[1][i])*.7));
                        double old=late[position];
                        late[position]=(float)room;
                        position=(position+1)%DELAY;
                        sl=old+in[0][i]*.18;
                        sr=-old+in[1][i]*.18;
                    } else { sl=in[0][i]*.7; sr=in[1][i]*.7; }
                }
            } else {
                // A role without a speaker is folded into its neighbours, nothing gets lost.
                if (center==null) { l+=c*.707; r+=c*.707; }
                if (sideLeft==null) l+=sl*.6;
                if (sideRight==null) r+=sr*.6;
                if (sub==null) { l+=low*.5; r+=low*.5; }
            }
            if (left!=null) left[i]=(float)l;
            if (right!=null) right[i]=(float)r;
            if (center!=null) center[i]=(float)c;
            if (sub!=null) sub[i]=(float)(bass*.9);
            if (sideLeft!=null) sideLeft[i]=(float)sl;
            if (sideRight!=null) sideRight[i]=(float)sr;
            if (mono!=null) mono[i]=(float)all;
        }
        return out;
    }
}
