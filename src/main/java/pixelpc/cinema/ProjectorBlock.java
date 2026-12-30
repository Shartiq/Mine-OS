package pixelpc.cinema;

import com.mojang.serialization.MapCodec;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;

// Stands on a floor or a table, or hangs from the ceiling. The lens looks along FACING.
public final class ProjectorBlock extends HorizontalDirectionalBlock implements EntityBlock {
    public static final BooleanProperty HANGING=BooleanProperty.create("hanging");
    private static final MapCodec<ProjectorBlock> CODEC=simpleCodec(ProjectorBlock::new);
    private static final Map<Direction,VoxelShape> STANDING=Shapes.rotateHorizontal(Shapes.or(box(1.5,0.5,2,14.5,7,15),box(8.5,2,0.75,12.5,6,2))),
        CEILING=Shapes.rotateHorizontal(Shapes.or(box(1.5,6,2,14.5,12.5,15),box(8.5,7,0.75,12.5,11,2),box(6,12.5,6,10,16,10)));

    public ProjectorBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH).setValue(HANGING,false).setValue(LIT,false));
    }
    @Override protected MapCodec<ProjectorBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) { builder.add(FACING,HANGING,LIT); }
    @Override public ProjectorEntity newBlockEntity(BlockPos pos,BlockState state) { return new ProjectorEntity(pos,state); }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING,context.getHorizontalDirection())
            .setValue(HANGING,context.getClickedFace()==Direction.DOWN);
    }
    @Override public void setPlacedBy(Level level,BlockPos pos,BlockState state,LivingEntity placer,ItemStack stack) {
        if (level instanceof ServerLevel && placer instanceof ServerPlayer player && level.getBlockEntity(pos) instanceof ProjectorEntity projector)
            projector.placed(player);
    }
    @Override protected VoxelShape getShape(BlockState s,BlockGetter world,BlockPos pos,CollisionContext ctx) {
        return (s.getValue(HANGING)?CEILING:STANDING).get(s.getValue(FACING));
    }

    // Center of the glass in the world: x=10.5 of 16 in the north-facing model.
    public static Vec3 lens(BlockPos pos,BlockState state) {
        var facing=state.getValue(FACING);
        var right=facing.getClockWise();
        double y=state.getValue(HANGING)?9/16.0:4/16.0,front=.5-.7/16,side=2.5/16;
        return new Vec3(pos.getX()+.5+facing.getStepX()*front+right.getStepX()*side,pos.getY()+y,
            pos.getZ()+.5+facing.getStepZ()*front+right.getStepZ()*side);
    }

    @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,Player player,BlockHitResult hit) {
        if (player instanceof ServerPlayer user && level.getBlockEntity(pos) instanceof ProjectorEntity projector) {
            if (user.isShiftKeyDown() && user.getMainHandItem().isEmpty() && user.mayBuild() && CinemaServer.mayRun(user,projector)) projector.rotate();
            else CinemaServer.open(user,projector);
        }
        return InteractionResult.SUCCESS;
    }
    @Override protected void affectNeighborsAfterRemoval(BlockState state,ServerLevel level,BlockPos pos,boolean moving) {
        CinemaServer.removed(level,pos);
        super.affectNeighborsAfterRemoval(state,level,pos,moving);
    }
}
