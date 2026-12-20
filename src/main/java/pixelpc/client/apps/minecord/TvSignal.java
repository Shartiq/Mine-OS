package pixelpc.client.apps.minecord;

import java.util.concurrent.ThreadLocalRandom;
import pixelpc.VideoFrame;

// Local reception only. Noise never travels over the network.
final class TvSignal {
    private int silence;
    private boolean waiting=true;
    private final byte[] noise=new byte[VideoFrame.SIZE];

    void received() { waiting=false; silence=0; }
    void tick() { if (silence<60) silence++; }
    boolean lost() { return waiting || silence>=15; }
    boolean expired() { return silence>=60; }

    byte[] noise() {
        var random=ThreadLocalRandom.current();
        for (int i=0;i<noise.length;i+=2) {
            int grey=random.nextInt(4,14);
            int rgb=(grey<<11)|(grey<<6)|grey;
            noise[i]=(byte)(rgb>>>8);
            noise[i+1]=(byte)rgb;
        }
        return noise;
    }
}
