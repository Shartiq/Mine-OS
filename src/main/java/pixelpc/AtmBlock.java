package pixelpc;

import com.mojang.serialization.MapCodec;
import java.util.Map;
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

public final class AtmBlock extends HorizontalDirectionalBlock {
    private static final MapCodec<AtmBlock> CODEC=simpleCodec(AtmBlock::new);
    private static final Map<Direction,VoxelShape> SHAPES=Shapes.rotateHorizontal(Shapes.or(
        box(1,0,2,15,16,15),box(1,5,0,15,7,2)));
    AtmBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH));
    }
    protected MapCodec<AtmBlock> codec() { return CODEC; }
    protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
        builder.add(FACING);
    }
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING,context.getHorizontalDirection().getOpposite());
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
        if (player instanceof ServerPlayer user && !user.isSpectator()) Minecord.openAtm(user,pos);
        return InteractionResult.SUCCESS;
    }
}
