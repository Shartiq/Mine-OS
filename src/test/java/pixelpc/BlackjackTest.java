package pixelpc;

import java.nio.file.Files;
import java.util.UUID;

public final class BlackjackTest {
    public static void main(String[] args) throws Exception {
        assert Blackjack.score("ANW")==12;
        assert Blackjack.score("ANF")==18;
        var shuffle=Blackjack.shuffle();
        assert shuffle.length()==52 && shuffle.chars().distinct().count()==52;
        assert Blackjack.Hand.deal(101,"ABJC").payout()==252;
        assert Blackjack.Hand.deal(101,"ANJW").payout()==101;
        assert Blackjack.Hand.deal(101,"BANJ").payout()==0;
        var soft=Blackjack.Hand.deal(100,"JAHF");
        assert soft.play("stand").payout()==200;
        var twice=Blackjack.Hand.deal(100,"EJFGK").play("double");
        assert twice.stake()==200 && twice.player().length()==3 && twice.payout()==400;
        assert Blackjack.Hand.deal(100,"JHGIK").play("hit").payout()==0;
        assert Blackjack.Hand.deal(100,"JHGFK").play("stand").payout()==200;
        assert Blackjack.Hand.deal(100,"EJFGBC").play("hit").outcome().equals("turn");
        var dir=Files.createTempDirectory("bj");
        var bank=new MineBank(dir);
        int open=0;
        for (int i=0;i<40;i++) {
            UUID id=UUID.randomUUID();
            bank.execute(id,new MineBank.User(id,"Alice"),"daily 0",null,1000);
            bank.dime(id,"1 1000",1001);
            assert bank.dime(id,"deal 2 1001",1002).message().startsWith("low ");
            int stake=i%2==0?1000:500;
            String deal=bank.dime(id,"deal 2 "+stake,1003).message();
            if (deal.startsWith("settled ")) {
                assert deal.contains(" bj ");
                continue;
            }
            open++;
            String[] fields=deal.split("\n")[0].split(" ");
            assert fields.length==8 && fields[6].length()==2 && fields[7].length()==1;
            assert fields[0].equals("dealt") && fields[3].equals(""+(1000-stake));
            bank=new MineBank(dir);
            assert bank.dime(id,"sync",1004).message().equals(deal.replaceFirst("dealt","ok"));
            assert bank.dime(id,"deal 2 500",1005).message().startsWith("stale ");
            assert bank.dime(id,"spin 3 1",1005).message().startsWith("bjActive ");
            String result;
            if (stake==1000) {
                assert bank.dime(id,"double 3",1006).message().startsWith("low ");
                result=bank.dime(id,"stand 3",1007).message();
            } else result=bank.dime(id,"double 3",1007).message();
            assert result.startsWith("settled 4 0 ") && result.contains(" 1000 bj ");
            String[] row=result.split("\n")[1].split(" ");
            assert Integer.parseInt(row[2])==1000+Integer.parseInt(row[1]);
            assert row[5].length()==(stake==1000?2:3);
            assert bank.dime(id,"stand 3",1008).message().equals(result.replaceFirst("settled","stale"));
        }
        assert open>0;
        Files.delete(dir.resolve("bank.dat"));
        Files.delete(dir);
        System.out.println("Blackjack: aces, soft 17, payouts, hole card, all-in, double, restart and replay OK");
    }
}
