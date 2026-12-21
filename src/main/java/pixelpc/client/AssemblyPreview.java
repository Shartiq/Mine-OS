package pixelpc.client;

import java.nio.file.*;
import java.util.UUID;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import pixelpc.Assembly;
import pixelpc.Fan;
import pixelpc.Rig;

// Isolated client screenshot fixture, only enabled by src/test/preview.ps1 -Assembly.
final class AssemblyPreview extends AssemblyScreen {
    private int ticks;
    private final ItemStack[] inventory;
    static AssemblyPreview create() {
        // Standalone screenshot tours run before the client joins a world.
        var lookup=net.minecraft.data.registries.VanillaRegistries.createLookup();
        net.minecraft.core.registries.BuiltInRegistries.DATA_COMPONENT_INITIALIZERS.build(lookup)
            .forEach(batch->batch.apply());
        return new AssemblyPreview();
    }
    private AssemblyPreview() {
        super(new Assembly.View(BlockPos.ZERO,UUID.randomUUID(),ItemContainerContents.EMPTY,"open"));
        inventory=java.util.stream.Stream.of("fan_arc","fan_pearl","fan_frostik","fan_noctis","fan_hush","gpu_8",
            "tower_pro","board_pro","cpu_m3","ram_16","gpu_16").map(AssemblyScreen::item).toArray(ItemStack[]::new);
    }
    @Override protected ItemStack inventory(int i) { return i<inventory.length?inventory[i]:ItemStack.EMPTY; }
    @Override public void tick() {
        ++ticks;
        Path out=Path.of(System.getProperty("pixelpc.preview"));
        if (ticks==14 || ticks==30 || ticks==46 || ticks==62) {
            var parts=new java.util.ArrayList<ItemStack>();
            for (var id:new String[]{ticks==62?"tower_basic":ticks==46?"tower":"tower_pro","board_pro","cpu_m3","ram_16","ram_16","gpu_16"})
                parts.add(item(id));
            parts.add(Fan.stack(4));
            parts.add(Fan.stack(5));
            while (parts.size()<11) parts.add(ItemStack.EMPTY);
            parts.add(Fan.stack(2));
            rig=Rig.load(ItemContainerContents.fromItems(parts));
            if (ticks==14) rig=new Rig();
            if (ticks==30) mouseScrolled(width*2/3,height/2,0,1);
        }
        if (ticks==12 || ticks==26 || ticks==42 || ticks==58 || ticks==78) {
            var file=out.resolve("assembly-"+ticks+".png");
            Screenshot.takeScreenshot(minecraft.getMainRenderTarget(),img->{
                try (img) { img.writeToFile(file); }
                catch (java.io.IOException ex) { throw new java.io.UncheckedIOException(ex); }
            });
        }
        if (ticks==86) {
            try { Files.writeString(out.resolve("done.txt"),"Assembly preview complete"); }
            catch (java.io.IOException ex) { throw new java.io.UncheckedIOException(ex); }
            minecraft.stop();
        }
    }
}
