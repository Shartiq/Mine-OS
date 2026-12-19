package pixelpc;

import java.security.SecureRandom;
import java.util.List;

/** Each reel is an independent base-five digit. Codes 0..124 retain the original history format. */
public record Slots(int code) {
    private static final SecureRandom RANDOM=new SecureRandom();
    private static final int[] POWERS={1,5,25,125,625,3125};
    private static final int[] OFFSETS={0,125,750};
    public static final List<Integer> TRIPLES=List.of(5,8,12,20,30);
    private static final List<List<Integer>> FULL=List.of(TRIPLES,
        List.of(20,30,45,70,110),List.of(75,125,175,275,425));
    public static final int PAIR=2;
    public Slots {
        if (code<0 || code>=3875) throw new IllegalArgumentException("Invalid reel outcome");
    }
    public static List<Integer> payouts(int width) { return FULL.get(width-3); }
    public static Slots of(int width,int digits) {
        if (width<3 || width>5 || digits<0 || digits>=POWERS[width])
            throw new IllegalArgumentException("Invalid slot layout");
        return new Slots(OFFSETS[width-3]+digits);
    }
    static Slots spin(int width) { return of(width,RANDOM.nextInt(POWERS[width])); }
    public int width() { return code<125?3:code<750?4:5; }
    public int symbol(int reel) {
        int n=width();
        if (reel<0 || reel>=n) throw new IllegalArgumentException("Invalid reel");
        return (code-OFFSETS[n-3])/POWERS[n-reel-1]%5;
    }
    public static int partial(int length) {
        return switch(length) { case 2 -> PAIR; case 3 -> 5; case 4 -> 15; default -> 0; };
    }
    public int multiplier() {
        int first=symbol(0);
        for (int i=1;i<width();i++) if (symbol(i)!=first) return partial(i);
        return payouts(width()).get(first);
    }
}
