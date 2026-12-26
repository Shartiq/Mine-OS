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
