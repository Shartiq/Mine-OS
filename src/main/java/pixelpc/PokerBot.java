package pixelpc;

import java.util.SplittableRandom;

/** Practice decisions have no access to the deck or other seats' private cards. */
final class PokerBot {
    enum Style {
        NOVA(-.045,.77,.14,.85),
        ATLAS(.065,.43,.035,.50),
        JADE(.005,.52,.26,.65);

        final double caution, aggression, bluff, sizing;
        Style(double caution,double aggression,double bluff,double sizing) {
            this.caution=caution;
            this.aggression=aggression;
            this.bluff=bluff;
            this.sizing=sizing;
        }
    }
    enum Level {
        EASY(8,.25,.40), NORMAL(36,.10,.75), HARD(144,.025,1.0);
        final int samples;
        final double error, awareness;
        Level(int samples,double error,double awareness) {
            this.samples=samples;
            this.error=error;
            this.awareness=awareness;
        }
    }
    record Situation(int first,int second,int[] board,int opponents,int pot,int call,
                     int price,int minimum,int maximum,boolean last,boolean raised) {}
    record Choice(int amount,boolean bluff) {}

    // Complete a fresh unknown board and deal each opponent two disjoint cards.
    static double equity(Situation s,int samples,SplittableRandom random) {
        long known=(1L<<s.first)|(1L<<s.second);
        for (int card:s.board) known|=1L<<card;
        int[] pool=new int[52], cards=new int[7];
        int count=0;
        for (int i=0;i<52;i++) if ((known&(1L<<i))==0) pool[count++]=i;
        System.arraycopy(s.board,0,cards,0,s.board.length);
        int missing=5-s.board.length;
        double share=0;
        for (int sample=0;sample<samples;sample++) {
            for (int i=0;i<missing+2*s.opponents;i++) {
                int j=i+random.nextInt(count-i);
                int swap=pool[i]; pool[i]=pool[j]; pool[j]=swap;
            }
            System.arraycopy(pool,0,cards,s.board.length,missing);
            cards[5]=s.first; cards[6]=s.second;
            int own=Holdem.score(cards),tied=1;
            for (int j=0;j<s.opponents;j++) {
                cards[5]=pool[missing+2*j]; cards[6]=pool[missing+2*j+1];
                int rival=Holdem.score(cards);
                if (rival>own) { tied=0; break; }
                if (rival==own) tied++;
            }
            if (tied>0) share+=1.0/tied;
        }
        return share/samples;
    }

    static Choice decide(Situation s,Style style,Level level,long seed) {
        var rng=new SplittableRandom(seed);
        double equity=equity(s,level.samples,rng);
        double odds=(double)s.call/(s.call+s.pot);
        double position=s.last?.04:0;
        double pressure=s.raised?Math.min(.18,odds*.45):0;
        double estimate=equity+rng.nextDouble(-level.error,level.error)
                +level.awareness*(position-pressure)-style.caution;
        double fair=1.0/(s.opponents+1);
        boolean value=estimate>fair+.12 && rng.nextDouble()<style.aggression;
        // A weak hand may represent strength, especially when checked to in position.
        double chance=style.bluff*level.awareness*(s.last?1.45:.8)/s.opponents;
        if (s.raised) chance*=.25;
        boolean bluff=!value && equity<fair && odds<.26 && s.minimum>0
                && s.maximum-s.price>=Holdem.BIG*2 && rng.nextDouble()<chance;
        if (s.minimum>0 && (bluff || value)) {
            double factor=style.sizing*rng.nextDouble(.75,1.25);
            int total=s.price+(int)Math.round((s.pot+s.call)*factor);
            if (estimate>.86 && s.maximum-total<s.pot/2) total=s.maximum;
            return new Choice(Math.clamp(total,s.minimum,s.maximum),bluff);
        }
        boolean fold=s.call>0 && estimate<odds*(.55+.45*level.awareness);
        return new Choice(fold?-1:0,false);
    }
}
