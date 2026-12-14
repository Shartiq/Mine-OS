package pixelpc;

import net.fabricmc.api.ModInitializer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;

// Fabric init-only integration test. Requires pixelpc as a mod dependency.
public class DriveBayTest implements ModInitializer {
    private static DriveBay create(String name) {
        var block=BuiltInRegistries.BLOCK.getValue(Identifier.fromNamespaceAndPath("pixelpc",name));
        return (DriveBay)((EntityBlock)block).newBlockEntity(BlockPos.ZERO,block.defaultBlockState());
    }
    public void onInitialize() {
        // --initSettings exits after registry freeze. Stacks cannot be created in mod init.
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try (var report = new java.io.PrintWriter("drive-check.txt")) {
                try {
                    verify();
                    report.println("Drive bay registration, insert, save/load and transfer passed");
                } catch (Throwable failure) {
                    failure.printStackTrace(report);
                }
            } catch (java.io.IOException failure) {
                throw new java.io.UncheckedIOException(failure);
            }
        },"Drive bay test"));
    }
    private static void verify() {
        // Settings-only startup skips world loading, so bind the vanilla item defaults here.
        var lookup=net.minecraft.data.registries.VanillaRegistries.createLookup();
        BuiltInRegistries.DATA_COMPONENT_INITIALIZERS.build(lookup).forEach(batch -> batch.apply());
        var access=RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        var cpu=BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath("pixelpc","cpu_m1"));
        if (cpu==null || new ItemStack(cpu).isEmpty() || DriveBay.models.containsKey(cpu)
                || !cpu.getDescriptionId().equals("item.pixelpc.cpu_m1"))
            throw new AssertionError("Missing processor or incorrect translation key");
        if (DriveBay.models.size()!=4) throw new AssertionError("Missing drive models");
        DriveBay.models.forEach((item,model)->{
            var tower=create("tower");
            var stack=new ItemStack(item);
            if (stack.getMaxStackSize()!=1) throw new AssertionError("Stackable drive");
            tower.install(stack);
            var original=tower.mounted();
            if (!stack.isEmpty() || original==null || original.model()!=model) throw new AssertionError("Insert failed");
            var saved=tower.saveWithFullMetadata(access);
            var restored=(DriveBay)BlockEntity.loadStatic(BlockPos.ZERO,tower.getBlockState(),saved,access);
            if (restored==null || !original.equals(restored.mounted())) throw new AssertionError("Drive lost on reload");
            var computer=create("computer");
            computer.install(restored.take());
            if (restored.mounted()!=null || !original.equals(computer.mounted())) throw new AssertionError("Disk identity changed");
            restored.install(new ItemStack(item));
            if (original.equals(restored.mounted())) throw new AssertionError("Serial collision");
        });
    }
}
