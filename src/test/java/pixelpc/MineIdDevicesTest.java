package pixelpc;

import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;

public class MineIdDevicesTest {
    public static void main(String[] args) throws Exception {
        Path dir=Files.createTempDirectory("id-devices");
        UUID owner=UUID.randomUUID(), other=UUID.randomUUID(), a=UUID.randomUUID(), b=UUID.randomUUID();
        var clock=new AtomicLong();
        UUID id;
        String image=Base64.getEncoder().encodeToString(new byte[4608]);
        try {
            Path file=dir.resolve("id-fox.txt");
            try (var store=new MineIdStore(dir,clock::get)) {
                id=store.submit(owner,true,"Fox","0123").join().account();
            }
            // Recreate the 0.16.0 six-line layout before logging in with the new code.
            var legacy=new ArrayList<>(Files.readAllLines(file).subList(0,6));
            legacy.set(0,"v1");
            Files.write(file,legacy);
            try (var store=new MineIdStore(dir,clock::get)) {
                assert store.saved(owner,a,null).join().isEmpty();
                assert store.request(owner,null,a,"PC A","login","FOX","0123","remember").join().account().equals(id);
                assert store.saved(other,a,null).join().isEmpty();
                assert store.saved(owner,b,null).join().isEmpty();
                assert !store.saved(owner,b,id).join().getFirst().remembered();
                assert store.saved(owner,a,id).join().getFirst().remembered();
                assert store.request(owner,null,b,"PC B","login","Fox","0123","remember").join().devices().size()==2;
                assert store.request(other,id,b,"PC B","avatar","","",image).join().account()==null;
                assert store.request(owner,id,b,"PC B","avatar","","",image).join().avatar().equals(image);
                assert store.request(owner,id,a,"PC A","rename","Wolf","9999","").join().account()==null;
                clock.addAndGet(2_000_000_000L);
                assert store.request(owner,id,a,"PC A","rename","Wolf","0123","").join().account().equals(id);
                assert store.request(owner,id,a,"PC A","pin","","0123","4567").join().account().equals(id);
                assert store.request(owner,id,a,"PC A","revoke","","",b.toString()).join().devices().size()==1;
                assert store.saved(owner,b,null).join().isEmpty();
                assert store.submit(owner,true,"Fox","0000").join().account()!=null;
                assert store.request(owner,id,a,"PC A","rename","Fox","4567","").join().status().equals("taken");
            }
            try (var store=new MineIdStore(dir,clock::get)) {
                var saved=store.saved(owner,a,null).join().getFirst();
                assert saved.name().equals("Wolf") && saved.avatar().equals(image);
                assert store.submit(owner,false,"Wolf","0123").join().account()==null;
                clock.addAndGet(2_000_000_000L);
                assert store.request(owner,null,a,"PC A","login","Wolf","4567","").join().account().equals(id);
                assert store.saved(owner,a,null).join().isEmpty();
                assert !store.submit(owner,false,"Fox","0000").join().account().equals(id);
            }
        } finally {
            try (var files=Files.walk(dir)) {
                for (var f:files.sorted(Comparator.reverseOrder()).toList()) Files.delete(f);
            }
        }
        System.out.println("MineID migration, avatar, rename, PIN change and device revocation passed");
    }
}
