package pixelpc;

import com.mojang.serialization.MapCodec;
import java.util.Map;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import static pixelpc.ComputerBlock.LIT;

public class Hardware extends HorizontalDirectionalBlock {
    enum Kind { TOWER, MONITOR, KEYBOARD, MOUSE, DESK_MAT, DESK_KIT }
    static final IntegerProperty VIEW = IntegerProperty.create("view",0,7);
    private static final BooleanProperty DOCKED=BooleanProperty.create("keyboard");
    private static final BooleanProperty MOUSE=BooleanProperty.create("mouse");
    private static final BooleanProperty PAD=BooleanProperty.create("desk_mat");
    private static final BooleanProperty CAMERA=BooleanProperty.create("webcam");
    private static final Map<Direction,VoxelShape> LENS=Shapes.rotateHorizontal(box(6.5,14.9,6,9.5,16,7.7));

    static final class Tower extends Hardware implements net.minecraft.world.level.block.EntityBlock {
        Tower(Properties properties) { super(properties,Kind.TOWER); }
        @Override public void setPlacedBy(Level level,BlockPos pos,BlockState state,
                                         net.minecraft.world.entity.LivingEntity placer,ItemStack item) {
            super.setPlacedBy(level,pos,state,placer,item);
            if (!level.isClientSide() && item.has(net.minecraft.core.component.DataComponents.CONTAINER)
                    && level.getBlockEntity(pos) instanceof DriveBay bay && bay.rig.empty()
                    && bay.rig.insert(item).isEmpty()) {
                bay.setChanged();
                int variant=switch (bay.rig.gpu()) { case 4 -> 1; case 8 -> 2; default -> 3; };
                level.setBlockAndUpdate(pos,state.setValue(VIEW,variant));
            }
        }
        @Override protected MapCodec<Hardware> codec() { return simpleCodec(Tower::new); }
        @Override public DriveBay newBlockEntity(BlockPos pos,BlockState state) { return new DriveBay(pos,state); }
    }

    static final class Mat extends Hardware {
        Mat(Properties properties) {
            super(properties,Kind.DESK_MAT);
            registerDefaultState(defaultBlockState().setValue(MOUSE,false));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) {
            super.createBlockStateDefinition(b);
            b.add(MOUSE);
        }
        @Override protected MapCodec<Hardware> codec() { return simpleCodec(Mat::new); }
    }

    static final class Monitor extends Hardware {
        Monitor(Properties properties) {
            super(properties,Kind.MONITOR);
            registerDefaultState(defaultBlockState().setValue(CAMERA,false).setValue(MOUSE,false).setValue(PAD,false));
        }

        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) {
            super.createBlockStateDefinition(b);
            b.add(CAMERA,MOUSE,PAD);
        }
        @Override protected MapCodec<Hardware> codec() { return simpleCodec(Monitor::new); }
    }

    private static final Map<Direction,VoxelShape> MAT=Shapes.rotateHorizontal(box(0,0,0,16,0.14,5.8));
    private static final Map<Direction,VoxelShape> KEYS=Shapes.rotateHorizontal(box(5,0,0.7,15,0.77,5.1));
    private static final Map<Direction,VoxelShape> POINTER=Shapes.rotateHorizontal(box(1.6,0,1.28,3.4,0.9,4.52));
    private static final Map<Direction,VoxelShape> MAT_KEYS=Shapes.rotateHorizontal(box(5,0,5.8,15,0.76,10.2));
    private static final Map<Direction,VoxelShape> MAT_MOUSE=Shapes.rotateHorizontal(box(1.6,0,6.38,3.4,0.89,9.62));
    private final Kind kind;
    private final Map<Direction,VoxelShape> shapes;

    Hardware(Properties properties, Kind kind) {
        super(properties);
        this.kind=kind;
        registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH).setValue(LIT,false).setValue(VIEW,0).setValue(DOCKED,false));
        shapes=Shapes.rotateHorizontal(switch(kind) {
            case TOWER -> box(4,0,1,12,16,15);
            case MONITOR -> Shapes.or(box(3,0,6,13,0.5,12),box(7,0.5,7,9,7,9),
                box(0,3,6.4,16,15,7.5),box(4,5,7.5,12,12,8.5));
            case KEYBOARD -> box(3,0,5.8,13,0.65,10.2);
            case MOUSE -> box(7.1,0,6.38,8.9,0.78,9.62);
            case DESK_MAT, DESK_KIT -> box(0,0,4.46,16,0.14,11.54);
        });
    }

    @Override protected MapCodec<Hardware> codec() { return simpleCodec(p -> new Hardware(p,kind)); }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) {
        b.add(FACING,LIT,VIEW,DOCKED);
    }
    @Override protected VoxelShape getShape(BlockState s,BlockGetter w,BlockPos p,CollisionContext c) {
        var facing=s.getValue(FACING);
        var shape=shapes.get(facing);
        if (kind==Kind.MONITOR && s.getValue(CAMERA)) shape=Shapes.or(shape,LENS.get(facing));
        if (kind==Kind.MONITOR) {
            if (s.getValue(DOCKED)) shape=Shapes.or(shape,KEYS.get(facing));
            if (s.getValue(MOUSE)) shape=Shapes.or(shape,POINTER.get(facing));
            if (s.getValue(PAD)) shape=Shapes.or(shape,MAT.get(facing));
        }
        if (kind==Kind.DESK_KIT || kind==Kind.DESK_MAT && s.getValue(DOCKED))
            shape=Shapes.or(shape,MAT_KEYS.get(facing));
        if (kind==Kind.DESK_KIT || kind==Kind.DESK_MAT && s.getValue(MOUSE))
            shape=Shapes.or(shape,MAT_MOUSE.get(facing));
        return shape;
    }

    static boolean monitor(BlockState s) {
        return s.getBlock() instanceof Hardware h && h.kind==Kind.MONITOR;
    }

    public static boolean hasWebcam(BlockState s) {
        return (ComputerBlock.laptop(s) || monitor(s) && s.getValue(CAMERA)) && s.getValue(LIT);
    }

    public static boolean usable(BlockState s) {
        return (s.getBlock() instanceof ComputerBlock || monitor(s)) && s.getValue(LIT);
    }

    private boolean powered(BlockGetter world,BlockPos pos) {
        for (Direction dir:Direction.values()) {
            var s=world.getBlockState(pos.relative(dir));
            if (s.getBlock() instanceof Hardware h && h.kind==Kind.TOWER && s.getValue(LIT)) return true;
        }
        return false;
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING,context.getHorizontalDirection().getOpposite())
            .setValue(LIT,kind==Kind.MONITOR && powered(context.getLevel(),context.getClickedPos()));
    }

    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block,
                                             Orientation orientation, boolean moving) {
        if (kind!=Kind.MONITOR || level.isClientSide()) return;
        boolean on=powered(level,pos);
        if (on==state.getValue(LIT)) return;
        level.setBlockAndUpdate(pos,state.setValue(LIT,on).setValue(VIEW,on ? 4 : 0));
        if (on) level.scheduleTick(pos,this,DriveBay.specs(level,pos).bootTicks());
    }

    @Override protected void tick(BlockState state,ServerLevel level,BlockPos pos,RandomSource random) {
        if (state.getValue(VIEW)==4) level.setBlock(pos,state.setValue(VIEW,0),UPDATE_CLIENTS);
    }

    @Override protected InteractionResult useItemOn(ItemStack stack,BlockState state,Level level,BlockPos pos,
                                                    Player player,InteractionHand hand,BlockHitResult hit) {
        if (kind==Kind.TOWER && PcPart.of(stack.getItem())!=null) {
            if (player instanceof ServerPlayer user && level.getBlockEntity(pos) instanceof DriveBay bay)
                user.sendSystemMessage(bay.rig.ready()
                    ?Component.literal("PixelCore M"+bay.rig.cpu()+"  /  RAM "+bay.rig.memory()+" GB  /  Prism G"+bay.rig.gpu())
                    :Component.translatable("gui.pixelpc.pc.bench"),true);
            return InteractionResult.SUCCESS;
        }
        if (kind==Kind.TOWER && DriveBay.models.containsKey(stack.getItem()))
            return DriveBay.insert(level,pos,player,stack);
        if ((kind==Kind.MONITOR || kind==Kind.DESK_MAT || kind==Kind.DESK_KIT) && player.mayBuild()) {
            var next=fit(state,stack);
            if (next==null) return super.useItemOn(stack,state,level,pos,player,hand,hit);
            if (next!=state && !level.isClientSide() && level.setBlockAndUpdate(pos,next)) {
                stack.consume(1,player);
                level.playSound(null,pos,SoundEvents.LEVER_CLICK,SoundSource.BLOCKS,0.45F,1.4F);
            }
            return InteractionResult.SUCCESS;
        }
        return super.useItemOn(stack,state,level,pos,player,hand,hit);
    }

    // null delegates unrelated items to vanilla. An unchanged state never consumes a part.
    static BlockState fit(BlockState state,ItemStack stack) {
        var slot=stack.is(PixelPC.keyboard.asItem())?DOCKED:stack.is(PixelPC.mouse.asItem())?MOUSE:null;
        if (state.is(PixelPC.deskMat) || state.is(PixelPC.kit)) {
            if (slot==null) return null;
            if (state.is(PixelPC.kit) || state.getValue(slot)) return state;
            if (state.getValue(DOCKED) || state.getValue(MOUSE))
                return PixelPC.kit.defaultBlockState().setValue(FACING,state.getValue(FACING));
            return state.setValue(slot,true);
        }
        if (stack.is(PixelPC.kit.asItem())) {
            if (state.getValue(DOCKED) || state.getValue(MOUSE) || state.getValue(PAD)) return state;
            return state.setValue(DOCKED,true).setValue(MOUSE,true).setValue(PAD,true);
        }
        if (stack.is(PixelPC.webcam)) slot=CAMERA;
        if (stack.is(PixelPC.deskMat.asItem())) slot=PAD;
        return slot==null?null:state.setValue(slot,true);
    }

    static BooleanProperty attachmentAt(BlockState state,BlockPos pos,BlockHitResult hit) {
        var point=hit.getLocation().subtract(pos.getX(),pos.getY(),pos.getZ());
        if (state.getValue(CAMERA) && point.y*16>=14.85) return CAMERA;
        Direction axis=state.getValue(FACING).getClockWise();
        double x=8+16*((point.x-0.5)*axis.getStepX()+(point.z-0.5)*axis.getStepZ());
        if (point.y*16<1) {
            if (state.getValue(MOUSE) && x>=1.59 && x<=3.41 && point.y*16>0.14) return MOUSE;
            if (state.getValue(DOCKED) && x>=4.99 && x<=15.01 && point.y*16>0.14) return DOCKED;
            if (state.getValue(PAD)) return PAD;
        }
        if (state.getValue(DOCKED)) return DOCKED;
        if (state.getValue(MOUSE)) return MOUSE;
        if (state.getValue(PAD)) return PAD;
        return CAMERA;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,
                                                         Player player,BlockHitResult hit) {
        if (kind!=Kind.MONITOR && kind!=Kind.TOWER) return InteractionResult.PASS;
        if (kind==Kind.TOWER && !state.getValue(LIT) && player.isShiftKeyDown() && player.getMainHandItem().isEmpty())
            return DriveBay.eject(level,pos,player);
        if (player instanceof ServerPlayer user && user.mayBuild()) {
            if (kind==Kind.TOWER) {
                level.setBlockAndUpdate(pos,state.cycle(LIT));
                level.playSound(null,pos,SoundEvents.LEVER_CLICK,SoundSource.BLOCKS,0.6F,state.getValue(LIT)?0.6F:1.2F);
            } else if (user.isShiftKeyDown() && user.getMainHandItem().isEmpty()
                    && (state.getValue(DOCKED) || state.getValue(CAMERA) || state.getValue(PAD) || state.getValue(MOUSE))) {
                var slot=attachmentAt(state,pos,hit);
                if (level.setBlockAndUpdate(pos,state.setValue(slot,false))) {
                    level.playSound(null,pos,SoundEvents.LEVER_CLICK,SoundSource.BLOCKS,0.45F,1.0F);
                    if (!user.hasInfiniteMaterials()) {
                        var part=new ItemStack(slot==CAMERA?PixelPC.webcam:slot==MOUSE?PixelPC.mouse.asItem():
                            slot==PAD?PixelPC.deskMat.asItem():PixelPC.keyboard.asItem());
                        if (!user.addItem(part)) user.drop(part,false);
                    }
                }
            } else if (!state.getValue(LIT)) {
                user.sendSystemMessage(Component.translatable("gui.pixelpc.connect"),true);
            } else if (ServerPlayNetworking.canSend(user,OpenComputer.TYPE)) {
                Minecord.open(user,pos,state.getValue(VIEW)==4);
            }
        }
        return InteractionResult.SUCCESS;
    }
}
