package pixelpc;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;

final class AssemblyBlock extends HorizontalDirectionalBlock implements EntityBlock {
    static final IntegerProperty STEP=IntegerProperty.create("step",0,7);
    static final IntegerProperty CASE=IntegerProperty.create("chassis",0,2);
    static final IntegerProperty CPU=IntegerProperty.create("cpu",0,2);
    static final IntegerProperty GPU=IntegerProperty.create("gpu",0,2);
    AssemblyBlock(Properties props) {
        super(props);
        registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH).setValue(STEP,0));
    }
    @Override protected MapCodec<AssemblyBlock> codec() { return simpleCodec(AssemblyBlock::new); }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) {
        b.add(FACING,STEP,CASE,CPU,GPU);
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING,ctx.getHorizontalDirection().getOpposite());
    }
    @Override public DriveBay newBlockEntity(BlockPos pos,BlockState state) { return new DriveBay(pos,state); }
    @Override protected InteractionResult useItemOn(ItemStack stack,BlockState state,Level level,BlockPos pos,
            Player player,InteractionHand hand,BlockHitResult hit) {
        if (hand==InteractionHand.MAIN_HAND) interact(level,pos,player,stack);
        return InteractionResult.SUCCESS;
    }
    @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,
            Player player,BlockHitResult hit) {
        interact(level,pos,player,ItemStack.EMPTY);
        return InteractionResult.SUCCESS;
    }
    @Override protected void tick(BlockState state,net.minecraft.server.level.ServerLevel level,BlockPos pos,
                                  net.minecraft.util.RandomSource random) {
        if (level.getBlockEntity(pos) instanceof DriveBay bay) level.setBlockAndUpdate(pos,bay.visualState());
    }
    private void interact(Level level,BlockPos pos,Player player,ItemStack stack) {
        if (!(player instanceof ServerPlayer user) || !user.mayBuild()
                || !(level.getBlockEntity(pos) instanceof DriveBay bay)) return;
        var rig=bay.rig;
        String message;
        if (!stack.isEmpty()) {
            String issue=rig.insert(stack);
            if (!issue.isEmpty()) { hint(user,issue); return; }
            stack.consume(1,user);
            message=rig.hint();
        } else {
            boolean undo=user.isShiftKeyDown();
            var item=undo?rig.undo():rig.finish();
            if (item.isEmpty()) { hint(user,rig.hint()); return; }
            message=undo?rig.hint():"done";
            if (!user.addItem(item)) user.drop(item,false);
        }
        bay.setChanged();
        level.setBlockAndUpdate(pos,bay.visualState());
        level.playSound(null,pos,SoundEvents.LEVER_CLICK,SoundSource.BLOCKS,0.6F,0.75F+rig.stage()*0.1F);
        hint(user,message);
    }
    private static void hint(ServerPlayer user,String key) {
        user.sendSystemMessage(Component.translatable("gui.pixelpc.pc."+key),true);
    }
}
