package pixelpc;

import com.mojang.serialization.MapCodec;
import java.util.Map;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.redstone.Orientation;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.POWERED;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.*;

public final class TelevisionBlock extends HorizontalDirectionalBlock {
    private static final MapCodec<TelevisionBlock> CODEC=simpleCodec(TelevisionBlock::new);
    private static final Map<Direction,VoxelShape> SHAPES=Shapes.rotateHorizontal(Shapes.or(
        box(0,3,7,16,13,9),box(4,0,5,12,1,11),box(7,1,7,9,3,9)));
    TelevisionBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH).setValue(LIT,true).setValue(POWERED,false));
    }
    protected MapCodec<TelevisionBlock> codec() { return CODEC; }
    protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
        builder.add(FACING,LIT,POWERED);
    }
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING,context.getHorizontalDirection().getOpposite())
            .setValue(POWERED,context.getLevel().hasNeighborSignal(context.getClickedPos()));
    }

    public static boolean isOn(BlockState state) {
        return state.getBlock() instanceof TelevisionBlock && state.getValue(LIT);
    }

    private void update(ServerLevel level,BlockPos pos,BlockState next) {
        if (level.setBlockAndUpdate(pos,next) && !next.getValue(LIT)) LiveTv.powerOff(level,pos);
    }

    @Override protected void neighborChanged(BlockState state,Level level,BlockPos pos,Block block,
                                             Orientation orientation,boolean moving) {
        if (!(level instanceof ServerLevel server)) return;
        boolean signal=server.hasNeighborSignal(pos);
        // Only a signal change overrides the manual switch.
        if (signal!=state.getValue(POWERED)) update(server,pos,state.setValue(POWERED,signal).setValue(LIT,signal));
    }

    @Override protected void affectNeighborsAfterRemoval(BlockState state,ServerLevel level,BlockPos pos,boolean moving) {
        LiveTv.powerOff(level,pos);
        super.affectNeighborsAfterRemoval(state,level,pos,moving);
    }
    protected VoxelShape getShape(BlockState state,BlockGetter world,BlockPos pos,CollisionContext context) {
        return SHAPES.get(state.getValue(FACING));
    }
    @Override protected InteractionResult useItemOn(ItemStack stack,BlockState state,Level level,BlockPos pos,
            Player player,InteractionHand hand,BlockHitResult hit) {
        return useWithoutItem(state,level,pos,player,hit);
    }
    @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,
            Player player,BlockHitResult hit) {
        if (player instanceof ServerPlayer user && !user.isSpectator()) {
            if (user.isShiftKeyDown() && user.mayBuild()) update(user.level(),pos,state.cycle(LIT));
            else if (isOn(state)) LiveTv.watch(user,pos);
            else user.sendSystemMessage(Component.translatable("gui.pixelpc.tvOff"),true);
        }
        return InteractionResult.SUCCESS;
    }
}
