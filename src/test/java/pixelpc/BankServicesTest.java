package pixelpc;

import java.nio.file.*;
import java.util.*;
import pixelpc.BankRules.Career;

public class BankServicesTest {
    private final UUID owner=UUID.randomUUID();
    private final MineBank.User user=new MineBank.User(UUID.randomUUID(),"Test");
    private long now=100000;
    private MineBank bank;
    private long rev;
    private String[] header;
    private long balance;

    private void run(String command,String expected) throws Exception {
        String request=command.equals("sync")?command:command.replace("#",Long.toString(rev));
        var result=bank.execute(owner,user,request,n->null,now);
        header=result.message().lines().findFirst().orElseThrow().split(" ");
        assert header.length==19+Career.values().length;
        assert header[0].equals(expected):request+" -> "+header[0];
        assert Long.parseLong(header[3])==rev+(expected.equals("done")?1:0);
        if (!expected.equals("done")) assert balance==result.wallet().balance();
        balance=result.wallet().balance();
        rev=Long.parseLong(header[3]);
    }
    private void test(Path root) throws Exception {
        bank=new MineBank(root);
        run("daily #","done");
        run("pay # 0 gold","noCard");
        run("card # 0 issue","done");
        run("card # 1 issue","done");
        assert !header[11].equals(header[14]);
        run("card # 0 freeze","done");
        run("pay # 0 gold","locked");
        run("card # 1 limit","done");
        run("card # 1 limit","done");
        run("pay # 1 gold","cardLimit");
        run("pay # 1 unknown","invalid");
        long before=rev;
        run("pay # 1 midnight","done");
        assert balance==650;
        run("pay "+before+" 1 midnight","stale");
        run("pay # 1 midnight","owned");
        run("card # 0 freeze","done");
        run("pay # 0 gold","funds");
        run("deposit # 555","done");
        run("withdraw # 556","funds");
        run("withdraw # 455","done");
        assert balance==550 && header[8].equals("100");
        run("term # 99","minimum");
        run("term # 550","done");
        assert balance==0;
        now+=86399;
        bank=new MineBank(root);
        run("redeem #","wait");
        assert header[9].equals("550") && header[10].equals("1") && header[17].equals("1");
        now++;
        run("redeem #","done");
        assert balance==555;
        run("redeem #","wait");
        run("job # fake 0","invalid");
        assert Career.logistics.answer(23,3,0).equals("5");
        assert Career.developer.answer(45,0,0).equals("0054");
        for (var career:Career.values()) {
            for (int i=0;i<=45;i++) {
                int a=Integer.parseInt(header[6]),b=Integer.parseInt(header[7]);
                long previous=balance;
                if (career.interactive()) run("job # "+career+" zzzzz","wrong");
                String proof=career.interactive()?WorkShiftTest.solve(new WorkShift(career,a,b,i)):career.answer(a,b,i);
                run("job # "+career+" "+proof,"done");
                assert balance==previous+career.pay(i);
                assert header[19+career.ordinal()].equals(""+(i+1));
                run("job # accountant 0","wait");
                now+=60;
            }
            assert career.level(45)==10 && career.pay(45)==career.pay(0)+450;
        }
        run("pay # 0 gold","done");
        bank=new MineBank(root);
        run("sync","ok");
        assert header[17].equals("1") && header[18].equals("1") && header[21].equals("46") && header[header.length-1].equals("46");
        assert bank.library(user.id(),false).balance()==balance;
        var other=bank.execute(owner,new MineBank.User(UUID.randomUUID(),"Other"),"sync",n->null,now);
        assert other.message().startsWith("ok Other 0 0 ");
        assert other.message().trim().endsWith(" 0".repeat(11+Career.values().length));
    }

    public static void main(String[] args) throws Exception {
        var root=Files.createTempDirectory("minebank-services");
        try { new BankServicesTest().test(root); }
        finally {
            Files.deleteIfExists(root.resolve("bank.dat"));
            Files.delete(root);
        }
        System.out.println("Cards, payments, savings, careers, account isolation and restart passed");
    }
}
