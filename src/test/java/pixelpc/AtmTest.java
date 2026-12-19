package pixelpc;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipFile;

public class AtmTest {
    private static AtmSale parse(String data) { return AtmSale.parse(data.split(" "),0); }
    public static void main(String[] args) throws Exception {
        try (var client=new ZipFile(".tools/client.jar")) {
            for (var id:AtmPrices.ITEMS.keySet()) {
                assert client.getEntry("assets/minecraft/items/"+id+".json")!=null:id;
                assert AtmPrices.total(id,64)==64L*AtmPrices.ITEMS.get(id);
            }
        }
        assert AtmPrices.total("oak_log",64)==640;
        assert AtmPrices.total("diamond",2)==1600;
        for (var bad:List.of("1 2 diamond 2 1600","0 36 diamond 2 1600","0 2 diamond 2 99999",
                "0 1 stone 1 1","0 1 diamond 0 0","0 2 diamond 65 52000","0 1 diamond -1 -800"))
            assert parse(bad)==null:bad;
        for (var item:AtmPrices.SHOP.keySet()) {
            assert AtmPrices.cost(item,1)>AtmPrices.total(item,1);
            assert !item.endsWith("_ore") && !item.startsWith("raw_");
        }
        var purchase=parse("0 buy diamond 1 1000");
        assert purchase!=null && purchase.buying();
        for (String bad:List.of("1 buy diamond 1 1000","0 buy diamond 1 800","0 buy diamond_ore 1 1000",
                "0 buy ender_pearl 17 2669","0 buy diamond 0 0","0 buy diamond 65 65000")) assert parse(bad)==null;
        assert MineBank.grantAmount("512")==51200 && MineBank.grantAmount("0.01")==1;
        for (var bad:List.of("-1","0","0.001","1e6","NaN","100000000","1.234"))
            assert MineBank.grantAmount(bad)==0;
        var sale=parse("0 2 diamond 2 1600");
        var root=Files.createTempDirectory("atm");
        var owner=UUID.randomUUID();
        int[] stack={8};
        UUID account;
        try {
            try (var store=new MineIdStore(root)) {
                account=store.submit(owner,true,"Trader","123456").join().account();
                store.library(account,true).join();
                long value=sale.settle(store,account,()->{stack[0]-=2;return 2;},()->stack[0]=8);
                assert stack[0]==6 && value==1600;
                var result=store.banking(owner,account,"sync").join();
                assert result.message().contains("atm diamond:2 1600");
                assert result.wallet().mine();
                try {
                    sale.settle(store,account,()->{stack[0]--;return 1;},()->stack[0]=6);
                    throw new AssertionError("Partial sale");
                } catch (IOException expected) { assert stack[0]==6; }
                assert purchase.settle(store,account,()->{stack[0]++;return 1;},()->stack[0]=6)==600;
                assert stack[0]==7 && store.banking(owner,account,"sync").join().message().contains("atm diamond:1 -1000");
                assert purchase.settle(store,account,()->{stack[0]++;return 1;},()->stack[0]=7)==-1;
                assert stack[0]==7;
                try {
                    purchase.settle(store,account,()->0,()->stack[0]=7);
                    throw new AssertionError("No space");
                } catch (IOException expected) { assert stack[0]==7; }
                var max=UUID.randomUUID();
                Files.writeString(Files.createDirectories(root.resolve("libraries")).resolve(max+".txt"),
                    new GameLibrary(MineBank.MAX,false).encode());
                assert sale.settle(store,max,()->{stack[0]-=2;return 2;},()->stack[0]=6)==-1 && stack[0]==6;
            }
            try (var store=new MineIdStore(root)) {
                assert store.library(account,false).join().balance()==600;
                assert store.banking(owner,account,"send 0 Missing 1").join().message().startsWith("stale ");
                assert store.grantEmers("Unknown",1).join()==null;
                assert store.grantEmers("Trader",-1).join().wallet()==null;
                assert store.grantEmers("Trader",MineBank.MAX).join().wallet()==null;
                var grant=store.grantEmers("trader",MineBank.grantAmount("512.25")).join();
                assert grant.id().equals(account) && grant.wallet().balance()==51825 && grant.wallet().mine();
            }
            try (var store=new MineIdStore(root)) {
                var result=store.banking(owner,account,"sync").join();
                assert result.wallet().balance()==51825 && result.message().contains("adminGrant - 51225");
                Files.move(root.resolve("bank.dat"),root.resolve("saved.dat"));
                Files.createDirectory(root.resolve("bank.dat"));
                try {
                    sale.settle(store,account,()->{stack[0]-=2;return 2;},()->stack[0]=7);
                    throw new AssertionError("Committed despite write failure");
                } catch (IOException expected) {
                    assert stack[0]==7 && store.library(account,false).join().balance()==51825;
                }
            }
        } finally {
            try (var files=Files.walk(root)) {
                for (var path:files.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
        System.out.println("ATM: "+AtmPrices.ITEMS.size()+" items, quotes, replay, history, rollback and restart passed");
    }
}
