package pixelpc;

import java.nio.file.Files;
import java.util.UUID;

public final class DimeWithdrawalTest {
    public static void main(String[] args) throws Exception {
        var dir=Files.createTempDirectory("dime-withdraw");
        var id=UUID.randomUUID();
        var user=new MineBank.User(id,"Alex");
        var bank=new MineBank(dir);
        bank.execute(id,user,"daily 0",n->null,1000);
        bank.dime(id,"1 525",1001);
        for (String bad:new String[]{"0","-1","1.00","10000000000","1 2",""})
            assert bank.dime(id,"withdraw 2 "+bad,1002).message().startsWith("invalid 2 475 525");
        assert bank.dime(id,"withdraw 2 526",1002).message().startsWith("shortfall 2 475 525");
        var first=bank.dime(id,"withdraw 2 125",1003);
        assert first.debit().balance()==600;
        assert first.message().startsWith("withdrawn 3 600 400\n1003 -125 400\n1001 525 525");
        assert bank.dime(id,"withdraw 2 125",1004).message().startsWith("stale 3 600 400");
        assert bank.dime(id,"withdraw 3 400",1005).message().startsWith("withdrawn 4 1000 0");
        bank=new MineBank(dir,()->0);
        assert bank.dime(id,"withdraw 3 400",1006).message().startsWith("stale 4 1000 0\n1005 -400 0");
        var history=bank.execute(id,user,"sync",n->null,1007).message();
        assert history.contains("dime Dime 125") && history.contains("dime Dime 400");
        String snapshot=bank.dime(id,"profile",1008).message();
        var stats=DimeStats.decode(snapshot.substring(8,snapshot.indexOf("\n--\n")));
        assert stats.sessionCount==0 && stats.games[DimeStats.ALL].net.signum()==0;
        assert bank.dime(UUID.randomUUID(),"sync",1008).message().equals("ok 0 0 0\n");

        bank.dime(id,"4 100",1010);
        for (int i=0;i<3;i++) {
            int time=1020+i*50;
            bank.dime(id,"launch "+(5+i*2)+" "+(100L*(long)Math.pow(1000,i)),time);
            assert bank.dime(id,"withdraw "+(6+i*2)+" 1",time+1).message().startsWith("active ");
            assert bank.dime(id,"sync",time+43).message().startsWith("cashed ");
        }
        assert bank.dime(id,"withdraw 11 "+MineBank.MAX,1200).message().startsWith("bankLimit 11 900 100000000000");
        assert bank.dime(id,"withdraw 11 "+(MineBank.MAX-900),1201).message().startsWith("withdrawn 12 "+MineBank.MAX+" ");
        assert bank.dime(id,"withdraw 12 1",1202).message().startsWith("bankLimit 12 ");
        System.out.println("Dime withdrawals, journal, replay, profile, active round and bank cap OK");
    }
}
