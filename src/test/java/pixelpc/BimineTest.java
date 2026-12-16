package pixelpc;

import java.nio.file.Files;
import java.util.UUID;

public class BimineTest {
    private static String call(MineBank bank,MineBank.User user,String cmd,String expected) throws Exception {
        String result=bank.bimine(user,cmd,10000).message();
        assert result.startsWith(expected+" "):result;
        return result;
    }
    private static String[] stats(Bimine.Account a,int field) {
        return a.snapshot("Test","sync").split("\n")[0].split(" ")[field].split(":");
    }
    private static void accounting() {
        var data=new java.util.Properties();
        var id=UUID.randomUUID();
        var c=Bimine.Coin.MTC;
        var a=new Bimine.Account(data,id,500000,1);
        assert a.apply("open 0 0 0 1").equals("ok");
        assert a.apply("in 1 0 0 500000").equals("ok");
        var limits=stats(a,10);
        for (int i=0;i<3;i++) {
            long qty=Long.parseLong(limits[7+i]),budget=500000/(4>>i);
            assert c.quote(10000,qty)<=budget && c.quote(10000,qty+1)>budget;
        }
        assert a.apply("buy 2 0 10000 100").equals("ok");
        data.setProperty("bi.bp.MTC","12000");
        long second=12000L*100000000+9900;
        assert a.apply("buy 3 0 "+second+" 300").equals("ok");
        long cost=c.quote(10000,100)+c.quote(second,300);
        var position=stats(a,10);
        assert Long.parseLong(position[0])==cost;
        assert Long.parseLong(position[2])==cost*2500000;
        assert java.util.Arrays.equals(java.util.Arrays.copyOfRange(position,10,13),new String[]{"100","200","400"});
        data.remove("bi."+id+".basis.MTC");
        assert java.util.Arrays.equals(stats(a,10),position); // 0.40 log recovery
        var incomplete=(java.util.Properties)data.clone();
        incomplete.remove("bi."+id+".log");
        var legacy=new Bimine.Account(incomplete,id,0,1);
        assert stats(legacy,10)[0].equals("-1") && stats(legacy,9)[0].equals("-1");
        assert stats(legacy,9)[2].equals(stats(a,9)[2]);
        assert legacy.apply("sell 4 0 "+(second-300)+" 400").equals("ok");
        assert stats(legacy,9)[0].equals("0");
        long key=second-300,sale=-c.quote(key,-200);
        assert a.apply("sell 4 0 "+key+" 200").equals("ok");
        assert stats(a,10)[2].equals(position[2]);
        var totals=stats(a,9);
        assert Long.parseLong(totals[0])==Math.round(cost/2.0);
        assert Long.parseLong(totals[3])==sale-cost+Math.round(cost/2.0);
        assert Long.parseLong(totals[2])==Long.parseLong(totals[3])+Long.parseLong(totals[4]);
        assert a.store(0,100,5,key+200).equals("ok");
        assert stats(a,10)[2].equals(position[2]);
        var restored=new Bimine.Account((java.util.Properties)data.clone(),id,0,2);
        assert java.util.Arrays.equals(stats(restored,9),stats(a,9));
        long left=Long.parseLong(stats(a,10)[12]);
        assert a.apply("sell 6 0 "+(second+100-left)+" "+left).equals("ok");
        assert stats(a,9)[0].equals("0") && stats(a,9)[4].equals("0");
        assert stats(a,9)[2].equals(stats(a,9)[3]);
        assert a.apply("sell 6 0 "+(second+100-left)+" "+left).equals("stale");
    }
    public static void main(String[] args) throws Exception {
        accounting();
        var path=Files.createTempDirectory("bimine-test");
        var bank=new MineBank(path);
        var a=new MineBank.User(UUID.randomUUID(),"Alpha");
        var b=new MineBank.User(UUID.randomUUID(),"Beta");
        for (var user:new MineBank.User[]{a,b}) {
            bank.execute(user.id(),user,"daily 0",name->null,10000);
            call(bank,user,"in 0 0 10000 100","join");
            call(bank,user,"open 0 0 0 1","ok");
            call(bank,user,"in 1 0 10000 900","ok");
            call(bank,user,"in 1 0 10000 900","stale");
            assert bank.library(user.id(),false).balance()==100;
        }
        call(bank,a,"buy 2 0 10000 1000","funds");
        call(bank,a,"buy 2 0 10000 10","ok");
        call(bank,b,"buy 2 0 10000 10","stale");
        call(bank,b,"sell 2 0 9990 10","coins");
        call(bank,b,"out 2 0 0 -10","invalid");
        bank=new MineBank(path);
        assert call(bank,a,"sync","sync").split("\n")[1].startsWith("10 ");
        call(bank,a,"sell 3 0 9990 10","ok");
        call(bank,a,"out 4 0 0 600","ok");
        call(bank,a,"store 5 0 0 300","invalid");
        call(bank,a,"redeem 5 0 10000 100","invalid");
        call(bank,a,"buy 5 0 10000 6","ok");
        assert bank.profile(b.id(),a).equals("hidden");
        call(bank,a,"privacy 6 0 0 2","ok");
        String view=bank.profile(b.id(),a);
        assert view.startsWith("profile Alpha false true ") && !view.contains(a.id().toString());
        assert !view.contains("buy") && !view.contains("out") && !view.contains("700 ");
        assert bank.profile(a.id(),a).startsWith("profile Alpha true true ");
        assert bank.coinFund(a.id(),0,500,7,9994).status().equals("coins");
        assert bank.coinFund(a.id(),0,100,7,9994).status().equals("ok");
        assert bank.coinFund(a.id(),0,100,7,9994).status().equals("stale");
        assert bank.steamine(a.id(),0)==100 && bank.library(a.id(),false).balance()==700;
        call(bank,a,"sell 8 0 9997 3","ok");
        assert call(bank,a,"sync","sync").startsWith("sync Alpha 700 200 ");
        assert call(new MineBank(path),a,"mail","sync").equals(call(bank,a,"sync","sync"));
        call(bank,a,"privacy 9 0 0 1","ok");
        assert bank.profile(b.id(),a).equals("hidden");
        assert bank.steamine(b.id(),0)==0 && bank.library(b.id(),false).balance()==100;
        for (var c:Bimine.Coin.values()) {
            long n=c.initial,x=n/10;
            assert c.price(n-x)>c.price(n);
            assert c.quote(n,x)==-c.quote(n-x,-x);
            assert c.quote(n,x*2)==c.quote(n,x)+c.quote(n-x,x);
            assert c.quote(n,n)==0;
        }
        for (int i=0;i<120;i++) {
            boolean buy=i%2==0;
            call(bank,b,(buy?"buy ":"sell ")+(2+i)+" 0 "+(buy?10000:9999)+" 1","ok");
        }
        String report=call(bank,b,"sync","sync");
        assert report.split("\n")[1].split(",").length==96 && report.lines().count()==36;
        assert report.split(" ")[3].equals("900");
        var rng=new java.util.Random(27);
        bank.market(10060,rng);
        var quote=bank.coinFund(b.id(),0,0,0,0);
        for (var c:Bimine.Coin.values()) {
            long key=quote.keys()[c.ordinal()];
            assert c.stock(key)==c.initial && c.price(key)!=c.price(c.initial);
            assert c.quote(key,c.initial/2)>2*c.quote(key,c.initial/4);
        }
        assert call(bank,b,"sync","sync").equals(call(new MineBank(path),b,"sync","sync"));
        call(bank,b,"buy 122 0 10000 1","stale");
        call(bank,b,"buy 122 0 "+quote.keys()[0]+" 2","ok");
        bank.market(10120,rng);
        assert bank.coinFund(b.id(),0,10,123,quote.keys()[0]-2).status().equals("stale");
        assert bank.steamine(b.id(),0)==0;
        var states=new java.util.Properties();
        var regimes=new java.util.HashSet<String>();
        boolean up=false,down=false;
        var marketModes=new java.util.HashSet<String>();
        int strong=0,extreme=0;
        var archive=path.resolve("bimine-prices.csv");
        long count=Files.readAllLines(archive).size();
        assert count>96;
        Files.writeString(archive,"unfinished",java.nio.file.StandardOpenOption.APPEND);
        new MineBank(path).market(10180,rng);
        assert Files.readAllLines(archive).size()==count+1 && !Files.readString(archive).contains("unfinished");
        long last=10000;
        for (int i=0;i<1500;i++) {
            Bimine.advance(states,i,rng);
            regimes.add(states.getProperty("bi.trend.DOG"));
            long bp=Long.parseLong(states.getProperty("bi.bp.DOG"));
            assert bp>=1800 && bp<=42000;
            marketModes.add(states.getProperty("bi.regime"));
            double change=Math.abs((double)bp/last-1);
            if (change>.35) extreme++;
            else if (change>.05) strong++;
            assert change<=.601;
            up|=bp-last>200; down|=last-bp>200;
            last=bp;
        }
        assert strong>70 && extreme>0 && extreme<strong/4;
        assert marketModes.containsAll(java.util.List.of("bull","bear","crash","recovery","sideways"));
        for (var coin:Bimine.Coin.values()) {
            for (long bp:new long[]{1800,10000,42000}) {
                long f=bp*100000000+coin.initial;
                long qty=coin.initial*9/10;
                assert coin.quote(f,qty)>0;
                assert coin.quote(f,qty)==-coin.quote(f-qty,-qty);
                assert coin.quote(f,qty+1)==0;
            }
        }
        assert up && down && regimes.size()==3;
        assert states.getProperty("bi.timeline").split(",").length==64;
        System.out.println("Bimine: shared quotes, conservation, replay, history, restart, MineBank and Steamine OK");
    }
}
