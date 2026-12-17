package pixelpc;

import java.nio.file.Files;
import java.util.UUID;

public final class CrashTest {
    public static void main(String[] args) throws Exception {
        assert Crash.multiplier(0)==100 && Crash.multiplier(7000)==316;
        assert Crash.multiplier(14000)==1000 && Crash.multiplier(28000)==10000 && Crash.multiplier(42000)==100000 && Crash.multiplier(Long.MAX_VALUE)==100000;
        assert Crash.stop(.95)==100 && Crash.stop(.46)==200 && Crash.stop(.01)==9200 && Crash.stop(.00009)==100001;
        var dir=Files.createTempDirectory("crash");
        var id=UUID.randomUUID();
        var bank=new MineBank(dir,()->.46);
        bank.execute(id,new MineBank.User(id,"Alex"),"daily 0",n->null,1000);
        bank.dimeAt(id,"1 500",1000);
        assert bank.dimeAt(id,"launch 2 1000",1001).message().startsWith("low ");
        assert bank.dimeAt(id,"launch 2 0",1001).message().startsWith("invalid ");
        assert bank.dimeAt(id,"launch 2 100",1002).message().startsWith("active 3 500 400 3 0 100\n");
        bank=new MineBank(dir,()->.95);
        for (String request:new String[]{"launch 2 100","spin 3 50","3 100","take 4","sync"})
            assert bank.dimeAt(id,request,2002).message().startsWith("active 3 500 400 3 1000 100\n");
        assert bank.dimeAt(id,"watch 3",2002).message().equals("flight 3 1000 100");
        assert bank.dimeAt(UUID.randomUUID(),"take 3",2002).message().startsWith("stale ");
        long paid=Crash.multiplier(3000);
        var result=bank.dimeAt(id,"take 3",4002);
        assert result.message().contains("100 crash "+paid+" 200");
        assert new MineBank(dir).dimeAt(id,"sync",4003).message().contains("100 crash "+paid+" 200");
        assert result.debit()==null && result.message().startsWith("cashed 4 500 "+(400+paid)+"\n");
        assert bank.dimeAt(id,"take 3",4003).message().equals(result.message().replaceFirst("cashed","stale"));
        bank.dimeAt(id,"launch 4 100",5000);
        assert bank.dimeAt(id,"take 5",5000).message().startsWith("bust 6 500 "+(300+paid)+"\n");
        bank=new MineBank(dir,()->0);
        bank.dimeAt(id,"launch 6 100",6000);
        var auto=new MineBank(dir).dimeAt(id,"sync",48000);
        assert auto.message().startsWith("cashed 8 500 "+(100200+paid)+"\n48 99900 ");
        assert auto.message().contains("100 crash 100000 100000") && auto.message().lines().count()==5;
        assert new MineBank(dir).dimeAt(id,"sync",49000).message().equals(auto.message().replaceFirst("cashed","ok"));
        assert Crash.Round.decode("1 0 100 1001").finish(42000,false)==1000;
        bank=new MineBank(dir,()->0);
        long all=100200+paid;
        for (int i=0;i<3;i++) {
            long start=50000L+i*50000L;
            String launch="launch "+(8+2*i)+" "+all;
            assert bank.dimeAt(id,launch,start).message().startsWith("active "+(9+2*i)+" 500 0 ");
            all*=1000;
            assert bank.dimeAt(id,"sync",start+42000).message().startsWith("cashed "+(10+2*i)+" 500 "+all+"\n");
        }
        assert Crash.payout(9000000000000000L,100000)==9000000000000000000L;
        assert bank.dimeAt(id,"launch 14 999999999999999999",200000).message().startsWith("low ");
        assert bank.dimeAt(id,"launch 14 "+all,200001).message().startsWith("active 15 500 0 ");
        all*=1000;
        assert bank.dimeAt(id,"sync",242001).message().startsWith("cashed 16 500 "+all+"\n");
        assert bank.dimeAt(id,"launch 16 "+all,242002).message().startsWith("limit 16 500 "+all+"\n");
        assert bank.dimeAt(id,"spin 16 "+all,242003).message().startsWith("spun 17 500 ");
        Files.delete(dir.resolve("bank.dat"));
        Files.delete(dir);
        System.out.println("Crash: server clock, secrecy, replay, cashout, crash, auto payout and restart OK");
    }
}
