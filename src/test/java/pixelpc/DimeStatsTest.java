package pixelpc;

import java.nio.file.Files;
import java.util.Properties;
import java.util.UUID;

public final class DimeStatsTest {
    private static DimeStats profile(MineBank bank,UUID id,long ms) throws Exception {
        String result=bank.dimeAt(id,"profile",ms).message();
        assert result.startsWith("profile\n");
        return DimeStats.decode(result.substring(8,result.indexOf("\n--\n")));
    }
    public static void main(String[] args) throws Exception {
        var data=new Properties();
        String key="dimeHistory.test";
        data.setProperty(key,"500 100 1000 100 wheel 5\n400 0 900 100 bj AQ KA push\n300 -50 900 100 plinko 8 1 11\n200 -100 950 100 crash -200\n100 50 1050 100 0\n99 1000 1000");
        var stats=DimeStats.read(data,key);
        var all=stats.games[DimeStats.ALL];
        assert all.rounds()==5 && all.wins==2 && all.losses==2 && all.draws==1;
        assert all.net.signum()==0 && all.paid().intValue()==500 && all.bestPaid==200;
        assert stats.sessionCount==1 && stats.sessions.getFirst().start==100 && !stats.partial;
        for (int i=0;i<5;i++) assert stats.games[i].rounds()==1 && stats.sessions.getFirst().games[i]==1;
        DimeStats.record(data,key,"2299 50 1050 100 wheel 0");
        for (int i=1;i<=55;i++) DimeStats.record(data,key,(2299+1800*i)+" -100 0 100 1");
        stats=DimeStats.read(data,key);
        all=stats.games[DimeStats.ALL];
        assert all.rounds()==61 && all.streak==0 && all.bestStreak==2 && all.net.intValue()==-5450;
        assert stats.sessionCount==56 && stats.sessions.size()==50 && stats.sessions.getFirst().start==101299;
        data.setProperty("old","10 0 50 10 1\n".repeat(50));
        DimeStats.record(data,"old","20 50 100");
        data.remove("old");
        assert DimeStats.read(data,"old").partial && DimeStats.read(data,"old").games[0].rounds()==50;

        var dir=Files.createTempDirectory("dime-profile");
        var id=UUID.randomUUID();
        var bank=new MineBank(dir,()->.46);
        bank.execute(id,new MineBank.User(id,"Alex"),"daily 0",n->null,1000);
        bank.dimeAt(id,"1 500",1000);
        bank.dimeAt(id,"launch 2 100",1002);
        assert profile(bank,id,2002).sessionCount==0;
        bank.dimeAt(id,"take 3",4002);
        bank.dimeAt(id,"take 3",4003);
        bank=new MineBank(dir,()->.95);
        var crash=profile(bank,id,4004).games[1];
        assert crash.rounds()==1 && crash.bestProfit==Crash.multiplier(3000)-100;
        bank.dimeAt(id,"launch 4 100",5000);
        assert profile(bank,id,6000).games[1].losses==1;
        assert profile(bank,id,7000).games[DimeStats.ALL].rounds()==2;
        assert profile(bank,UUID.randomUUID(),7000).sessionCount==0;
    }
}
