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

    static final class Speaker extends AccessoryBlock {
        private static final MapCodec<Speaker> CODEC=simpleCodec(Speaker::new);
        private static final Map<Direction,VoxelShape> SHAPES=Shapes.rotateHorizontal(Shapes.or(
            box(1,0,5,6.5,9,11),box(9.5,0,5,15,9,11)));

        Speaker(Properties properties) { super(properties); }
        @Override protected MapCodec<Speaker> codec() { return CODEC; }
        @Override protected VoxelShape getShape(BlockState s,BlockGetter level,BlockPos p,CollisionContext ctx) {
            return SHAPES.get(s.getValue(FACING));
        }
    }

    static final class Microphone extends AccessoryBlock {
        private static final net.minecraft.world.level.block.state.properties.BooleanProperty DIAGONAL=
            net.minecraft.world.level.block.state.properties.BooleanProperty.create("diagonal");
        private static final MapCodec<Microphone> CODEC=simpleCodec(Microphone::new);
        private static final Map<Direction,VoxelShape> SHAPES=Shapes.rotateHorizontal(Shapes.or(
            box(5.5,0,5.5,10.5,0.75,10.5),box(7.2,0.75,7.2,8.8,3.1,8.8),
            box(5.65,3.1,7.45,10.35,6,8.55),box(6.65,3.75,6.5,9.35,8.75,9.35)));

        private static final Map<Direction,VoxelShape> ANGLED=Shapes.rotateHorizontal(Shapes.or(
            box(4.5,0,7,11.5,0.75,9),box(5.5,0,6,10.5,0.75,10),box(6,0,5.5,10,0.75,10.5),
            box(7,0,4.5,9,0.75,11.5),box(7,0.75,7,9,3.1,9),
            box(6,3.1,6,7.5,6,7.5),box(8.5,3.1,8.5,10,6,10),
            box(7,3.1,7,9,4,9),box(6.1,3.75,7,9.9,8.75,9),box(7,3.75,6.1,9,8.75,9.9)));

        final Hardware.Grade grade;
        Microphone(Properties properties) { this(properties,Hardware.Grade.STANDARD); }
        Microphone(Properties properties,Hardware.Grade grade) {
            super(properties);
            this.grade=grade;
            registerDefaultState(defaultBlockState().setValue(DIAGONAL,false));
        }

        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(DIAGONAL);
        }

        @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
            int step=Math.floorMod(Math.round(context.getRotation()/45F),8);
            return defaultBlockState().setValue(FACING,Direction.from2DDataValue(step/2).getOpposite())
                .setValue(DIAGONAL,step%2==1);
        }

        @Override protected BlockState mirror(BlockState s,net.minecraft.world.level.block.Mirror mirror) {
            var facing=mirror.mirror(s.getValue(FACING));
            if (s.getValue(DIAGONAL) && mirror!=net.minecraft.world.level.block.Mirror.NONE)
                facing=facing.getCounterClockWise();
            return s.setValue(FACING,facing);
        }

        @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,
                                                            Player player,BlockHitResult hit) {
            if (!player.mayBuild() || !player.getMainHandItem().isEmpty()) return InteractionResult.PASS;
            if (!level.isClientSide()) {
                var facing=state.getValue(FACING);
                boolean reverse=player.isShiftKeyDown();
                if (state.getValue(DIAGONAL)!=reverse)
                    facing=reverse?facing.getCounterClockWise():facing.getClockWise();
                level.setBlockAndUpdate(pos,state.cycle(DIAGONAL).setValue(FACING,facing));
            }
            return InteractionResult.SUCCESS;
        }

        @Override protected MapCodec<Microphone> codec() { return CODEC; }
        @Override protected VoxelShape getShape(BlockState s,BlockGetter level,BlockPos p,CollisionContext ctx) {
            return (s.getValue(DIAGONAL)?ANGLED:SHAPES).get(s.getValue(FACING));
        }
    }

    static final class Gamepad extends AccessoryBlock {
        Gamepad(Properties properties) { super(properties); }
        @Override protected MapCodec<Gamepad> codec() { return simpleCodec(Gamepad::new); }
        private static final Map<Direction,VoxelShape> SHAPES=Shapes.rotateHorizontal(box(5,0,6,11,1.65,10));
        @Override protected VoxelShape getShape(BlockState s,BlockGetter level,BlockPos p,CollisionContext ctx) {
            return SHAPES.get(s.getValue(FACING));
        }
    }

    static final class Console extends AccessoryBlock {
        private static final MapCodec<Console> CODEC=simpleCodec(Console::new);
        private static final Map<Direction,VoxelShape> SHAPES=Shapes.rotateHorizontal(Shapes.or(
            box(5,0,3.5,11,1,12.5),box(5.1,1,3.6,10.9,14.7,12.4)));

        Console(Properties properties) { super(properties); }
        @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,
                Player player,BlockHitResult hit) {
            if (player instanceof net.minecraft.server.level.ServerPlayer user && !user.isSpectator())
                TvConsole.open(user,pos,false);
            return InteractionResult.SUCCESS;
        }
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
            return box(5.5,0,5.5,10.5,s.getValue(COUNT)*0.625,10.5);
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
