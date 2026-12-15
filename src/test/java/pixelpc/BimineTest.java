package pixelpc;

import java.nio.file.Files;
import java.util.UUID;

public class BimineTest {
    private static String call(MineBank bank,MineBank.User user,String cmd,String expected) throws Exception {
        String result=bank.bimine(user,cmd,10000).message();
        assert result.startsWith(expected+" "):result;
        return result;
    }
    public static void main(String[] args) throws Exception {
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
        call(bank,a,"store 5 0 0 300","ok");
        call(bank,a,"store 5 0 0 300","stale");
        assert bank.steamine(a.id(),0)==300 && bank.library(a.id(),false).balance()==700;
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
        System.out.println("Bimine: shared quotes, conservation, replay, history, restart, MineBank and Steamine OK");
    }
}
