package pixelpc;

import java.nio.file.*;
import java.util.*;

public class RemovableDriveTest {
    public static void main(String[] args) throws Exception {
        var world=Files.createTempDirectory("drive-world");
        try {
            for (var model:Medium.values()) test(world,model);
        } finally {
            try (var files=Files.walk(world)) {
                for (var f:files.sorted(Comparator.reverseOrder()).toList()) Files.delete(f);
            }
        }
        System.out.println("HDD and SSD: transfer, capacity, concurrent readers, trash, independent worlds and limits passed");
    }

    static void test(Path world,Medium model) throws Exception {
        var disk=new Medium.Disk(model,UUID.randomUUID());
        assert Medium.fromPacket("r"+model.name())==model && Medium.fromPacket(model.name())==model;
        var host=Drive.mounted(world,disk);
        host.load();
        assert host.used()==0 && host.list(0).isEmpty();
        var queue=new ArrayList<byte[]>();
        var pc1=Drive.remote(host.snapshot(),queue::add,model);
        var reader=Drive.remote(host.snapshot(),null,model);
        assert pc1.put(0,0,"Docs",true).isEmpty();
        var source=new Drive.Entry(8,0,"Note.txt",false,"Привет 🌳");
        assert pc1.copy(1,source).isEmpty();
        assert pc1.copy(1,source).equals("duplicate");
        assert pc1.used()==8 && pc1.get(2).body().equals(source.body());
        for (var bytes:queue) {
            assert host.apply(bytes) && reader.follow(bytes);
            pc1.acknowledge();
        }
        assert reader.copy(0,source).equals("error") && !pc1.pending();
        var pc2=Drive.mounted(world,disk);
        pc2.load();
        assert pc2.get(2).body().equals(source.body()) && pc2.get(2).parent()==1;
        var different=Drive.mounted(world,new Medium.Disk(model,UUID.randomUUID()));
        different.load();
        assert different.used()==0;
        var away=Drive.mounted(world.resolve("other"),disk);
        away.load();
        assert away.used()==0;
        queue.clear();
        var mounted=Drive.remote(pc2.snapshot(),queue::add,model);
        for (int i=2;i<model.capacity/4;i++) assert mounted.put(0,0,"F"+i,false).isEmpty();
        assert mounted.used()==model.capacity && mounted.put(0,0,"Full",false).equals("noSpace");
        mounted.select(2);
        mounted.edit("x".repeat(257));
        assert mounted.noSpace() && mounted.text.equals(source.body());
        assert mounted.trash(3).isEmpty() && mounted.used()==model.capacity;
        assert mounted.purge(3).isEmpty() && mounted.used()==model.capacity-4;
        mounted.edit("y".repeat(257));
        mounted.save();
        assert !mounted.noSpace() && mounted.used()==model.capacity;
        for (var bytes:queue) assert pc2.apply(bytes);
        queue.clear();
        assert Drive.remote(pc2.snapshot(),null,model).used()==model.capacity;
        var oversized=Drive.remote(host.snapshot(),queue::add);
        oversized.select(2);
        oversized.edit("z".repeat(1024));
        oversized.save();
        assert !pc2.apply(queue.getFirst());
        assert pc2.get(2).body().length()==257 && pc2.used()==model.capacity;
    }
}
