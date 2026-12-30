package pixelpc;

import com.mojang.serialization.MapCodec;
import java.util.Map;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public class ComputerBlock extends HorizontalDirectionalBlock implements net.minecraft.world.level.block.EntityBlock {
    public static final BooleanProperty LIT = BlockStateProperties.LIT;
    private static final MapCodec<ComputerBlock> CODEC = simpleCodec(ComputerBlock::new);
    private static final Map<Direction, VoxelShape> SHAPES = Shapes.rotateHorizontal(Shapes.or(
        box(1, 0, 5, 15, 3, 16), box(3, 3, 8, 13, 4, 14),
        box(1, 4, 5, 15, 15, 12), box(2, 5, 12, 14, 14, 16),
        box(3, 0, 0, 15, 1, 4), box(0, 0, 1, 2, 1, 4)));

    private static final Map<MineBook,MapCodec<ComputerBlock>> LAPTOP_CODECS = new java.util.EnumMap<>(MineBook.class);
    static {
        for (var model:MineBook.values()) LAPTOP_CODECS.put(model,simpleCodec(p -> new Laptop(p,model)));
    }
    private static final Map<Direction,VoxelShape> LAPTOP_SHAPES = Shapes.rotateHorizontal(Shapes.or(
        box(.5,0,1.5,15.5,1,12.5), box(.5,1,11.7,15.5,4,13.2),
        box(.5,4,12.5,15.5,7,14), box(.5,7,13.3,15.5,10.6,14.9)));
    final MineBook model;

    static boolean laptop(BlockState state) {
        return state.getBlock() instanceof ComputerBlock pc && pc.model!=null;
    }

    ComputerBlock(Properties properties) { this(properties,null); }

    static final class Laptop extends ComputerBlock {
        static final BooleanProperty OPEN=BlockStateProperties.OPEN;
        private static final Map<Direction,VoxelShape> FOLDED=Shapes.rotateHorizontal(box(.5,0,1.5,15.5,1.5,12.5));

        Laptop(Properties properties,MineBook model) {
            super(properties,model);
            // Existing saves have no OPEN property and should retain their raised lids.
            registerDefaultState(defaultBlockState().setValue(OPEN,true));
        }

        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(OPEN);
        }

        @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
            return super.getStateForPlacement(context).setValue(OPEN,false);
        }

        @Override protected VoxelShape getShape(BlockState state,BlockGetter world,BlockPos pos,CollisionContext ctx) {
            return (state.getValue(OPEN)?LAPTOP_SHAPES:FOLDED).get(state.getValue(FACING));
        }

        @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,
                Player player,BlockHitResult hit) {
            boolean open=state.getValue(OPEN);
            if (!state.getValue(LIT) && open==player.isShiftKeyDown()) {
                if (player instanceof ServerPlayer && player.mayBuild()) {
                    level.setBlockAndUpdate(pos,state.setValue(OPEN,!open));
                    level.playSound(null,pos,SoundEvents.LEVER_CLICK,SoundSource.BLOCKS,.32F,open?.85F:1.45F);
                }
                return InteractionResult.SUCCESS;
            }
            // Shift while folded still ejects a removable drive.
            return super.useWithoutItem(state,level,pos,player,hit);
        }
    }

    private ComputerBlock(Properties properties,MineBook model) {
        super(properties);
        this.model=model;
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(LIT, false));
    }

    @Override
    protected MapCodec<ComputerBlock> codec() { return model==null?CODEC:LAPTOP_CODECS.get(model); }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, LIT);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return SHAPES.get(state.getValue(FACING));
    }

    // Emit once at the physical switch. Monitors, login screens and lids aren't power sources.
    static boolean setPower(Level level,BlockPos pos,boolean on) {
        if (!(level instanceof net.minecraft.server.level.ServerLevel server)) return false;
        var state=server.getBlockState(pos);
        if (state.getBlock() instanceof Hardware.Tower && server.getBlockEntity(pos) instanceof DriveBay bay) {
            state=bay.visualState();
            if (on) {
                bay.cooling.cool(level.getGameTime());
                if (state.getValue(Hardware.Tower.OPEN) || bay.cooling.locked() || !bay.rig.post(false).isEmpty()) return false;
            }
        }
        if (!(state.getBlock() instanceof ComputerBlock || state.getBlock() instanceof Hardware.Tower)
                || state.getValue(LIT)==on || !server.setBlockAndUpdate(pos,state.setValue(LIT,on))) return false;
        if (state.getBlock() instanceof Hardware.Tower && server.getBlockEntity(pos) instanceof DriveBay bay) {
            bay.cooling.post=on;
            bay.cooling.power(on,level.getGameTime());
            bay.syncFans();
            bay.setChanged();
            if (on) server.scheduleTick(pos,state.getBlock(),20);
        }
        var event=new Control("power",Long.toString(pos.asLong()),on?"on":"off");
        for (var player:server.players()) {
            if (pos.closerToCenterThan(player.position(),16) && ServerPlayNetworking.canSend(player,Control.TYPE))
                ServerPlayNetworking.send(player,event);
        }
        return true;
    }

    @Override public DriveBay newBlockEntity(BlockPos pos,BlockState state) { return new DriveBay(pos,state); }

    @Override protected InteractionResult useItemOn(net.minecraft.world.item.ItemStack stack,BlockState state,
            Level level,BlockPos pos,Player player,net.minecraft.world.InteractionHand hand,BlockHitResult hit) {
        if (DriveBay.models.containsKey(stack.getItem())) return DriveBay.insert(level,pos,player,stack);
        return super.useItemOn(stack,state,level,pos,player,hand,hit);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer user && player.mayBuild()) {
            boolean powered = state.getValue(LIT);
            if (!powered && player.isShiftKeyDown() && player.getMainHandItem().isEmpty())
                return DriveBay.eject(level,pos,player);
            boolean shutdown = player.isShiftKeyDown();
            if (!powered && !shutdown && model!=null && level.getBlockEntity(pos) instanceof DriveBay bay) {
                bay.heat.cool(level.getGameTime());
                bay.setChanged();
                if (bay.heat.locked()) {
                    user.sendSystemMessage(net.minecraft.network.chat.Component.translatable(
                        "gui.pixelpc.minebook.cool",bay.heat.degrees()),true);
                    return InteractionResult.SUCCESS;
                }
            }
            if (powered==shutdown && !setPower(level,pos,!shutdown)) return InteractionResult.SUCCESS;
            if (!shutdown && ServerPlayNetworking.canSend(user, OpenComputer.TYPE)) {
                Minecord.open(user,pos,!powered);
            }
        }
        return InteractionResult.SUCCESS;
    }
}
