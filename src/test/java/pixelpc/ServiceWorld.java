package pixelpc;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

// In the preview runner's disposable survival world, use actual block interactions.
public final class ServiceWorld {
    // Use identical clean six-fan cooling to isolate the effect of the actual mount.
    private static int stress(DriveBay bay) {
        var cooling=new TowerCooling();
        cooling.configure(true,100);
        cooling.configure(false,100);
        int fans=149796; // six Arc fans
        for (int i=0;i<60;i++) cooling.sample(bay.specs(),fans,TowerCooling.Load.FULL,i*20,bay.rig.coverage());
        var status=TowerCooling.Status.read(cooling.wire(fans,0,bay.rig.dryCooler()));
        if (status.missingPaste()!=bay.rig.dryCooler()) throw new AssertionError("Paste sensor");
        return status.cpu();
    }

    private static ItemStack part(String name) {
        return new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(
            net.minecraft.resources.Identifier.fromNamespaceAndPath("pixelpc",name)));
    }
    public static void workshop(ServerPlayer player,BlockPos bench,boolean sale) {
        var bay=(DriveBay)player.level().getBlockEntity(bench);
        var hand=InteractionHand.MAIN_HAND;
        var original=player.getItemInHand(hand);
        int cartons=0;
        for (var key:net.minecraft.core.registries.BuiltInRegistries.ITEM.keySet()) {
            if (!key.getNamespace().equals("pixelpc") || !key.getPath().startsWith("box_")) continue;
            String sku=key.getPath().substring(4);
            player.setItemInHand(hand,part(key.getPath()));
            for (String prefix:new String[]{"bag_","cap_",""}) {
                var before=player.getItemInHand(hand);
                before.getItem().use(player.level(),player,hand);
                before.getItem().use(player.level(),player,hand);
                var after=player.getItemInHand(hand);
                if (!after.is(part(prefix+sku).getItem()) || after.getCount()!=1)
                    throw new AssertionError("Unpack "+prefix+sku);
            }
            if (sku.equals("psu_750")) player.getInventory().setItem(20,player.getItemInHand(hand));
            cartons++;
        }
        if (cartons!=19) throw new AssertionError("Carton count "+cartons);
        System.out.println("TH-23 all 19 cartons unpacked to the matching parts");
        player.setItemInHand(hand,original);
        for (int i=0;i<Cables.COUNT;i++) {
            var rig=ServiceOrders.fixture(i);
            if (!rig.post(false).equals(Cables.fault(i)) || !rig.finish().isEmpty()) throw new AssertionError("fault "+i);
            rig.connect(i,i,Cables.REAR_ROUTE);
            if (!rig.post(true).isEmpty()) throw new AssertionError("repair "+i);
        }
        var high=new Rig();
        for (var id:new String[]{"tower_pro","board_pro","cpu_m3","ram_32","gpu_16"}) high.insert(part(id));
        high.swapFan(Fan.CPU,part("fan_arc"));
        if (!high.post(true).isEmpty()) throw new AssertionError("Old power");
        high.startWiring();
        for (int watts:new int[]{300,450,750}) {
            if (watts!=300) high.insert(part("psu_"+watts));
            for (int i=0;i<Cables.COUNT;i++) high.connect(i,i,0);
            high=Rig.load(high.contents());
            int trim=watts==300?0:watts==450?1:2;
            if ((high.visuals()>>>Rig.SUPPLY_SHIFT)!=trim) throw new AssertionError("PSU trim "+watts);
            if (high.watts()!=watts || !high.post(true).equals(watts==300?"P06":watts==450?"P07":""))
                throw new AssertionError("Power "+watts+" "+high.post(true));
            if (watts==450) high.takeSupply();
        }
        high.swapFan(Fan.CPU,ItemStack.EMPTY);
        high.applyPaste(ThermalPaste.CENTER,1);
        high.swapFan(Fan.CPU,part("fan_arc"));
        if (!sale) return;
        bay.rig=high;
        if (!ServiceOrders.act(player,bay,2).equals("paid24") || ServiceOrders.act(player,bay,2).equals("paid24")
                || !bay.rig.empty()) throw new AssertionError("Sale replay");
        int total=0;
        for (int i=0;i<36;i++) if (player.getInventory().getItem(i).is(Items.EMERALD)) {
            total+=player.getInventory().getItem(i).getCount();
            player.getInventory().setItem(i,ItemStack.EMPTY);
        }
        if (total!=24) throw new AssertionError("Wrong payout "+total);
        System.out.println("TH-07/09/23/26 PSU legacy, 300/450/750, cable repair, packaging and sale replay OK");
    }
    public static void payout(ServerPlayer player,int expected) {
        int total=0;
        for (int i=0;i<36;i++) if (player.getInventory().getItem(i).is(Items.EMERALD)) {
            total+=player.getInventory().getItem(i).getCount();
            player.getInventory().setItem(i,ItemStack.EMPTY);
        }
        if (total!=expected) throw new AssertionError("Repair payout "+total);
        player.inventoryMenu.broadcastChanges();
        System.out.println("TH-26 correct payout "+total);
    }
    public static void demo(ServerPlayer player,BlockPos src,BlockPos dest) {
        var level=player.level();
        var origin=(DriveBay)level.getBlockEntity(src);
        level.setBlockAndUpdate(dest,origin.getBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,Direction.WEST)
            .setValue(ComputerBlock.LIT,false));
        var copy=(DriveBay)level.getBlockEntity(dest);
        copy.rig=Rig.load(origin.rig.contents());
        copy.setRgb(18);
        if (!ComputerBlock.setPower(level,dest,true)) throw new AssertionError("RGB demo");
    }
    public static void cableView(ServerPlayer player,BlockPos pos,boolean rear,boolean back) {
        var level=player.level();
        var bay=(DriveBay)level.getBlockEntity(pos);
        for (int i=0;i<Cables.COUNT;i++)
            bay.rig.connect(i,i,rear?Cables.REAR_ROUTE:Cables.FRONT_ROUTE);
        var state=bay.getBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,back?Direction.EAST:Direction.WEST);
        level.setBlockAndUpdate(pos,state);
        level.sendBlockUpdated(pos,state,state,2);
    }
    public static void switchOff(ServerPlayer player,BlockPos dest) {
        if (!ComputerBlock.setPower(player.level(),dest,false)) throw new AssertionError("RGB off");
    }
    public static void lights(ServerPlayer player,BlockPos pos) {
        var bay=(DriveBay)player.level().getBlockEntity(pos);
        if (bay.rig.watts()!=750 || bay.rig.supply().isEmpty()) throw new AssertionError("PSU lost");
        bay.setRgb(46);
        bay.setRgb(72);
        if (bay.rgb()!=46) throw new AssertionError("RGB");
        var registries=player.level().registryAccess();
        var copy=(DriveBay)net.minecraft.world.level.block.entity.BlockEntity.loadStatic(pos,bay.getBlockState(),
            bay.saveWithFullMetadata(registries),registries);
        if (copy==null || copy.rgb()!=46 || copy.rig.watts()!=750) throw new AssertionError("World save");
        if (!ComputerBlock.setPower(player.level(),pos,true)) throw new AssertionError("Power on");
        System.out.println("TH-10 RGB and PSU survived block entity save/load");
    }
    public static void checkSsd(ServerPlayer player,BlockPos pos) {
        var level=player.level();
        var bay=(DriveBay)level.getBlockEntity(pos);
        boolean quick=Boolean.getBoolean("pixelpc.quick");
        if (bay.rig.reversed()!=(quick?0:2) || bay.rig.intake(1)==quick || bay.rig.intake(2)) throw new AssertionError("Placed flow");
        var restoredRig=Rig.load(bay.rig.contents());
        if (restoredRig.cables()!=(quick?127 | 127<<7:127 | 15<<7 | 112<<14)) throw new AssertionError("Cable restore");
        restoredRig.unplug(Cables.ATX);
        if (!restoredRig.finish().isEmpty()) throw new AssertionError("Unwired PC issued");
        if (restoredRig.reversed()!=(quick?0:2)) throw new AssertionError("Flow restore");
        var removed=restoredRig.swapFan(1,ItemStack.EMPTY);
        if (restoredRig.reversed()!=0 || removed.has(net.minecraft.core.component.DataComponents.CUSTOM_DATA))
            throw new AssertionError("Leaked mount orientation");
        var disk=DriveBay.find(level,pos);
        if (disk==null || disk.model()!=Medium.ssd_256 || !bay.rig.ssd().isEmpty()) throw new AssertionError("SSD transfer");
        var path=level.getServer().getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT);
        var files=Drive.mounted(path,disk);
        files.load();
        files.edit("TH-16");
        files.save();
        var original=bay.take();
        var replacement=DriveBay.models.entrySet().stream().filter(e->e.getValue()==Medium.ssd_1024).findFirst().orElseThrow();
        bay.install(new ItemStack(replacement.getKey()));
        var other=Drive.mounted(path,DriveBay.find(level,pos));
        other.load();
        if (other.capacity()!=1024 || !other.list(0).isEmpty()) throw new AssertionError("SSD isolation");
        bay.take();
        bay.install(original);
        var restored=Drive.mounted(path,DriveBay.find(level,pos));
        restored.load();
        if (!disk.equals(bay.mounted()) || !restored.get(files.current()).body().equals("TH-16"))
            throw new AssertionError("SSD data lost");
        System.out.println("TH-16 SSD 256 -> 1024 -> 256, serial and file restored");
    }

    public static void run(ServerPlayer player,BlockPos pos,ItemStack tower,int step) {
        var level=player.level();
        if (step==0) {
            var block=Block.byItem(tower.getItem());
            level.setBlockAndUpdate(pos,block.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,Direction.WEST));
            block.setPlacedBy(level,pos,level.getBlockState(pos),player,tower);
            var bay=(DriveBay)level.getBlockEntity(pos);
            if (bay.rig.dryCooler()) throw new AssertionError("Legacy tower marked dry");
            bay.cooling.power(true,0);
            bay.cooling.power(false,52000);
            bay.syncFans();
            return;
        }
        var state=level.getBlockState(pos);
        var hit=new BlockHitResult(Vec3.atCenterOf(pos),Direction.NORTH,pos,false);
        if (step==1 || step==3) {
            player.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);
            player.setShiftKeyDown(true);
            try { state.useWithoutItem(level,player,hit); }
            finally { player.setShiftKeyDown(false); }
            if (level.getBlockState(pos).getValue(Hardware.Tower.OPEN)!=(step==1))
                throw new AssertionError("Panel did not toggle");
        } else if (step==2) {
            var brush=new ItemStack(Items.BRUSH);
            state.useItemOn(brush,level,player,InteractionHand.MAIN_HAND,hit);
            var bay=(DriveBay)level.getBlockEntity(pos);
            int fresh=stress(bay);
            var cooler=bay.rig.fan(Fan.CPU).copy();
            state.useWithoutItem(level,player,hit);
            if (!bay.rig.needsPaste()) throw new AssertionError("Cooler removal");
            state.useItemOn(cooler,level,player,InteractionHand.MAIN_HAND,hit);
            if (!bay.rig.canFinish() || !cooler.isEmpty() || !bay.rig.dryCooler())
                throw new AssertionError("Dry cooler installation");
            int dry=stress(bay);
            cooler=bay.rig.fan(Fan.CPU).copy();
            // The first removal can put the returned cooler in the selected hotbar slot.
            player.setItemInHand(InteractionHand.MAIN_HAND,ItemStack.EMPTY);
            state.useWithoutItem(level,player,hit);
            if (!bay.rig.needsPaste()) throw new AssertionError("Dry cooler removal");
            boolean dryRun=Boolean.getBoolean("pixelpc.dry");
            var paste=dryRun?new ItemStack(PixelPC.paste):player.getInventory().getItem(18);
            int expected=dryRun?12:switch (bay.rig.chassis()) { case 1 -> 8; case 0 -> 4; default -> 0; };
            if (!Rig.syringe(paste) || ThermalPaste.remaining(paste)!=expected+4)
                throw new AssertionError("Did not reuse previous syringe");
            var ops=level.registryAccess().createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE);
            var saved=ItemStack.CODEC.encodeStart(ops,paste).getOrThrow();
            var decoded=ItemStack.CODEC.parse(ops,saved).getOrThrow();
            if (ThermalPaste.remaining(decoded)!=expected+4) throw new AssertionError("Syringe reload");
            state.useItemOn(paste,level,player,InteractionHand.MAIN_HAND,hit);
            if (ThermalPaste.remaining(paste)!=expected || (expected==0 && !paste.isEmpty()) || bay.rig.coverage()!=100 || bay.rig.needsPaste() || !bay.rig.canMountCooler()) throw new AssertionError("Paste replacement");
            state.useItemOn(cooler,level,player,InteractionHand.MAIN_HAND,hit);
            if (bay.rig.dryCooler() || !bay.rig.canFinish() || !cooler.isEmpty()) throw new AssertionError("Cooler replacement");
            System.out.println("TH-14 remaining doses "+ThermalPaste.remaining(paste));
            int restored=stress(bay);
            if (dry<TowerCooling.THROTTLE || restored!=fresh || dry<=fresh)
                throw new AssertionError("Thermal contact "+fresh+"/"+dry+"/"+restored);
            System.out.println("TH-11 CPU fresh/dry/restored "+fresh+"/"+dry+"/"+restored);
        }
    }
}
