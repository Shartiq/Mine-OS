package pixelpc;

import com.mojang.serialization.MapCodec;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

abstract class AccessoryBlock extends HorizontalDirectionalBlock {
    AccessoryBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
        builder.add(FACING);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING,context.getHorizontalDirection().getOpposite());
    }

    static final class Microphone extends AccessoryBlock {
        private static final MapCodec<Microphone> CODEC=simpleCodec(Microphone::new);
        private static final VoxelShape SHAPE=Shapes.or(box(4,0,4,12,1,12),
            box(7,1,7,9,5,9),box(4.5,5,5.5,11.5,14,10.5));

        Microphone(Properties properties) { super(properties); }
        @Override protected MapCodec<Microphone> codec() { return CODEC; }
        @Override protected VoxelShape getShape(BlockState s,BlockGetter level,BlockPos p,CollisionContext ctx) {
            return SHAPE;
        }
    }

    static final class Console extends AccessoryBlock {
        private static final MapCodec<Console> CODEC=simpleCodec(Console::new);
        private static final Map<Direction,VoxelShape> SHAPES=Shapes.rotateHorizontal(Shapes.or(
            box(8,0,2,15,1,15),box(9,1,2,14,16,15),box(0.5,0,2,7.5,2.5,7)));

        Console(Properties properties) { super(properties); }
        @Override protected MapCodec<Console> codec() { return CODEC; }
        @Override protected VoxelShape getShape(BlockState s,BlockGetter level,BlockPos p,CollisionContext ctx) {
            return SHAPES.get(s.getValue(FACING));
        }
    }

    static final class Discs extends AccessoryBlock {
        private static final MapCodec<Discs> CODEC=simpleCodec(Discs::new);
        private static final IntegerProperty COUNT=IntegerProperty.create("discs",1,4);

        Discs(Properties properties) {
            super(properties);
            registerDefaultState(defaultBlockState().setValue(COUNT,1));
        }

        @Override protected MapCodec<Discs> codec() { return CODEC; }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(COUNT);
        }
        @Override protected VoxelShape getShape(BlockState s,BlockGetter level,BlockPos p,CollisionContext ctx) {
            return box(3,0,3,13,s.getValue(COUNT)*1.25,13);
        }

        @Override protected boolean canBeReplaced(BlockState state,BlockPlaceContext context) {
            return !context.isSecondaryUseActive() && context.getItemInHand().is(asItem()) && state.getValue(COUNT)<4;
        }

        @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
            var existing=context.getLevel().getBlockState(context.getClickedPos());
            if (!existing.is(this)) return super.getStateForPlacement(context);
            int count=existing.getValue(COUNT);
            return count<4 ? existing.setValue(COUNT,count+1) : null;
        }

        @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,
                                                              Player player,BlockHitResult hit) {
            if (!player.isShiftKeyDown() || !player.mayBuild()) return InteractionResult.PASS;
            if (!level.isClientSide()) {
                int count=state.getValue(COUNT);
                boolean removed=count==1 ? level.removeBlock(pos,false)
                    : level.setBlockAndUpdate(pos,state.setValue(COUNT,count-1));
                if (removed && !player.hasInfiniteMaterials()) {
                    ItemStack disc=new ItemStack(this);
                    if (!player.addItem(disc)) player.drop(disc,false);
                }
            }
            return InteractionResult.SUCCESS;
        }
    }
}
