package pixelpc;

import java.security.SecureRandom;
import java.util.*;

/** European single-zero wheel. A bit represents one covered number. */
public final class Roulette {
    private Roulette() {}
    public static final List<Integer> WHEEL=List.of(0,32,15,19,4,21,2,25,17,34,6,27,13,36,11,30,8,23,10,
        5,24,16,33,1,20,14,31,9,22,18,29,7,28,12,35,3,26);
    public static final long RED=mask(1,3,5,7,9,12,14,16,18,19,21,23,25,27,30,32,34,36);
    private static final SecureRandom RNG=new SecureRandom();
    public static final List<Long> FIELDS=fields();

    public static long mask(int... numbers) {
        long bits=0;
        for (int n:numbers) bits|=1L<<n;
        return bits;
    }
    public static long range(int first,int count) { return ((1L<<count)-1)<<first; }
    public static long column(int first) {
        long bits=0;
        for (int n=first;n<=36;n+=3) bits|=1L<<n;
        return bits;
    }
    public static long outside(int i) {
        return switch (i) {
            case 0 -> range(1,18);
            case 1 -> 0x1555555554L;
            case 2 -> RED;
            case 3 -> range(1,36)^RED;
            case 4 -> 0xaaaaaaaaaL;
            case 5 -> range(19,18);
            default -> throw new IllegalArgumentException();
        };
    }
    public static boolean covers(long field,int number) { return (field & (1L<<number))!=0; }
    public static int multiplier(long field) { return 36/Long.bitCount(field); }

    private static List<Long> fields() {
        var bets=new ArrayList<Long>();
        for (int n=0;n<=36;n++) bets.add(1L<<n);
        for (int n=1;n<=3;n++) {
            bets.add(mask(0,n));
            bets.add(column(n));
            bets.add(range(12*n-11,12));
        }
        bets.add(mask(0,1,2)); bets.add(mask(0,2,3)); bets.add(range(0,4));
        for (int n=1;n<=36;n++) {
            if (n%3!=0) bets.add(mask(n,n+1));
            if (n<=33) bets.add(mask(n,n+3));
            if (n<=33 && n%3!=0) bets.add(mask(n,n+1,n+3,n+4));
            if (n%3==1) {
                bets.add(range(n,3));
                if (n<=31) bets.add(range(n,6));
            }
        }
        for (int i=0;i<6;i++) bets.add(outside(i));
        return List.copyOf(bets);
    }

    record Result(long stake,long paid,int number) {}
    static Result settle(String input,long balance) {
        if (input.length()>4000) throw new IllegalArgumentException("invalid");
        long total=0;
        long[] payouts=new long[37];
        boolean[] seen=new boolean[FIELDS.size()];
        for (String chip:input.split(",",-1)) {
            if (!chip.matches("[0-9]{1,3}:[1-9][0-9]{0,17}")) throw new IllegalArgumentException("invalid");
            int sep=chip.indexOf(':'),index=Integer.parseInt(chip.substring(0,sep));
            if (index>=seen.length || seen[index]) throw new IllegalArgumentException("invalid");
            seen[index]=true;
            long amount=Long.parseLong(chip.substring(sep+1));
            if (amount>balance-total) throw new IllegalArgumentException("low");
            total+=amount;
            long field=FIELDS.get(index);
            long paid=Math.multiplyExact(amount,multiplier(field));
            for (int n=0;n<37;n++) if (covers(field,n)) payouts[n]=Math.addExact(payouts[n],paid);
        }
        // Validate every possible return before drawing the winning number.
        for (long paid:payouts) Math.addExact(balance-total,paid);
        int number=RNG.nextInt(37);
        return new Result(total,payouts[number],number);
    }
}
