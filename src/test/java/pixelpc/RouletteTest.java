package pixelpc;

import java.nio.file.Files;
import java.util.*;
import static pixelpc.Roulette.*;

public final class RouletteTest {
    public static void main(String[] args) throws Exception {
        assert FIELDS.size()==157 && new HashSet<>(FIELDS).size()==157;
        assert WHEEL.size()==37 && new HashSet<>(WHEEL).size()==37;
        for (int n=0;n<37;n++) {
            assert WHEEL.contains(n);
            assert covers(outside(1),n)==(n>0 && n%2==0);
            assert covers(outside(4),n)==(n%2==1);
            assert (covers(RED,n) || covers(outside(3),n))==(n!=0);
        }
        for (long field:FIELDS) {
            int sum=0;
            for (int n=0;n<37;n++) if (covers(field,n)) sum+=multiplier(field);
            assert sum==36;
        }
        for (String s:new String[]{"","-1:10","0:0","157:1","1:1,1:1","1:10,","0:9999999999999999999"}) {
            try { settle(s,100); throw new AssertionError(s); }
            catch (IllegalArgumentException expected) { assert expected.getMessage().equals("invalid"); }
        }
        try { settle("1:999999999999999999",Long.MAX_VALUE); throw new AssertionError(); }
        catch (ArithmeticException expected) {}
        var dir=Files.createTempDirectory("wheel");
        var bank=new MineBank(dir);
        UUID id=UUID.randomUUID();
        bank.execute(id,new MineBank.User(id,"Alice"),"daily 0",null,1000);
        bank.dime(id,"1 555",1001);
        assert bank.dime(id,"wheel 2 1:500,2:56",1002).message().startsWith("low 2 445 555");
        var ticket=new StringJoiner(",");
        for (int n=0;n<=36;n++) ticket.add(n+":15");
        String request="wheel 2 "+ticket;
        var receipt=bank.dime(id,request,1003);
        assert receipt.debit()==null && receipt.message().startsWith("rolled 3 445 540\n1003 -15 540 555 wheel ");
        assert bank.dime(id,request,1004).message().equals(receipt.message().replaceFirst("rolled","stale"));
        assert new MineBank(dir).dime(id,"sync",1005).message().equals(receipt.message().replaceFirst("rolled","ok"));
        var mixed=new StringJoiner(",");
        for (int i=0;i<FIELDS.size();i++) mixed.add(i+":1");
        var result=settle(mixed.toString(),157);
        long expected=FIELDS.stream().filter(f->covers(f,result.number())).mapToLong(Roulette::multiplier).sum();
        assert result.paid()==expected;
        Files.delete(dir.resolve("bank.dat"));
        Files.delete(dir);
        System.out.println("Roulette: 157 fields, overlapping payouts, all-in, replay and restart OK");
    }
}
