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
    private static void verifyAdminCommands() {
        var dispatcher=new com.mojang.brigadier.CommandDispatcher<net.minecraft.commands.CommandSourceStack>();
        net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback.EVENT.invoker().register(
            dispatcher,null,net.minecraft.commands.Commands.CommandSelection.DEDICATED);
        var node=dispatcher.getRoot().getChild("mineos");
        var user=new net.minecraft.commands.CommandSourceStack(net.minecraft.commands.CommandSource.NULL,
            net.minecraft.world.phys.Vec3.ZERO,net.minecraft.world.phys.Vec2.ZERO,null,
            net.minecraft.server.permissions.PermissionSet.NO_PERMISSIONS,"test",
            net.minecraft.network.chat.Component.literal("test"),null,null);
        var admin=user.withPermission(net.minecraft.server.permissions.PermissionSet.ALL_PERMISSIONS);
        if (node==null || node.canUse(user) || !node.canUse(admin)) throw new AssertionError("Mine-OS permissions");
        String give="mineos give Trader 512.25";
        if (!dispatcher.parse(give,user).getReader().canRead()
                || dispatcher.parse(give,admin).getReader().canRead()) throw new AssertionError("Grant permissions");
        for (var key:ServerSettings.KEYS) {
            String command="mineos "+key+" false";
            if (!dispatcher.parse(command,user).getReader().canRead()
                    || dispatcher.parse(command,admin).getReader().canRead()) throw new AssertionError(command);
        }
    }
    public void onInitialize() {
        // --initSettings exits after registry freeze. Stacks cannot be created in mod init.
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try (var report = new java.io.PrintWriter("drive-check.txt")) {
                try {
                    TrackTransferTest.verify();
                    report.println("Track upload, restart, author and download passed");
                    verifyAdminCommands();
                    report.println("Mine-OS admin permissions and command parsing passed");
                    verify();
                    report.println("Independent peripherals, creative tab, search, icon, OS install, fallback, Retro PC, PC assembly, CPU M1-M3, hardware profiles, GPU, RAM, drive bay save/load and transfer passed");
                } catch (Throwable failure) {
                    failure.printStackTrace(report);
                }
            } catch (java.io.IOException failure) {
                throw new java.io.UncheckedIOException(failure);
            }
        },"Drive bay test"));
    }
    private static ItemStack item(String name) {
        var stack=new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath("pixelpc",name)));
        if (stack.isEmpty()) throw new AssertionError(name);
        return stack;
    }
    private static void add(Rig rig,String... ids) {
        for (var id:ids) if (!rig.insert(item(id)).isEmpty()) throw new AssertionError(id);
    }
    private static DriveBay reload(DriveBay bay,RegistryAccess access) {
        return (DriveBay)BlockEntity.loadStatic(BlockPos.ZERO,bay.getBlockState(),bay.saveWithFullMetadata(access),access);
    }
    private static void assembly(RegistryAccess access) {
        for (String chassis:java.util.List.of("tower_basic","tower","tower_pro")) {
            var bench=create("assembly_bench");
            add(bench.rig,chassis);
            int count=bench.rig.fanCount();
            if (count!=(chassis.equals("tower")?3:chassis.equals("tower_basic")?2:5))
                throw new AssertionError("Case fan count");
            for (int i=count-1;i>=0;i--) {
                if (!bench.rig.swapFan(i,Fan.stack(i+1)).isEmpty()) throw new AssertionError("Stock fan returned");
                bench=reload(bench,access);
                if (Fan.model(bench.rig.fan(i))!=i+1 || bench.rig.ready()) throw new AssertionError("Partial bench");
            }
            if (Fan.model(bench.rig.swapFan(0,Fan.stack(5)))!=1) throw new AssertionError("Fan exchange");
            add(bench.rig,"board_plus","cpu_m2");
            if (!bench.rig.insert(item("ram_32")).equals("plus")) throw new AssertionError("Plus limit");
            add(bench.rig,"ram_8","ram_16","gpu_8");
            if ((bench.rig.visuals()>>>18)!=(2 | 1<<2 | 2<<4)) throw new AssertionError("Mixed DIMMs");
            if (!bench.rig.finish().isEmpty()) throw new AssertionError("Missing CPU fan");
            bench.rig.swapFan(Fan.CPU,Fan.stack(2));
            bench=reload(bench,access);
            if (!bench.rig.canFinish() || !bench.rig.dryCooler()) throw new AssertionError("Dry bench");
            var dry=bench.rig.finish();
            var placed=create(chassis);
            if (!placed.rig.insert(dry).isEmpty() || !reload(placed,access).rig.dryCooler())
                throw new AssertionError("Dry cooler lost on placement or reload");
            if (!bench.rig.insert(dry).isEmpty() || !bench.rig.dryCooler()) throw new AssertionError("Dry item");
            bench.rig.swapFan(Fan.CPU,ItemStack.EMPTY);
            add(bench.rig,"thermal_paste_syringe");
            bench=reload(bench,access);
            if (bench.rig.pasteMask()!=ThermalPaste.CENTER) throw new AssertionError("Lost placement map");
            if (bench.rig.needsPaste() || !bench.rig.canMountCooler() || bench.rig.insert(item("thermal_paste_syringe")).isEmpty())
                throw new AssertionError("Paste state lost or duplicate accepted");
            bench.rig.swapFan(Fan.CPU,Fan.stack(2));
            int mask=bench.rig.fanMask();
            var pc=bench.rig.finish();
            if (!bench.rig.empty() || bench.rig.fanMask()!=0) throw new AssertionError("Bench not cleared");
            var installed=create(chassis);
            if (!installed.rig.insert(pc).isEmpty()) throw new AssertionError("Invalid fan build");
            installed=reload(installed,access);
            if (installed.rig.pasteMask()!=ThermalPaste.CENTER) throw new AssertionError("Lost map under cooler");
            if (installed.rig.dryCooler() || !installed.rig.ready() || installed.rig.fanMask()!=mask ||
                installed.getUpdateTag(access).getIntOr("CaseFans",0)!=mask) throw new AssertionError("Lost fans");
            int dropped=0;
            while (!installed.rig.empty()) if (Fan.model(installed.rig.undo())!=0) dropped++;
            if (dropped!=count+1) throw new AssertionError("Incorrect fan drops");
        }

        for (int processor=1;processor<=3;processor++) for (var gpu:new int[]{4,8,16}) {
            var bench=create("assembly_bench");
            if (!bench.rig.insert(item("ram_8")).equals("case")) throw new AssertionError("Missing tower");
            add(bench.rig,"tower","board_mini","cpu_m1");
            if (!bench.rig.insert(item("ram_32")).equals("mini")) throw new AssertionError("Mini limit");
            add(bench.rig,"ram_16");
            if (!bench.rig.insert(item("ram_8")).equals("full")) throw new AssertionError("Slots");
            if (!bench.rig.finish().isEmpty()) throw new AssertionError("No GPU");
            bench=reload(bench,access);
            add(bench.rig,"gpu_"+gpu);
            add(bench.rig,"thermal_paste_syringe");
            bench.rig.swapFan(Fan.CPU,Fan.stack(1));
            if (bench.rig.stage()!=6) throw new AssertionError("One DIMM");
            var pc=bench.rig.finish();
            if (!bench.rig.empty() || !bench.rig.insert(pc).isEmpty()) throw new AssertionError("Reassembly");
            for (var id:new String[]{"gpu_"+gpu,"ram_16","fan_frostik","cpu_m1","board_mini"})
                if (!bench.rig.undo().is(item(id).getItem())) throw new AssertionError("Removal "+id);
            add(bench.rig,"board_pro","cpu_m"+processor,"ram_32","ram_32","gpu_"+gpu);
            add(bench.rig,"thermal_paste_syringe");
            bench.rig.swapFan(Fan.CPU,Fan.stack(4));
            if (bench.rig.stage()!=7 || bench.rig.memory()!=64) throw new AssertionError("Pro limit");
            var tower=create("tower");
            int card=gpu==4?0:gpu==8?1:2;
            var preview=bench.visualState();
            if (preview.getValue(AssemblyBlock.CPU)!=processor-1 || preview.getValue(AssemblyBlock.GPU)!=card
                    || preview.getValue(AssemblyBlock.STEP)!=7) throw new AssertionError("Bench preview");
            tower.setBlockState(tower.getBlockState().setValue(ComputerBlock.LIT,true));
            var type=net.minecraft.world.level.BlockGetter.class;
            var world=(net.minecraft.world.level.BlockGetter)java.lang.reflect.Proxy.newProxyInstance(
                type.getClassLoader(),new Class<?>[]{type},(proxy,method,args)->switch (method.getName()) {
                    case "getBlockState" -> tower.getBlockState();
                    case "getBlockEntity" -> tower;
                    default -> throw new AssertionError(method);
                });
            if (DriveBay.running(world,BlockPos.ZERO)!=null) throw new AssertionError("Empty tower powered monitor");
            if (tower.visualState().getValue(ComputerBlock.LIT)) throw new AssertionError("Empty case powered");
            if (!tower.rig.insert(bench.rig.finish()).isEmpty()) throw new AssertionError("Placement");
            if (!tower.visualState().getValue(ComputerBlock.LIT) || tower.visualState().getValue(Hardware.VIEW)!=card+1
                    || tower.visualState().getValue(Hardware.Tower.LAYOUT)!=processor+2) throw new AssertionError("Tower layout");
            if (DriveBay.running(world,BlockPos.ZERO)!=tower) throw new AssertionError("No monitor power");
            tower.install(item("ssd_256"));
            var copy=reload(tower,access);
            var actual=PcSpecs.unpack(copy.specs().pack());
            if (!actual.equals(new PcSpecs(processor,64,gpu,Medium.ssd_256))) throw new AssertionError(actual);
            if (copy.rig.memory()!=64 || copy.rig.gpu()!=gpu || !tower.mounted().equals(copy.mounted()))
                throw new AssertionError("Tower reload");
            boolean eligible=processor>=2 && gpu>=8;
            if (copy.installSystem(Edition.PRO)!=eligible) throw new AssertionError("Pro requirements");
            var reboot=reload(copy,access);
            if (!tower.mounted().equals(reboot.mounted())) throw new AssertionError("OS changed SSD");
            if (eligible) {
                if (reboot.specs().system()!=Edition.PRO) throw new AssertionError("Pro not saved");
                var disk=reboot.take();
                if (reboot.specs().system()!=Edition.STANDARD || reboot.specs().installed()!=Edition.PRO)
                    throw new AssertionError("Safe mode");
                reboot.install(disk);
                if (reboot.specs().system()!=Edition.PRO) throw new AssertionError("Pro not restored");
            }
            if (!reboot.installSystem(Edition.RETRO) || !reload(reboot,access).specs().classic())
                throw new AssertionError("Retro install");
            if (!reboot.installSystem(Edition.LITE) || reload(reboot,access).specs().classic())
                throw new AssertionError("Lite install");
        }
    }
    private static void verifyPeripherals() {
        var monitor=BuiltInRegistries.BLOCK.getValue(Identifier.fromNamespaceAndPath("pixelpc","monitor"));
        var def=monitor.getStateDefinition();
        for (var facing:net.minecraft.core.Direction.Plane.HORIZONTAL) {
            var direction=net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING;
            var state=monitor.defaultBlockState().setValue(direction,facing);
            var mat=PixelPC.deskMat.defaultBlockState().setValue(direction,facing);
            for (String first:java.util.List.of("keyboard","mouse")) {
                var half=Hardware.fit(mat,item(first));
                if (half==mat || Hardware.fit(half,item(first))!=half) throw new AssertionError("Duplicate accessory");
                var complete=Hardware.fit(half,item(first.equals("keyboard")?"mouse":"keyboard"));
                if (!complete.is(PixelPC.deskMat) || complete.getValue(Hardware.DOCKED)!=Hardware.Grade.STANDARD || complete.getValue(Hardware.MOUSE)!=Hardware.Grade.STANDARD || complete.getValue(direction)!=facing)
                    throw new AssertionError("Kit assembly "+first);
            }
            var partial=Hardware.fit(state,item("mouse"));
            if (Hardware.fit(partial,item("desk_kit"))!=partial) throw new AssertionError("Occupied monitor");
            var assembled=Hardware.fit(Hardware.fit(state,item("webcam")),item("desk_kit"));
            for (String key:java.util.List.of("keyboard","keyboard_pro","keyboard_basic"))
                for (String mouse:java.util.List.of("mouse","mouse_basic","mouse_pro")) {
                    var fitted=Hardware.fit(Hardware.fit(state,item(key)),item(mouse));
                    if (!Hardware.detach(fitted,Hardware.DOCKED).is(item(key).getItem())
                            || !Hardware.detach(fitted,Hardware.MOUSE).is(item(mouse).getItem())
                            || Hardware.clearSlot(Hardware.clearSlot(fitted,Hardware.MOUSE),Hardware.DOCKED)!=state)
                        throw new AssertionError("Lost hardware grade");
                }
            for (var id:java.util.List.of("keyboard","mouse","desk_mat","webcam"))
                state=Hardware.fit(state,item(id));
            for (var slot:java.util.List.of("keyboard","mouse","desk_mat","webcam")) {
                if (assembled!=state) throw new AssertionError("Kit attachment");
                var axis=facing.getClockWise();
                double dx=switch(slot) { case "keyboard" -> 2; case "mouse" -> -5.5; default -> 0; };
                double dz=slot.equals("webcam")?1:slot.equals("desk_mat")?7.8:5.1;
                double y=slot.equals("webcam")?16:slot.equals("desk_mat")?0.14:0.7;
                var point=new net.minecraft.world.phys.Vec3((8+dx*axis.getStepX()+dz*facing.getStepX())/16,
                    y/16,(8+dx*axis.getStepZ()+dz*facing.getStepZ())/16);
                var hit=new net.minecraft.world.phys.BlockHitResult(point,net.minecraft.core.Direction.UP,BlockPos.ZERO,false);
                if (!Hardware.attachmentAt(state,BlockPos.ZERO,hit).getName().equals(slot))
                    throw new AssertionError(facing+" "+slot);
            }
        }
    }
    private static void verify() {
        // Settings-only startup skips world loading, so bind the vanilla item defaults here.
        var lookup=net.minecraft.data.registries.VanillaRegistries.createLookup();
        BuiltInRegistries.DATA_COMPONENT_INITIALIZERS.build(lookup).forEach(batch -> batch.apply());
        var access=RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
        var tab=BuiltInRegistries.CREATIVE_MODE_TAB.getOptional(
            Identifier.fromNamespaceAndPath("pixelpc","mine_os")).orElseThrow();
        tab.buildContents(new net.minecraft.world.item.CreativeModeTab.ItemDisplayParameters(
            net.minecraft.world.flag.FeatureFlags.DEFAULT_FLAGS,false,access));
        var expected=BuiltInRegistries.ITEM.keySet().stream().filter(id->id.getNamespace().equals("pixelpc"))
            .collect(java.util.stream.Collectors.toSet());
        expected.removeIf(id->java.util.Set.of("desk_kit","hdd_128","hdd_512").contains(id.getPath()));
        if (expected.isEmpty() || !tab.getIconItem().is(item("computer").getItem()))
            throw new AssertionError("Missing Mine-OS icon or items");
        for (var stacks:java.util.List.of(tab.getDisplayItems(),tab.getSearchTabDisplayItems())) {
            var actual=stacks.stream().map(stack->BuiltInRegistries.ITEM.getKey(stack.getItem())).toList();
            if (actual.size()!=expected.size() || !expected.equals(new java.util.HashSet<>(actual)))
                throw new AssertionError("Creative tab mismatch: "+actual);
            var paths=actual.stream().map(Identifier::getPath).toList();
            for (var group:java.util.List.of(
                    java.util.List.of("monitor_basic","monitor_pro","monitor"),
                    java.util.List.of("mouse_basic","mouse_pro","mouse"),
                    java.util.List.of("board_mini","board_plus","board_pro"),
                    java.util.List.of("hdd_500","hdd_3072","ssd_256","ssd_1024")))
                if (java.util.Collections.indexOfSubList(paths,group)<0)
                    throw new AssertionError("Creative tier order: "+paths);
        }
        var storeItems=new java.util.HashSet<>(AtmPrices.HARDWARE.keySet());
        storeItems.add("pixelpc:atm");
        storeItems.add("pixelpc:assembly_bench");
        if (!storeItems.equals(expected.stream().map(Object::toString).collect(java.util.stream.Collectors.toSet())))
            throw new AssertionError("Incomplete ATM hardware catalog");
        for (String id:AtmPrices.HARDWARE.keySet()) {
            var stock=new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(id)));
            if (stock.isEmpty() || AtmPrices.cost(id,stock.getMaxStackSize())<=0) throw new AssertionError(id);
        }
        for (String id:java.util.List.of("tower_basic","tower","tower_pro")) {
            var rig=new Rig();
            add(rig,id,"board_mini","cpu_m1","ram_8","gpu_4");
            add(rig,"thermal_paste_syringe");
            rig.swapFan(Fan.CPU,Fan.stack(3));
            var assembled=rig.finish();
            var chassis=create(id);
            if (!assembled.is(item(id).getItem()) || !chassis.rig.insert(assembled).isEmpty()
                    || !reload(chassis,access).rig.ready()) throw new AssertionError("Lost chassis "+id);
        }
        verifyPeripherals();
        var starter=create("assembly_bench");
        add(starter.rig,"tower","board_mini","cpu_m1","ram_8","gpu_4");
        var desktop=create("tower");
        add(starter.rig,"thermal_paste_syringe");
        starter.rig.swapFan(Fan.CPU,Fan.stack(3));
        if (!desktop.rig.insert(starter.rig.finish()).isEmpty()) throw new AssertionError("Starter placement");
        desktop.install(item("hdd_128"));
        if (!desktop.installSystem(Edition.LITE)) throw new AssertionError("Starter installation");
        var boot=reload(desktop,access).specs();
        if (boot.system()!=Edition.LITE || boot.installed()!=Edition.LITE || boot.ram()!=8
                || boot.gpu()!=4 || boot.disk()!=Medium.hdd_128) throw new AssertionError(boot);
        var laptop=create("minebook_one");
        var serial=laptop.address();
        var portable=item("minebook_one");
        if (serial==null || portable.getMaxStackSize()!=1 || !laptop.specs().equals(new PcSpecs(2,16,8,Medium.ssd_256))
                || !laptop.installSystem(Edition.PRO)) throw new AssertionError("MineBook hardware");
        laptop.heat.restore(1000,200,true,840);
        portable.applyComponents(reload(laptop,access).collectComponents());
        var moved=create("minebook_one");
        if (serial.equals(moved.address())) throw new AssertionError("Shared serial");
        moved.applyComponentsFromItemStack(portable);
        if (!moved.heat.locked() || moved.heat.degrees()!=100 || moved.heat.time()!=200 || moved.heat.duration()!=840)
            throw new AssertionError("MineBook lost thermal lock");
        if (!serial.equals(moved.address()) || moved.specs().system()!=Edition.PRO)
            throw new AssertionError("MineBook transfer");
        assembly(access);
        var old=create("computer");
        if (old.installSystem(Edition.STANDARD) || old.installSystem(Edition.PRO) ||
            !old.installSystem(Edition.LITE) || reload(old,access).specs().system()!=Edition.LITE)
            throw new AssertionError("Invalid selection on 4 GB monoblock");
        var cpu=BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath("pixelpc","cpu_m1"));
        if (cpu==null || new ItemStack(cpu).isEmpty() || DriveBay.models.containsKey(cpu)
                || !cpu.getDescriptionId().equals("item.pixelpc.cpu_m1"))
            throw new AssertionError("Missing processor or incorrect translation key");
        if (DriveBay.models.size()!=Medium.values().length) throw new AssertionError("Missing drive models");
        DriveBay.models.forEach((item,model)->{
            for (String id:java.util.List.of("tower","tower_pro")) {
                var windowed=create(id);
                add(windowed.rig,id,"board_pro","cpu_m3","ram_32","gpu_16");
                if (windowed.visualState().getValue(Hardware.WindowedTower.DRIVE)!=0) throw new AssertionError("Tray not empty");
                windowed.install(new ItemStack(item));
                var loaded=reload(windowed,access);
                if (loaded.visualState().getValue(Hardware.WindowedTower.DRIVE)!=model.ordinal()+1)
                    throw new AssertionError("Wrong drive preview "+model);
                loaded.setBlockState(loaded.visualState());
                loaded.take();
                if (loaded.visualState().getValue(Hardware.WindowedTower.DRIVE)!=0) throw new AssertionError("Stale drive");
            }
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
            if (!computer.specs().retro() || tower.specs().retro() || !computer.specs().equals(PcSpecs.retro(null)))
                throw new AssertionError("Retro profile must apply only to old computers");
            computer.install(restored.take());
            var retro=PcSpecs.unpack(reload(computer,access).specs().pack());
            if (!retro.retro() || retro.disk()!=model || retro.ram()!=4) throw new AssertionError("Retro disk/profile");
            if (restored.mounted()!=null || !original.equals(computer.mounted())) throw new AssertionError("Disk identity changed");
            restored.install(new ItemStack(item));
            if (original.equals(restored.mounted())) throw new AssertionError("Serial collision");
        });
    }
}
