package pixelpc.cinema;

import com.mojang.serialization.MapCodec;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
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
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.DOUBLE_BLOCK_HALF;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

// Cinema loudspeakers. The light on the front shows that a projector drives the speaker.
public class SpeakerBlock extends HorizontalDirectionalBlock {
    public enum Kind {
        TOWER(1.2), CENTER(.3), SURROUND(.5), SUB(.4);
        final double height; // Where the sound comes from, in blocks above the base.
        Kind(double height) { this.height=height; }
    }
    private static final Map<Direction,VoxelShape> CENTER=Shapes.rotateHorizontal(box(0,0,5,16,6.5,12)),
        SURROUND=Shapes.rotateHorizontal(box(4,2.5,9,12,13.5,16)),SUB=Shapes.rotateHorizontal(box(1,0,1,15,15,15.5)),
        LOWER=Shapes.rotateHorizontal(Shapes.or(box(2.5,0,2.5,13.5,1.5,14.5),box(3.5,1.5,3.5,12.5,16,13.5))),
        UPPER=Shapes.rotateHorizontal(box(3.5,0,3.5,12.5,14,13.5));
    public final Kind kind;

    public SpeakerBlock(Properties properties,Kind kind) {
        super(properties);
        this.kind=kind;
        registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH).setValue(LIT,false));
    }
    @Override protected MapCodec<? extends SpeakerBlock> codec() { return simpleCodec(p->new SpeakerBlock(p,kind)); }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) { builder.add(FACING,LIT); }

    public static Vec3 source(BlockPos pos,BlockState state) {
        double y=state.getBlock() instanceof SpeakerBlock s?s.kind.height:.5;
        return new Vec3(pos.getX()+.5,pos.getY()+y,pos.getZ()+.5);
    }
    // The block that a projector remembers: the lower half of a tower.
    static BlockPos base(LevelReader level,BlockPos pos) {
        var state=level.getBlockState(pos);
        return state.hasProperty(DOUBLE_BLOCK_HALF) && state.getValue(DOUBLE_BLOCK_HALF)==DoubleBlockHalf.UPPER?pos.below():pos;
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        var face=context.getClickedFace();
        var facing=kind==Kind.SURROUND && face.getAxis().isHorizontal()?face:context.getHorizontalDirection().getOpposite();
        return defaultBlockState().setValue(FACING,facing);
    }
    @Override protected VoxelShape getShape(BlockState s,BlockGetter world,BlockPos pos,CollisionContext ctx) {
        var shapes=switch (kind) {
            case CENTER -> CENTER;
            case SURROUND -> SURROUND;
            case SUB -> SUB;
            case TOWER -> s.getValue(DOUBLE_BLOCK_HALF)==DoubleBlockHalf.LOWER?LOWER:UPPER;
        };
        return shapes.get(s.getValue(FACING));
    }
    @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,Player player,BlockHitResult hit) {
        if (player instanceof ServerPlayer user) return CinemaServer.openFor(user,base(level,pos))?InteractionResult.SUCCESS:InteractionResult.PASS;
        return InteractionResult.SUCCESS;
    }
    @Override protected void affectNeighborsAfterRemoval(BlockState state,ServerLevel level,BlockPos pos,boolean moving) {
        CinemaServer.speakerRemoved(level,pos);
        super.affectNeighborsAfterRemoval(state,level,pos,moving);
    }

    public static final class Tower extends SpeakerBlock {
        public Tower(Properties properties) {
            super(properties,Kind.TOWER);
            registerDefaultState(defaultBlockState().setValue(DOUBLE_BLOCK_HALF,DoubleBlockHalf.LOWER));
        }
        @Override protected MapCodec<Tower> codec() { return simpleCodec(Tower::new); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(DOUBLE_BLOCK_HALF);
        }
        @Override public BlockState getStateForPlacement(BlockPlaceContext ctx) {
            var pos=ctx.getClickedPos();
            if (pos.getY()>=ctx.getLevel().getMaxY() || !ctx.getLevel().getBlockState(pos.above()).canBeReplaced(ctx)) return null;
            return super.getStateForPlacement(ctx);
        }
        @Override public void setPlacedBy(Level level,BlockPos pos,BlockState state,LivingEntity player,ItemStack stack) {
            level.setBlockAndUpdate(pos.above(),state.setValue(DOUBLE_BLOCK_HALF,DoubleBlockHalf.UPPER));
        }
        @Override protected BlockState updateShape(BlockState state,LevelReader level,ScheduledTickAccess ticks,BlockPos pos,
                Direction dir,BlockPos neighborPos,BlockState other,RandomSource random) {
            var half=state.getValue(DOUBLE_BLOCK_HALF);
            if (dir==(half==DoubleBlockHalf.LOWER?Direction.UP:Direction.DOWN)) {
                if (!other.is(this) || other.getValue(DOUBLE_BLOCK_HALF)==half) return Blocks.AIR.defaultBlockState();
                return state.setValue(LIT,other.getValue(LIT)).setValue(FACING,other.getValue(FACING));
            }
            return super.updateShape(state,level,ticks,pos,dir,neighborPos,other,random);
        }
        @Override public BlockState playerWillDestroy(Level level,BlockPos pos,BlockState state,Player player) {
            // The loot belongs to the lower half: without it a creative player would leave an item.
            if (!level.isClientSide() && player.hasInfiniteMaterials() && state.getValue(DOUBLE_BLOCK_HALF)==DoubleBlockHalf.UPPER) {
                var below=pos.below();
                if (level.getBlockState(below).is(this)) level.setBlock(below,Blocks.AIR.defaultBlockState(),35);
            }
            return super.playerWillDestroy(level,pos,state,player);
        }
    }
}
