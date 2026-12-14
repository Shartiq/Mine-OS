package pixelpc;

import java.nio.file.*;
import java.util.UUID;

public class GameLibraryTest {
    public static void main(String[] args) throws Exception {
        var root=Files.createTempDirectory("mineid-library");
        var account=UUID.randomUUID();
        var broken=UUID.randomUUID();
        var file=Files.createDirectories(root.resolve("libraries")).resolve(broken+".txt");
        try {
            var wallet=new GameLibrary(150,false);
            assert wallet.purchase(151).equals(wallet);
            assert wallet.purchase(100).purchase(100).equals(new GameLibrary(50,true));
            try (var store=new MineIdStore(root)) {
                assert store.library(account,false).join().equals(GameLibrary.EMPTY);
                var first=store.library(account,true);
                var second=store.library(account,true);
                assert first.join().mine() && first.join().equals(second.join());
                assert !store.library(UUID.randomUUID(),false).join().mine();
            }
            try (var store=new MineIdStore(root)) {
                assert store.library(account,false).join().mine();
                Files.writeString(file,"damaged");
                try {
                    store.library(broken,true).join();
                    throw new AssertionError("Corrupted library accepted");
                } catch (java.util.concurrent.CompletionException expected) {
                    assert expected.getCause() instanceof IllegalArgumentException;
                }
                assert Files.readString(file).equals("damaged");
            }
        } finally {
            Files.deleteIfExists(root.resolve("bank.dat"));
            Files.deleteIfExists(file);
            Files.deleteIfExists(file.getParent());
            Files.deleteIfExists(root);
        }
        System.out.println("MineID library, balance, duplicate claims, restart and isolation passed");
    }
}
