package pixelpc;

import java.nio.file.*;
import java.util.*;

public class MineBankTest {
    public static void main(String[] args) throws Exception {
        var root=Files.createTempDirectory("minebank");
        UUID owner=UUID.randomUUID(),other=UUID.randomUUID();
        try {
            UUID a,b;
            try (var store=new MineIdStore(root)) {
                a=store.submit(owner,true,"Alice","111111").join().account();
                b=store.submit(other,true,"Bobby","222222").join().account();
                Files.writeString(Files.createDirectories(root.resolve("libraries")).resolve(a+".txt"),"v1 33 1");
                assert store.banking(owner,a,"daily 0").join().wallet().equals(new GameLibrary(1033,true));
                assert store.banking(owner,a,"send 1 Alice 2").join().message().startsWith("self ");
                assert store.banking(owner,a,"send 1 Missing 2").join().message().startsWith("unknown ");
                assert store.banking(owner,a,"send 1 Bobby 1034").join().message().startsWith("funds ");
                assert store.banking(owner,a,"send 1 Bobby -5").join().message().startsWith("invalid ");
                var pay=store.banking(owner,a,"send 1 BOBBY 125");
                var replay=store.banking(owner,a,"send 1 Bobby 125");
                assert pay.join().credited().balance()==125 && pay.join().wallet().balance()==908;
                assert replay.join().message().startsWith("stale ");
                assert store.library(a,false).join().equals(new GameLibrary(908,true));
                try {
                    store.banking(other,a,"daily 2").join();
                    throw new AssertionError("Wrong owner");
                } catch (java.util.concurrent.CompletionException expected) {}
            }
            try (var store=new MineIdStore(root)) {
                var result=store.banking(other,b,"sync").join();
                assert result.wallet().balance()==125 && result.message().contains("receive Alice 125");
                assert store.banking(owner,a,"sync").join().message().contains("send Bobby -125");
                assert store.banking(owner,a,"daily 2").join().message().startsWith("wait ");
            }
            var bank=new MineBank(root);
            var user=new MineBank.User(UUID.randomUUID(),"Alt");
            var state=bank.execute(owner,user,"daily 0",n->null,1000);
            assert state.message().startsWith("wait ");
            String[] fields=state.message().lines().findFirst().orElseThrow().split(" ");
            int answer=Integer.parseInt(fields[6])+Integer.parseInt(fields[7]);
            assert bank.execute(owner,user,"job 0 999",n->null,1000).message().startsWith("wrong ");
            assert bank.execute(owner,user,"job 0 "+answer,n->null,1000).wallet().balance()==200;
            assert bank.execute(owner,user,"job 1 "+answer,n->null,1059).message().startsWith("wait ");
            for (int i=0;i<52;i++)
                state=bank.execute(owner,user,"daily "+(i+1),n->null,2_000_000_000L+i*86400L);
            assert state.message().lines().count()==51 && state.wallet().balance()==52200;
            UUID id=user.id();
            assert bank.steamine(id,0)==0 && bank.steamine(id,-1)==-1;
            var view=bank.fund(id,0,-1);
            assert bank.fund(id,-10,view.revision()).status().equals("invalidSum");
            assert bank.fund(id,52201,view.revision()).status().equals("bankLow");
            var deposit=bank.fund(id,1234,view.revision());
            assert deposit.bank().balance()==50966 && deposit.credit()==1234;
            assert new MineBank(root).fund(id,1234,view.revision()).status().equals("changed");
            assert bank.steamine(id,-500)==734 && bank.steamine(id,100)==834;
            var restored=new MineBank(root).fund(id,0,-1);
            assert restored.bank().balance()==50966 && restored.credit()==834 && bank.steamine(a,0)==0;
            assert bank.execute(owner,user,"sync",n->null,1000).message().contains("topup Steamine -1234");
            System.out.println("Steamine wallet: isolation, funding, replay, history and restart OK");
            Files.writeString(root.resolve("bank.dat"),"corrupted");
            try {
                new MineBank(root).library(a,true);
                throw new AssertionError("Reset damaged wallet");
            } catch (java.io.IOException expected) {}
            assert Files.readString(root.resolve("bank.dat")).equals("corrupted");
        } finally {
            try (var files=Files.walk(root)) {
                for (var path:files.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
        System.out.println("MineBank transfer, replay, history, rewards, migration and corruption passed");
    }
}
