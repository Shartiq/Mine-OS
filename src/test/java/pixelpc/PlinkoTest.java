package pixelpc;

import java.nio.file.Files;
import java.util.UUID;

public final class PlinkoTest {
    public static void main(String[] args) throws Exception {
        int paths=0;
        for (int rows:new int[]{8,10,12}) {
            int previous=0;
            for (int risk=0;risk<3;risk++) {
                long total=0;
                for (int path=0;path<(1<<rows);path++) {
                    Plinko ball=new Plinko(rows,risk,path);
                    int bin=0;
                    for (int turn=0;turn<rows;turn++) {
                        assert ball.column(turn)==bin;
                        bin+=(path>>turn)&1;
                    }
                    assert ball.column(rows)==bin;
                    assert ball.factor(bin)==ball.factor(rows-bin);
                    assert ball.factor(bin)<=ball.factor(0);
                    assert ball.payout(123)==123*ball.factor(bin)/10;
                    total+=ball.payout(100);
                    paths++;
                }
                double average=total/(double)(1<<rows);
                assert average>92.8 && average<93.1;
                int peak=new Plinko(rows,risk,0).factor(0);
                assert peak>previous;
                previous=peak;
            }
        }
        assert paths==16128;
        assert new Plinko(12,2,4095).payout(18000000000000000L)==9000000000000000000L;
        var dir=Files.createTempDirectory("plinko");
        var bank=new MineBank(dir);
        var id=UUID.randomUUID();
        bank.execute(id,new MineBank.User(id,"Alice"),"daily 0",n->null,1000);
        bank.dime(id,"1 555",1001);
        for (String bad:new String[]{"drop 2 10 9 0","drop 2 10 12 3","drop 2 10 12 1 0","drop 2 0 8 0","drop 2 -1 8 0"})
            assert bank.dime(id,bad,1002).message().startsWith("invalid 2 445 555");
        assert bank.dime(id,"drop 2 556 8 0",1002).message().startsWith("low ");
        var result=bank.dime(id,"drop 2 555 12 2",1003);
        assert result.debit()==null;
        String[] row=result.message().lines().skip(1).findFirst().orElseThrow().split(" ");
        assert row.length==8 && row[4].equals("plinko") && row[5].equals("12") && row[6].equals("2");
        long paid=new Plinko(12,2,Integer.parseInt(row[7])).payout(555);
        assert result.message().startsWith("dropped 3 445 "+paid+"\n1003 "+(paid-555)+" "+paid+" 555 ");
        assert bank.dime(id,"drop 2 555 12 2",1004).message().equals(result.message().replaceFirst("dropped","stale"));
        assert new MineBank(dir).dime(id,"sync",1005).message().equals(result.message().replaceFirst("dropped","ok"));
        Files.delete(dir.resolve("bank.dat"));
        Files.delete(dir);
        System.out.println("Plinko: 16128 paths, 9 boards, all-in, payouts, validation, replay and restart OK");
    }
}
