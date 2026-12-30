package pixelpc.cinema;

import com.mojang.serialization.MapCodec;
import java.util.Map;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

// One panel of a projection screen, a pixel thick like a painting. Panels of one plane join:
// only the outer edge of the whole screen keeps its dark border.
public final class ScreenBlock extends HorizontalDirectionalBlock {
    public static final BooleanProperty LEFT=BooleanProperty.create("left"), RIGHT=BooleanProperty.create("right"),
        TOP=BooleanProperty.create("top"), BOTTOM=BooleanProperty.create("bottom"), LEGS=BooleanProperty.create("legs");
    private static final MapCodec<ScreenBlock> CODEC=simpleCodec(ScreenBlock::new);
    private static final Map<Direction,VoxelShape> SHAPES=Shapes.rotateHorizontal(box(0,0,15,16,16,16));
    private static final Map<Direction,VoxelShape> STAND=Shapes.rotateHorizontal(Shapes.or(box(0,0,15,16,16,16),box(6.5,0,10,9.5,1,16)));

    public ScreenBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH).setValue(LEFT,false).setValue(RIGHT,false)
            .setValue(TOP,false).setValue(BOTTOM,false).setValue(LEGS,false));
    }
    @Override protected MapCodec<ScreenBlock> codec() { return CODEC; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
        builder.add(FACING,LEFT,RIGHT,TOP,BOTTOM,LEGS);
    }

    public static boolean panel(BlockState state,Direction facing) {
        return state.getBlock() instanceof ScreenBlock && state.getValue(FACING)==facing;
    }
    static ScreenArea area(LevelReader level,BlockPos pos) {
        var state=level.getBlockState(pos);
        if (!(state.getBlock() instanceof ScreenBlock)) return null;
        var facing=state.getValue(FACING);
        return ScreenArea.find(pos,facing,p->level.hasChunkAt(p) && panel(level.getBlockState(p),facing));
    }

    BlockState connect(BlockState state,LevelReader level,BlockPos pos) {
        var facing=state.getValue(FACING);
        var right=ScreenArea.right(facing);
        boolean bottom=panel(level.getBlockState(pos.below()),facing);
        // Legs appear where the lowest row stands on the floor with nothing to hang on.
        var back=pos.relative(facing.getOpposite());
        boolean legs=!bottom && level.getBlockState(pos.below()).isFaceSturdy(level,pos.below(),Direction.UP)
            && !level.getBlockState(back).isFaceSturdy(level,back,facing);
        return state.setValue(RIGHT,panel(level.getBlockState(pos.relative(right)),facing))
            .setValue(LEFT,panel(level.getBlockState(pos.relative(right.getOpposite())),facing))
            .setValue(TOP,panel(level.getBlockState(pos.above()),facing)).setValue(BOTTOM,bottom).setValue(LEGS,legs);
    }

    static Direction facing(BlockPlaceContext context) {
        var level=context.getLevel();
        // Next to an existing panel the new one continues its plane.
        var clicked=level.getBlockState(context.getClickedPos().relative(context.getClickedFace().getOpposite()));
        if (clicked.getBlock() instanceof ScreenBlock && context.getClickedFace().getAxis()!=clicked.getValue(FACING).getAxis())
            return clicked.getValue(FACING);
        if (context.getClickedFace().getAxis().isHorizontal()) return context.getClickedFace();
        for (var dir:Direction.values()) {
            var near=level.getBlockState(context.getClickedPos().relative(dir));
            if (near.getBlock() instanceof ScreenBlock && dir.getAxis()!=near.getValue(FACING).getAxis()) return near.getValue(FACING);
        }
        return context.getHorizontalDirection().getOpposite();
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return connect(defaultBlockState().setValue(FACING,facing(context)),context.getLevel(),context.getClickedPos());
    }
    @Override protected BlockState updateShape(BlockState state,LevelReader level,ScheduledTickAccess ticks,BlockPos pos,
            Direction dir,BlockPos neighborPos,BlockState other,RandomSource random) {
        return connect(state,level,pos);
    }
    @Override protected void onPlace(BlockState state,Level level,BlockPos pos,BlockState old,boolean moving) {
        super.onPlace(state,level,pos,old,moving);
        if (level instanceof ServerLevel server && !old.is(this)) CinemaServer.screenChanged(server,pos);
    }
    @Override protected void affectNeighborsAfterRemoval(BlockState state,ServerLevel level,BlockPos pos,boolean moving) {
        CinemaServer.screenChanged(level,pos);
        super.affectNeighborsAfterRemoval(state,level,pos,moving);
    }

    // Sneaking while breaking takes the whole screen down at once.
    @Override public BlockState playerWillDestroy(Level level,BlockPos pos,BlockState state,Player player) {
        if (level instanceof ServerLevel server && player.isShiftKeyDown() && player.mayBuild()) {
            var facing=state.getValue(FACING);
            var area=ScreenArea.find(pos,facing,p->server.hasChunkAt(p) && panel(server.getBlockState(p),facing));
            if (area!=null) {
                int taken=0;
                for (int v=0;v<area.height();v++) for (int u=0;u<area.width();u++) {
                    var cell=area.cell(u,v);
                    if (cell.equals(pos) || !player.mayInteract(server,cell)) continue;
                    // Mods that protect land are asked for every panel, not only for the clicked one.
                    if (!PlayerBlockBreakEvents.BEFORE.invoker().beforeBlockBreak(server,player,cell,server.getBlockState(cell),null)) continue;
                    if (server.removeBlock(cell,false)) taken++;
                }
                if (!player.hasInfiniteMaterials()) for (;taken>0;taken-=64)
                    popResource(server,pos,new net.minecraft.world.item.ItemStack(this,Math.min(taken,64)));
            }
        }
        return super.playerWillDestroy(level,pos,state,player);
    }

    @Override protected VoxelShape getShape(BlockState s,BlockGetter world,BlockPos pos,CollisionContext ctx) {
        return (s.getValue(LEGS)?STAND:SHAPES).get(s.getValue(FACING));
    }
    // A right click on the picture opens the projector that shows on it.
    @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,Player player,BlockHitResult hit) {
        if (player instanceof net.minecraft.server.level.ServerPlayer user) return CinemaServer.openFor(user,pos)?InteractionResult.SUCCESS:InteractionResult.PASS;
        return InteractionResult.SUCCESS;
    }
}
