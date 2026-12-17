package pixelpc;

import java.util.*;

public class HoldemTest {
    public static java.util.function.Function<String,String> practiceServer() {
        return new Holdem(new Random(32))::request;
    }
    public static void main(String[] args) {
        int[] counts=new int[9];
        for (int a=0;a<48;a++) for (int b=a+1;b<49;b++) for (int c=b+1;c<50;c++)
            for (int d=c+1;d<51;d++) for (int e=d+1;e<52;e++)
                counts[Holdem.score(a,b,c,d,e)/Holdem.UNIT]++;
        assert Arrays.equals(counts,new int[]{1302540,1098240,123552,54912,10200,5108,3744,624,40});
        assert Holdem.score(12,0,1,2,3)<Holdem.score(0,1,2,3,4);
        assert Holdem.score(12,25,38,11,24,37,1)==6*Holdem.UNIT+14*16+13;
        var rng=new Random(15);
        var game=new Holdem(rng);
        assert game.actor==3 && game.pot==15 && game.minRaise(3)==20;
        assert !game.act(19) && !game.act(1001);
        String old=game.request("p sync");
        for (int i=1;i<4;i++) assert old.split(" ")[16+9*i+6].equals("-1");
        String step="p "+game.revision+" step";
        String after=game.request(step);
        assert !old.equals(after) && game.request(step).equals(after);

        var shortRaise=new Holdem(rng);
        shortRaise.stack[0]=15;
        assert shortRaise.act(0) && shortRaise.act(15) && shortRaise.act(0) && shortRaise.act(0);
        assert shortRaise.actor==3 && shortRaise.minRaise(3)==0 && !shortRaise.act(30);
        var refund=new Holdem(rng);
        assert refund.act(1000) && refund.act(-1) && refund.act(-1) && refund.act(-1);
        assert refund.done && refund.pot==25 && refund.award[3]==25 && refund.stack[3]==1015;
        var split=new Holdem(rng);
        split.shown=5;
        for (int i=0;i<5;i++) split.board[i]=8+i;
        System.arraycopy(new int[]{5,10,10,10},0,split.paid,0,4);
        split.folded[3]=true;
        split.finish();
        assert Arrays.equals(split.award,new int[]{6,15,14,0}):Arrays.toString(split.award);
        var heads=new Holdem(rng);
        heads.stack[1]=heads.stack[3]=0;
        heads.start();
        assert heads.actor==heads.dealer && heads.bet[heads.actor]==5;
        heads.act(0); heads.act(0); heads.advance();
        assert heads.actor!=heads.dealer;
        for (int n=0;n<10000;n++) {
            int actions=0;
            while (!game.done) {
                assert ++actions<300;
                if (game.actor<0) game.advance();
                else if (game.actor==0 && game.minRaise(0)>0 && rng.nextInt(6)==0)
                    game.act(game.limit(0));
                else game.bot();
                assert Arrays.stream(game.stack).min().getAsInt()>=0;
                assert Arrays.stream(game.stack).sum()+(game.done?0:game.pot)==4000;
            }
            assert Arrays.stream(game.award).sum()==game.pot;
            game.start();
        }
        System.out.println("Holdem: 2598960 hands, split pots, blinds, privacy, replay and 10000 deals passed");
    }
}
