package pixelpc;

import java.util.UUID;
import java.nio.file.Path;

public enum Medium {
    hdd_128("HDD",128), hdd_512("HDD",512), ssd_256("SSD",256), ssd_1024("SSD",1024),
    hdd_500("HDD",500), hdd_3072("HDD",3072);
    public final String type;
    public final int capacity;
    Medium(String type,int capacity) { this.type=type; this.capacity=capacity; }

    public String label() { return type+" "+(capacity%1024==0?capacity/1024+" TB":capacity+" GB"); }
    public static Medium fromPacket(String action) {
        for (var model:values()) if (action.equals(model.name()) || action.equals("r"+model.name())) return model;
        return null;
    }
    // Allocation in game units. Each directory and each 256-character page takes 4 GB.
    static int cost(String body) { return 4*Math.max(1,Math.ceilDiv(body.length(),256)); }

    public record Disk(Medium model,UUID serial) {
        Path path(Path world) { return world.resolve("mine-os-drives").resolve(model.name()+"-"+serial+".vfs"); }
    }
}
