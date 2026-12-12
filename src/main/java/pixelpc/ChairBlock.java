package pixelpc;

import com.mojang.serialization.MapCodec;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.DOUBLE_BLOCK_HALF;
import static net.minecraft.world.level.block.state.properties.DoubleBlockHalf.*;

final class ChairBlock extends HorizontalDirectionalBlock {
    private static final MapCodec<ChairBlock> CODEC=simpleCodec(ChairBlock::new);
    private static final Map<Direction,VoxelShape> BASE=Shapes.rotateHorizontal(Shapes.or(
        box(1,0,1,15,3,15),box(6,3,6,10,7,10),box(2,7,1,14,10,14),
        box(2,10,12,14,16,15),box(0,10,3,3,14,11),box(13,10,3,16,14,11)));
    private static final Map<Direction,VoxelShape> BACK=Shapes.rotateHorizontal(Shapes.or(
        box(1,0,12,15,6,15),box(3,6,12,13,11,15)));

    ChairBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH).setValue(DOUBLE_BLOCK_HALF,LOWER));
    }
    @Override protected MapCodec<ChairBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
        builder.add(FACING,DOUBLE_BLOCK_HALF);
    }
    @Override protected VoxelShape getShape(BlockState s,BlockGetter world,BlockPos pos,CollisionContext ctx) {
        return (s.getValue(DOUBLE_BLOCK_HALF)==LOWER ? BASE:BACK).get(s.getValue(FACING));
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        var level=ctx.getLevel();
        var pos=ctx.getClickedPos();
        if (pos.getY()>=level.getMaxY() || !level.getBlockState(pos.above()).canBeReplaced(ctx)) return null;
        return defaultBlockState().setValue(FACING,ctx.getHorizontalDirection());
    }
    @Override public void setPlacedBy(Level level,BlockPos pos,BlockState state,LivingEntity player,ItemStack stack) {
        level.setBlockAndUpdate(pos.above(),state.setValue(DOUBLE_BLOCK_HALF,UPPER));
    }
    @Override protected BlockState updateShape(BlockState state,LevelReader level,ScheduledTickAccess ticks,
            BlockPos pos,Direction dir,BlockPos neighborPos,BlockState other,RandomSource random) {
        var half=state.getValue(DOUBLE_BLOCK_HALF);
        if (dir==(half==LOWER ? Direction.UP : Direction.DOWN)
                && (!other.is(this) || other.getValue(DOUBLE_BLOCK_HALF)==half))
            return Blocks.AIR.defaultBlockState();
        return state;
    }
    @Override public BlockState playerWillDestroy(Level level,BlockPos pos,BlockState state,Player player) {
        // Only the lower half has loot. Remove it without drops in creative mode.
        if (!level.isClientSide() && player.preventsBlockDrops() && state.getValue(DOUBLE_BLOCK_HALF)==UPPER
                && level.getBlockState(pos.below()).is(this))
            level.setBlock(pos.below(),Blocks.AIR.defaultBlockState(),UPDATE_ALL | UPDATE_SUPPRESS_DROPS);
        return super.playerWillDestroy(level,pos,state,player);
    }
    @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,
                                                         Player player,BlockHitResult hit) {
        if (level instanceof ServerLevel server && !player.isPassenger() && !player.isSpectator()) {
            var base=state.getValue(DOUBLE_BLOCK_HALF)==UPPER ? pos.below():pos;
            if (!server.getEntitiesOfClass(Seat.class,new AABB(base),Seat::isVehicle).isEmpty())
                return InteractionResult.FAIL;
            var facing=state.getValue(FACING);
            var seat=new Seat(Seat.TYPE,server);
            seat.setPos(base.getX()+0.5+facing.getStepX()/16.0,base.getY()+0.625,
                        base.getZ()+0.5+facing.getStepZ()/16.0);
            if (!server.addFreshEntity(seat) || !player.startRiding(seat,true,true)) seat.discard();
        }
        return InteractionResult.SUCCESS;
    }
}
