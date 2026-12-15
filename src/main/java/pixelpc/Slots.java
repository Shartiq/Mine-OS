package pixelpc;

import java.security.SecureRandom;
import java.util.List;

/** One equally likely base-five digit per reel. Payout includes the stake. */
public record Slots(int code) {
    private static final SecureRandom RANDOM=new SecureRandom();
    public static final List<Integer> STAKES=List.of(10,25,50,100,200,500,1000);
    public static final List<Integer> TRIPLES=List.of(5,8,12,20,30);
    public static final int PAIR=2;
    public Slots {
        if (code<0 || code>=125) throw new IllegalArgumentException("Invalid reel outcome");
    }
    static Slots spin() { return new Slots(RANDOM.nextInt(125)); }

    public int symbol(int reel) {
        return switch (reel) {
            case 0 -> code/25;
            case 1 -> code/5%5;
            case 2 -> code%5;
            default -> throw new IllegalArgumentException("Invalid reel");
        };
    }

    public int multiplier() {
        if (symbol(0)!=symbol(1)) return 0;
        return symbol(1)==symbol(2)?TRIPLES.get(symbol(0)):PAIR;
    }
}
