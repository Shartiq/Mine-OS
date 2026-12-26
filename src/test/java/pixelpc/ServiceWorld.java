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
    public static void run(ServerPlayer player,BlockPos pos,ItemStack tower,int step) {
        var level=player.level();
        if (step==0) {
            var block=Block.byItem(tower.getItem());
            level.setBlockAndUpdate(pos,block.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,Direction.WEST));
            block.setPlacedBy(level,pos,level.getBlockState(pos),player,tower);
            var bay=(DriveBay)level.getBlockEntity(pos);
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
            var cooler=bay.rig.fan(Fan.CPU).copy();
            state.useWithoutItem(level,player,hit);
            if (!bay.rig.needsPaste()) throw new AssertionError("Cooler removal");
            state.useItemOn(cooler,level,player,InteractionHand.MAIN_HAND,hit);
            if (bay.rig.canFinish() || cooler.isEmpty()) throw new AssertionError("Skipped paste");
            var paste=new ItemStack(PixelPC.paste);
            state.useItemOn(paste,level,player,InteractionHand.MAIN_HAND,hit);
            if (!paste.isEmpty() || !bay.rig.canMountCooler()) throw new AssertionError("Paste replacement");
            state.useItemOn(cooler,level,player,InteractionHand.MAIN_HAND,hit);
            if (!bay.rig.canFinish() || !cooler.isEmpty()) throw new AssertionError("Cooler replacement");
        }
    }
}
