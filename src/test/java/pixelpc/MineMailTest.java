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
        Files.delete(dir.resolve("bank.dat"));
        Files.delete(dir.resolve("minemail.properties"));
        Files.delete(dir);
        System.out.println("MineMail: addresses, isolation, code expiry, throttling, lockout, restart and Dime signup OK");
    }
}