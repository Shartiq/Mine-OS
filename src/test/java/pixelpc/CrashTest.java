package pixelpc;

import java.nio.file.Files;
import java.util.UUID;

public final class CrashTest {
    public static void main(String[] args) throws Exception {
        assert Crash.multiplier(0)==100 && Crash.multiplier(7000)==316;
        assert Crash.multiplier(14000)==1000 && Crash.multiplier(Long.MAX_VALUE)==1000;
        assert Crash.stop(.95)==100 && Crash.stop(.46)==200 && Crash.stop(.01)==1001;
        var dir=Files.createTempDirectory("crash");
        var id=UUID.randomUUID();
        var bank=new MineBank(dir,()->.46);
        bank.execute(id,new MineBank.User(id,"Alex"),"daily 0",n->null,1000);
        bank.dimeAt(id,"1 500",1000);
        assert bank.dimeAt(id,"launch 2 1000",1001).message().startsWith("low ");
        assert bank.dimeAt(id,"launch 2 1",1001).message().startsWith("invalid ");
        assert bank.dimeAt(id,"launch 2 100",1002).message().startsWith("active 3 500 400 3 0 100\n");
        bank=new MineBank(dir,()->.95);
        for (String request:new String[]{"launch 2 100","spin 3 50","3 100","take 4","sync"})
            assert bank.dimeAt(id,request,2002).message().startsWith("active 3 500 400 3 1000 100\n");
        assert bank.dimeAt(id,"watch 3",2002).message().equals("flight 3 1000 100");
        assert bank.dimeAt(UUID.randomUUID(),"take 3",2002).message().startsWith("stale ");
        long paid=Crash.multiplier(3000);
        var result=bank.dimeAt(id,"take 3",4002);
        assert result.debit()==null && result.message().startsWith("cashed 4 500 "+(400+paid)+"\n");
        assert bank.dimeAt(id,"take 3",4003).message().equals(result.message().replaceFirst("cashed","stale"));
        bank.dimeAt(id,"launch 4 100",5000);
        assert bank.dimeAt(id,"take 5",5000).message().startsWith("bust 6 500 "+(300+paid)+"\n");
        bank=new MineBank(dir,()->0);
        bank.dimeAt(id,"launch 6 100",6000);
        var auto=new MineBank(dir).dimeAt(id,"sync",20000);
        assert auto.message().startsWith("cashed 8 500 "+(1200+paid)+"\n20 900 ");
        assert auto.message().contains("100 crash 1000") && auto.message().lines().count()==5;
        assert new MineBank(dir).dimeAt(id,"sync",21000).message().equals(auto.message().replaceFirst("cashed","ok"));
        Files.delete(dir.resolve("bank.dat"));
        Files.delete(dir);
        System.out.println("Crash: server clock, secrecy, replay, cashout, crash, auto payout and restart OK");
    }
}
