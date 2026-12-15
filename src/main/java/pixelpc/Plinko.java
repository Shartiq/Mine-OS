package pixelpc;

import java.security.SecureRandom;

/** Each bit is a turn, starting at the low bit. One means right. */
public record Plinko(int rows,int risk,int path) {
    private static final SecureRandom RANDOM=new SecureRandom();
    // Tenths, edge to centre. Each row is mirrored.
    private static final int[][][] PAY={
        {{70,20,12,8,5},{150,30,14,6,2},{420,40,10,3,0}},
        {{100,36,15,11,8,5},{320,80,20,12,5,2},{1500,100,25,6,2,0}},
        {{160,30,20,14,11,8,5},{480,100,40,20,11,5,2},{5000,200,60,20,5,1,0}}
    };

    public Plinko {
        if ((rows!=8 && rows!=10 && rows!=12) || risk<0 || risk>2 || path<0 || path>=(1<<rows))
            throw new IllegalArgumentException("Invalid Plinko board or path");
    }

    Plinko drop() { return new Plinko(rows,risk,RANDOM.nextInt(1<<rows)); }

    public int column(int turns) {
        if (turns<0 || turns>rows) throw new IllegalArgumentException("Invalid row");
        return Integer.bitCount(path & ((1<<turns)-1));
    }

    public int factor(int bin) {
        return PAY[(rows-8)/2][risk][Math.min(bin,rows-bin)];
    }

    public String label(int bin) {
        int m=factor(bin);
        return m%10==0?Integer.toString(m/10):m/10+"."+m%10;
    }

    public long payout(long stake) {
        int m=factor(column(rows));
        return Math.addExact(Math.multiplyExact(stake/10,m),stake%10*m/10);
    }
}
