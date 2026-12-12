package pixelpc;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import static net.minecraft.world.level.block.CrossCollisionBlock.*;

final class DeskBlock extends Block {
    private static final MapCodec<DeskBlock> CODEC=simpleCodec(DeskBlock::new);
    private static final VoxelShape TOP=box(0,14,0,16,16,16);

    DeskBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(NORTH,false).setValue(EAST,false)
            .setValue(SOUTH,false).setValue(WEST,false));
    }

    @Override protected MapCodec<DeskBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
        builder.add(NORTH,EAST,SOUTH,WEST);
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockState s=defaultBlockState();
        for (var d:Direction.Plane.HORIZONTAL)
            s=s.setValue(PROPERTY_BY_DIRECTION.get(d),ctx.getLevel().getBlockState(ctx.getClickedPos().relative(d)).is(this));
        return s;
    }
    @Override protected BlockState updateShape(BlockState state,LevelReader world,ScheduledTickAccess ticks,
            BlockPos pos,Direction dir,BlockPos other,BlockState neighbor,RandomSource random) {
        return dir.getAxis().isHorizontal() ? state.setValue(PROPERTY_BY_DIRECTION.get(dir),neighbor.is(this)) : state;
    }
    @Override protected BlockState rotate(BlockState state,Rotation rotation) {
        BlockState result=state;
        for (var d:Direction.Plane.HORIZONTAL)
            result=result.setValue(PROPERTY_BY_DIRECTION.get(rotation.rotate(d)),state.getValue(PROPERTY_BY_DIRECTION.get(d)));
        return result;
    }
    @Override protected BlockState mirror(BlockState state,Mirror mirror) {
        return switch(mirror) {
            case LEFT_RIGHT -> state.setValue(NORTH,state.getValue(SOUTH)).setValue(SOUTH,state.getValue(NORTH));
            case FRONT_BACK -> state.setValue(WEST,state.getValue(EAST)).setValue(EAST,state.getValue(WEST));
            default -> state;
        };
    }
    @Override protected VoxelShape getShape(BlockState s,BlockGetter level,BlockPos pos,CollisionContext ctx) {
        VoxelShape shape=TOP;
        if (!s.getValue(NORTH) && !s.getValue(WEST)) shape=Shapes.or(shape,box(1,0,1,3,14,3));
        if (!s.getValue(NORTH) && !s.getValue(EAST)) shape=Shapes.or(shape,box(13,0,1,15,14,3));
        if (!s.getValue(SOUTH) && !s.getValue(WEST)) shape=Shapes.or(shape,box(1,0,13,3,14,15));
        if (!s.getValue(SOUTH) && !s.getValue(EAST)) shape=Shapes.or(shape,box(13,0,13,15,14,15));
        return shape;
    }
}
