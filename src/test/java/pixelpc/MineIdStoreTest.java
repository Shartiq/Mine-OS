package pixelpc;

import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;

public class MineIdStoreTest {
    public static void main(String[] args) throws Exception {
        Path root=Files.createTempDirectory("mineid");
        UUID owner=UUID.randomUUID(), other=UUID.randomUUID();
        AtomicLong now=new AtomicLong();
        var a=Workstation.resolve(root,owner,"overworld",1);
        var b=Workstation.resolve(root,owner,"overworld",2);
        MineIdStore.Result first;
        try {
            try (var store=new MineIdStore(root,now::get)) {
                assert store.submit(owner,true,"../x","0000").join().status().equals("name");
                assert store.submit(owner,true,"Alex","abc").join().status().equals("pin");
                var register=store.submit(owner,true,"Alex","012345");
                var duplicate=store.submit(other,true,"aLeX","2345");
                first=register.join();
                assert first.status().equals("ok") && duplicate.join().status().equals("taken");
                assert !first.account().equals(a.account()) && !first.account().equals(b.account());
                assert !Files.readAllLines(root.resolve("id-alex.txt")).contains("012345");
                new MineProfile("Alex MC","hello",3).save(root,first.account());
                assert store.submit(other,false,"Alex","012345").join().status().equals("invalid");
                assert store.submit(owner,false,"alex","012345").join().equals(first);
            }
            try (var store=new MineIdStore(root,now::get)) {
                for (int i=1;i<=5;i++) {
                    var result=store.submit(owner,false,"Alex","9999").join();
                    assert result.status().equals(i==5?"wait":"invalid");
                    now.addAndGet(1_000_000_000L);
                }
                assert store.submit(owner,false,"Alex","012345").join().status().equals("wait");
                now.addAndGet(30_000_000_000L);
                var restored=store.submit(owner,false,"ALEX","012345").join();
                assert first.equals(restored);
                assert MineProfile.load(root,restored.account()).name().equals("Alex MC");
                var second=store.submit(owner,true,"Alex_Work","012345").join();
                assert second.status().equals("ok") && !second.account().equals(first.account());
                assert MineProfile.load(root,second.account()).equals(MineProfile.DEFAULT);
                var id=first.account();
                var viewer=second.account();
                assert store.banking(owner,id,"bi:open 0 0 0 1").join().message().startsWith("ok ");
                assert store.banking(owner,id,"bi:profile alex").join().message().startsWith("profile Alex true false ");
                assert store.banking(owner,viewer,"bi:profile Alex").join().message().equals("hidden");
                assert store.banking(owner,id,"bi:privacy 1 0 0 2").join().message().startsWith("ok ");
                assert store.banking(owner,viewer,"bi:profile aLeX").join().message().startsWith("profile Alex false true ");
                assert store.banking(owner,viewer,"bi:profile Unknown").join().message().equals("hidden");
                try {
                    store.banking(other,id,"bi:privacy 2 0 0 1").join();
                    throw new AssertionError("Owner mismatch accepted");
                } catch (java.util.concurrent.CompletionException expected) {
                    assert expected.getCause() instanceof NoSuchElementException;
                }
                assert !Files.readAllLines(root.resolve("id-alex.txt")).get(4)
                    .equals(Files.readAllLines(root.resolve("id-alex_work.txt")).get(4));
            }
            try (var otherWorld=new MineIdStore(root.resolve("another-world"))) {
                assert otherWorld.submit(owner,false,"Alex","012345").join().status().equals("invalid");
            }
        } finally {
            try (var files=Files.walk(root)) {
                for (var file:files.sorted(Comparator.reverseOrder()).toList()) Files.delete(file);
            }
        }
        System.out.println("MineID persistence, duplicate names, ownership, cooldown and world isolation passed");
    }
}
