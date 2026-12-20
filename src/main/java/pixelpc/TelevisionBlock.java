package pixelpc;

import com.mojang.serialization.MapCodec;
import java.util.Map;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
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

public final class TelevisionBlock extends HorizontalDirectionalBlock implements net.minecraft.world.level.block.EntityBlock {
    // Retain the old music bit so existing TVs keep their station on upgrade.
    private static final IntegerProperty PROGRAM=IntegerProperty.create("program",0,3);
    private static final BooleanProperty MUSIC=BooleanProperty.create("music");
    public static final IntegerProperty VOLUME=IntegerProperty.create("volume",0,10);
    private static final MapCodec<TelevisionBlock> CODEC=simpleCodec(TelevisionBlock::new);
    private static final Map<Direction,VoxelShape> SHAPES=Shapes.rotateHorizontal(Shapes.or(
        box(0,3,7,16,13,9),box(4,0,5,12,1,11),box(7,1,7,9,3,9)));
    TelevisionBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH).setValue(LIT,true).setValue(POWERED,false)
            .setValue(PROGRAM,0).setValue(MUSIC,false).setValue(VOLUME,5));
    }
    @Override public TvDisplay newBlockEntity(BlockPos pos,BlockState state) { return new TvDisplay(pos,state); }
    protected MapCodec<TelevisionBlock> codec() { return CODEC; }
    protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
        builder.add(FACING,LIT,POWERED,MUSIC,VOLUME,PROGRAM);
    }
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING,context.getHorizontalDirection().getOpposite())
            .setValue(POWERED,context.getLevel().hasNeighborSignal(context.getClickedPos()));
    }

    public static boolean isOn(BlockState state) {
        return state.getBlock() instanceof TelevisionBlock && state.getValue(LIT);
    }

    public static int channel(BlockState state) {
        int program=state.getValue(PROGRAM);
        return program==0?(state.getValue(MUSIC)?2:1):program+2;
    }

    public static boolean acceptsCamera(BlockState state) {
        return isOn(state) && channel(state)==1;
    }

    static void watch(ServerPlayer player,BlockPos pos,BlockState state) {
        if (channel(state)==1) LiveTv.watch(player,pos);
        else if (ServerPlayNetworking.canSend(player,Control.TYPE))
            ServerPlayNetworking.send(player,new Control("tvMusic",Long.toString(pos.asLong()),""));
    }

    void press(ServerLevel level,BlockPos pos,BlockState state,String button) {
        var current=new TvDial(isOn(state),channel(state),state.getValue(VOLUME));
        var next=current.press(button);
        if (!next.equals(current)) update(level,pos,state.setValue(LIT,next.on())
            .setValue(PROGRAM,Math.max(0,next.channel()-2)).setValue(MUSIC,next.channel()==2).setValue(VOLUME,next.volume()));
    }

    private void update(ServerLevel level,BlockPos pos,BlockState next) {
        if (level.setBlockAndUpdate(pos,next) && !acceptsCamera(next)) LiveTv.powerOff(level,pos);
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
        if (stack.getItem() instanceof TvRemote remote) return remote.use(level,player,hand);
        return useWithoutItem(state,level,pos,player,hit);
    }
    @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,
            Player player,BlockHitResult hit) {
        if (player instanceof ServerPlayer user && !user.isSpectator()) {
            if (user.isShiftKeyDown() && user.mayBuild()) update(user.level(),pos,state.cycle(LIT));
            else if (isOn(state)) watch(user,pos,state);
            else user.sendSystemMessage(Component.translatable("gui.pixelpc.tvOff"),true);
        }
        return InteractionResult.SUCCESS;
    }
}
