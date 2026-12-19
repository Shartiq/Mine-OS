package pixelpc;

import java.util.UUID;
import java.nio.file.Files;

public final class MineMailTest {
    public static void main(String[] args) throws Exception {
        var dir=Files.createTempDirectory("mine-mail");
        var a=UUID.randomUUID();
        var b=UUID.randomUUID();
        var m=new MineMail(dir);
        assert m.request(a,"create","../unsafe",0).contains("|invalid|");
        assert m.request(a,"create","Alex",1).equals("alex@minemail|0|created|");
        assert m.request(b,"create","ALEX",1).contains("|taken|");
        assert m.request(a,"create","other",1).contains("|exists|");
        assert m.request(a,"send","",2).endsWith("|sent|");
        assert m.request(a,"send","",3).endsWith("|cooldown|");
        assert m.request(b,"inbox","",4).equals("|0||");
        String code=m.request(a,"inbox","",4).split("[|]")[3];
        assert code.matches("[0-9]{6}");
        assert m.request(a,"verify",code,302).contains("|expired|");
        m.request(a,"send","",303);
        for(int i=0;i<5;i++) m.request(a,"verify","bad",304);
        assert m.request(a,"verify","bad",305).contains("|locked|");
        m.request(a,"send","",335);
        code=m.request(a,"inbox","",336).split("[|]")[3];
        assert m.request(a,"verify",code,337).equals("alex@minemail|1|verified|");
        assert m.request(a,"verify",code,338).equals("alex@minemail|1||");
        assert new MineMail(dir).request(a,"status","",339).equals("alex@minemail|1||");
        try (var store=new MineIdStore(dir)) {
            assert store.dime(b,"0 100").join().message().equals("login");
            assert store.dime(b,"withdraw 0 1").join().message().equals("login");
            assert store.dime(a,"sync").join().message().equals("ok 0 0 0\n");
        }
        UUID owner=UUID.randomUUID();
        var bank=new MineBank(dir);
        var user=new MineBank.User(a,"Alex");
        bank.execute(owner,user,"daily 0",n->null,1000);
        try (var store=new MineIdStore(dir)) {
            for (String invalid:new String[]{"-1","0","1.1","10000000000","1 2"})
                assert store.dime(a,"1 "+invalid).join().message().startsWith("invalid ");
            assert store.dime(a,"1 1001").join().message().startsWith("funds ");
            var pay=store.dime(a,"1 125");
            var replay=store.dime(a,"1 125");
            assert pay.join().message().startsWith("done 2 875 125\n");
            assert replay.join().message().startsWith("stale 2 875 125\n");
        }
        bank=new MineBank(dir);
        assert bank.execute(owner,user,"sync",n->null,1001).message().contains("dime Dime -125");
        assert bank.dime(b,"sync",1002).message().equals("ok 0 0 0\n");
        assert bank.dime(a,"sync",1002).message().endsWith(" 125 125");
        for(int i=0;i<51;i++) assert bank.dime(a,(2+i)+" 1",1003+i).debit()!=null;
        var history=new MineBank(dir).dime(a,"sync",1100).message();
        assert history.lines().count()==51 && history.startsWith("ok 53 824 176\n1053 1 176\n");
        System.out.println("Dime wallet: registration, funds, replay, history, isolation and restart OK");
        int total=0,pairs=0,triples=0;
        for (int i=0;i<125;i++) {
            Slots s=new Slots(i);
            int left=s.symbol(0),second=s.symbol(1),third=s.symbol(2);
            assert 25*left+5*second+third==i;
            int expected=left!=second?0:second!=third?2:new int[]{5,8,12,20,30}[left];
            assert s.multiplier()==expected;
            total+=expected;
            if (expected==2) pairs++;
            if (expected>2) triples++;
        }
        assert total==115 && pairs==20 && triples==5;
        int nextCode=125;
        for (int width=4;width<=5;width++) {
            int size=width==4?625:3125;
            int[] prizes=width==4?new int[]{20,30,45,70,110}:new int[]{75,125,175,275,425};
            int sum=0;
            for (int digits=0;digits<size;digits++) {
                Slots result=new Slots(nextCode++);
                assert result.width()==width && result.equals(Slots.of(width,digits));
                int value=0,match=1;
                for (int i=0;i<width;i++) {
                    value=value*5+result.symbol(i);
                    if (i==match && result.symbol(i)==result.symbol(0)) match++;
                }
                assert value==digits;
                int expected=match==width?prizes[result.symbol(0)]:new int[]{0,0,2,5,15}[match];
                assert result.multiplier()==expected;
                sum+=expected;
            }
            assert sum*100==92*size;
        }
        try { new Slots(nextCode); throw new AssertionError(); } catch (IllegalArgumentException expected) {}
        try (var store=new MineIdStore(dir)) {
            assert store.dime(b,"spin 0 10").join().message().equals("login");
            for (String bad:new String[]{"spin 53 1.1","spin 53 -1","spin 53 0","spin 53 10 124","spin 53 9223372036854775808"})
                assert store.dime(a,bad).join().message().startsWith("invalid ");
            assert store.dime(a,"spin 53 200").join().message().startsWith("low ");
            var first=store.dime(a,"spin 53 25");
            var replay=store.dime(a,"spin 53 25");
            var response=first.join();
            assert response.debit()==null && response.message().startsWith("spun 54 824 ");
            assert replay.join().message().startsWith("stale 54 824 ");
            var row=response.message().lines().skip(1).findFirst().orElseThrow().split(" ");
            int delta=25*(new Slots(Integer.parseInt(row[4])).multiplier()-1);
            assert row[3].equals("25") && Integer.parseInt(row[1])==delta && Integer.parseInt(row[2])==176+delta;
            assert new MineBank(dir).dime(a,"sync",1101).message().equals(response.message().replaceFirst("spun","ok"));
            for (int width=4;width<=5;width++) {
                String request="spin "+(50+width)+" 1 "+width;
                String reply=store.dime(a,request).join().message();
                assert reply.startsWith("spun "+(51+width)+" ");
                var fields=reply.lines().skip(1).findFirst().orElseThrow().split(" ");
                var result=new Slots(Integer.parseInt(fields[4]));
                assert result.width()==width && result.multiplier()-1==Integer.parseInt(fields[1]);
                assert store.dime(a,request).join().message().startsWith("stale ");
                assert new MineBank(dir).dime(a,"sync",1101).message().equals(reply.replaceFirst("spun","ok"));
            }
        }
        System.out.println("Slots: all 3875 outcomes, RTP, wallet, authorization, replay and restart OK");
        Files.delete(dir.resolve("bank.dat"));
        Files.delete(dir.resolve("minemail.properties"));
        Files.delete(dir);
        System.out.println("MineMail: addresses, isolation, code expiry, throttling, lockout, restart and Dime signup OK");
    }
}