package pixelpc;

import net.minecraft.world.item.Item;
import java.util.HashMap;
import java.util.Map;

enum PcPart {
    board_mini(1), board_plus(2), board_pro(2), cpu_m1(1), cpu_m2(2), cpu_m3(3),
    ram_8(8), ram_16(16), ram_32(32),
    gpu_4(4), gpu_8(8), gpu_16(16);

    final int size;
    PcPart(int size) { this.size=size; }
    private static final Map<Item,PcPart> parts=new HashMap<>();
    void bind(Item item) { parts.put(item,this); }
    static PcPart of(Item item) { return parts.get(item); }
    boolean cpu() { return this==cpu_m1 || this==cpu_m2 || this==cpu_m3; }
    boolean board() { return this==board_mini || this==board_plus || this==board_pro; }
    boolean ram() { return this==ram_8 || this==ram_16 || this==ram_32; }
    boolean gpu() { return this==gpu_4 || this==gpu_8 || this==gpu_16; }
}
