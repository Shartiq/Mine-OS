package pixelpc;

import com.mojang.serialization.MapCodec;
import java.util.Map;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.Property;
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
    // Keep the previous boolean spellings so existing monitor and mat saves still load.
    enum Grade implements net.minecraft.util.StringRepresentable {
        NONE("false"), STANDARD("true"), BASIC("basic"), PRO("pro");
        private final String code;
        Grade(String code) { this.code=code; }
        public String getSerializedName() { return code; }
    }
    static final EnumProperty<Grade> DOCKED=EnumProperty.create("keyboard",Grade.class);
    static final EnumProperty<Grade> MOUSE=EnumProperty.create("mouse",Grade.class);
    final Grade grade;
    private static final BooleanProperty PAD=BooleanProperty.create("desk_mat");
    private static final BooleanProperty CAMERA=BooleanProperty.create("webcam");
    public static final double MONITOR_TOP=12.5;
    private static final Map<Direction,VoxelShape> LENS=Shapes.rotateHorizontal(
        box(6.5,MONITOR_TOP-.1,6.2,9.5,MONITOR_TOP+1,7.9));

    public static boolean panelOpen(BlockState state) {
        return state.getBlock() instanceof Tower && state.getValue(Tower.OPEN);
    }
    static class Tower extends Hardware implements net.minecraft.world.level.block.EntityBlock {
        static final BooleanProperty OPEN=BooleanProperty.create("panel_open");
        static final IntegerProperty LAYOUT=IntegerProperty.create("layout",0,5);
        Tower(Properties properties) {
            super(properties,Kind.TOWER);
            registerDefaultState(defaultBlockState().setValue(OPEN,false));
        }
        @Override public void setPlacedBy(Level level,BlockPos pos,BlockState state,
                                         net.minecraft.world.entity.LivingEntity placer,ItemStack item) {
            super.setPlacedBy(level,pos,state,placer,item);
            if (!level.isClientSide() && item.has(net.minecraft.core.component.DataComponents.CONTAINER)
                    && level.getBlockEntity(pos) instanceof DriveBay bay && bay.rig.empty()
                    && bay.rig.insert(item).isEmpty()) {
                if (!bay.rig.ssd().isEmpty()) bay.install(bay.rig.takeSsd());
                bay.setChanged();
                level.setBlockAndUpdate(pos,bay.visualState());
            }
        }
        @Override protected MapCodec<Hardware> codec() { return simpleCodec(Tower::new); }
        @Override public DriveBay newBlockEntity(BlockPos pos,BlockState state) { return new DriveBay(pos,state); }
    }

    static final class WindowedTower extends Tower {
        // Zero is an empty tray. Occupied slots use the same model IDs as PcSpecs.
        static final IntegerProperty DRIVE=IntegerProperty.create("drive",0,Medium.values().length);
        WindowedTower(Properties properties) { super(properties); }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) {
            super.createBlockStateDefinition(b);
            b.add(DRIVE);
        }
        @Override protected MapCodec<Hardware> codec() { return simpleCodec(WindowedTower::new); }
    }

    static final class Mat extends Hardware {
        Mat(Properties properties) {
            super(properties,Kind.DESK_MAT);
            registerDefaultState(defaultBlockState().setValue(MOUSE,Grade.NONE));
        }
        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) {
            super.createBlockStateDefinition(b);
            b.add(MOUSE);
        }
        @Override protected MapCodec<Hardware> codec() { return simpleCodec(Mat::new); }
    }

    static final class Monitor extends Hardware {
        Monitor(Properties properties) {
            super(properties.dynamicShape(),Kind.MONITOR);
            registerDefaultState(defaultBlockState().setValue(CAMERA,false).setValue(MOUSE,Grade.NONE).setValue(PAD,false));
        }

        @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) {
            super.createBlockStateDefinition(b);
            b.add(CAMERA,MOUSE,PAD);
        }
        @Override protected MapCodec<Hardware> codec() { return simpleCodec(Monitor::new); }
    }

    private static final Map<Direction,VoxelShape> MAT=Shapes.rotateHorizontal(box(0,0,0,16,0.14,5.8));
    private static final Map<Direction,VoxelShape> KEYS=Shapes.rotateHorizontal(box(5,0,0.7,15,0.77,5.1));
    private static final Map<Direction,VoxelShape> POINTER=Shapes.rotateHorizontal(box(1.6,0,1.28,3.4,1.18,4.52));
    private static final Map<Direction,VoxelShape> MAT_KEYS=Shapes.rotateHorizontal(box(5,0,5.8,15,0.76,10.2));
    private static final Map<Direction,VoxelShape> MAT_MOUSE=Shapes.rotateHorizontal(box(1.6,0,6.38,3.4,1.18,9.62));
    // Four facings and four attachment flags. All grades and desktop views share these bounds.
    private static final Map<Integer,VoxelShape> MONITOR_SHAPES=new java.util.concurrent.ConcurrentHashMap<>();
    private final Kind kind;
    private final Map<Direction,VoxelShape> shapes;

    Hardware(Properties properties, Kind kind) { this(properties,kind,Grade.STANDARD); }
    Hardware(Properties properties, Kind kind,Grade grade) {
        super(properties);
        this.kind=kind;
        this.grade=grade;
        registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH).setValue(LIT,false).setValue(VIEW,0));
        shapes=Shapes.rotateHorizontal(switch(kind) {
            case TOWER -> box(4.95,0,0.3,11.05,16,15.75);
            case MONITOR -> Shapes.or(box(3,0,6,13,0.5,12),box(7,0.5,7,9,7,9),
                box(.1,3,6.4,15.9,MONITOR_TOP,7.5),box(4,5,7.5,12,11,8.5));
            case KEYBOARD -> grade==Grade.BASIC?box(1.76,0,5.1,14.24,0.55,10.9):box(3,0,5.8,13,0.65,10.2);
            case MOUSE -> box(7.08,0,6.3,8.92,1.1,9.7);
            case DESK_MAT, DESK_KIT -> box(0,0,4.46,16,0.14,11.54);
        });
    }

    @Override protected MapCodec<Hardware> codec() { return simpleCodec(p -> new Hardware(p,kind,grade)); }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) {
        b.add(FACING,LIT,VIEW);
        if (this instanceof Tower) b.add(Tower.LAYOUT,Tower.OPEN);
        else b.add(DOCKED);
    }
    @Override protected VoxelShape getShape(BlockState s,BlockGetter w,BlockPos p,CollisionContext c) {
        var facing=s.getValue(FACING);
        var shape=shapes.get(facing);
        if (kind==Kind.MONITOR) {
            int mask=facing.get2DDataValue()*16+(s.getValue(CAMERA)?8:0)+(s.getValue(PAD)?4:0)
                +(s.getValue(DOCKED)!=Grade.NONE?2:0)+(s.getValue(MOUSE)!=Grade.NONE?1:0);
            return MONITOR_SHAPES.computeIfAbsent(mask,k->{
                var bounds=shapes.get(facing);
                if ((k&8)!=0) bounds=Shapes.or(bounds,LENS.get(facing));
                if ((k&4)!=0) bounds=Shapes.or(bounds,MAT.get(facing));
                if ((k&2)!=0) bounds=Shapes.or(bounds,KEYS.get(facing));
                if ((k&1)!=0) bounds=Shapes.or(bounds,POINTER.get(facing));
                return bounds;
            });
        }
        if (kind==Kind.DESK_KIT || kind==Kind.DESK_MAT && s.getValue(DOCKED)!=Grade.NONE)
            shape=Shapes.or(shape,MAT_KEYS.get(facing));
        if (kind==Kind.DESK_KIT || kind==Kind.DESK_MAT && s.getValue(MOUSE)!=Grade.NONE)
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

    static boolean usable(Level level,BlockPos pos) {
        var state=level.getBlockState(pos);
        return usable(state) && (!monitor(state) || powered(level,pos));
    }

    private static boolean powered(BlockGetter world,BlockPos pos) {
        for (Direction dir:Direction.values()) {
            if (DriveBay.running(world,pos.relative(dir))!=null) return true;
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
        if (kind==Kind.TOWER && level.getBlockEntity(pos) instanceof DriveBay bay) {
            var visual=bay.visualState();
            if (state!=visual) level.setBlockAndUpdate(pos,visual);
            // Keep updating the visible dust level on unattended, powered towers.
            if (DriveBay.running(level,pos)==bay && (Minecord.updateTower(bay)
                    || !bay.cooling.locked() && bay.cooling.dustStage()<3)) level.scheduleTick(pos,this,20);
        } else if (state.getValue(VIEW)==4) level.setBlock(pos,state.setValue(VIEW,0),UPDATE_CLIENTS);
    }

    @Override protected InteractionResult useItemOn(ItemStack stack,BlockState state,Level level,BlockPos pos,
                                                    Player player,InteractionHand hand,BlockHitResult hit) {
        if (kind==Kind.TOWER && (stack.is(net.minecraft.world.item.Items.BRUSH) || Rig.syringe(stack) || Fan.model(stack)>0))
            return serviceTower(stack,state,level,pos,player);
        if (kind==Kind.TOWER && PcPart.of(stack.getItem())!=null) {
            if (player instanceof ServerPlayer user && level.getBlockEntity(pos) instanceof DriveBay bay)
                user.sendSystemMessage(bay.rig.ready()
                    ?Component.literal(bay.specs().processor()+"  /  RAM "+bay.rig.memory()+" GB  /  "+bay.specs().graphics())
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

    private static void hint(ServerPlayer player,String key) {
        player.sendSystemMessage(Component.translatable("gui.pixelpc.pc."+key),true);
    }
    private static InteractionResult serviceTower(ItemStack stack,BlockState state,Level level,BlockPos pos,Player player) {
        if (!(player instanceof ServerPlayer user) || !user.mayBuild() || !level.mayInteract(user,pos)
                || !(level.getBlockEntity(pos) instanceof DriveBay bay)) return InteractionResult.SUCCESS;
        var rig=bay.rig;
        if (state.getValue(LIT)) hint(user,"powerOff");
        else if (!state.getValue(Tower.OPEN)) hint(user,"openPanel");
        else if (!rig.ready()) hint(user,"bench");
        else if (stack.is(net.minecraft.world.item.Items.BRUSH)) {
            bay.cooling.service("clean",level.getGameTime());
            ((ServerLevel)level).sendParticles(net.minecraft.core.particles.ParticleTypes.POOF,
                pos.getX()+.5,pos.getY()+.55,pos.getZ()+.5,12,.22,.2,.22,.025);
            hint(user,"cleaned");
        } else if (stack.isEmpty()) {
            if (!rig.fan(Fan.CPU).isEmpty()) {
                var fan=rig.swapFan(Fan.CPU,ItemStack.EMPTY);
                if (!user.addItem(fan)) user.drop(fan,false);
            }
            hint(user,rig.needsPaste()?"paste":"cooler");
        } else if (!rig.fan(Fan.CPU).isEmpty()) hint(user,"removeCooler");
        else if (Rig.syringe(stack)) {
            // Outside the bench, distribute available doses across the corners.
            int mask=0,left=ThermalPaste.remaining(stack);
            for (int i:new int[]{0,8,2,6}) if (left>0 && (rig.pasteMask()&(1<<i))==0) {
                mask|=1<<i;
                left--;
            }
            if (rig.applyPaste(mask,ThermalPaste.remaining(stack))) {
                ThermalPaste.spend(stack,Integer.bitCount(mask),user);
                bay.cooling.service("repaste",level.getGameTime());
            }
            hint(user,"pasted");
        } else if (rig.canMountCooler()) {
            rig.swapFan(Fan.CPU,stack);
            stack.consume(1,user);
            hint(user,rig.dryCooler()?"dryCooler":"closePanel");
        } else hint(user,"paste");
        bay.setChanged();
        level.sendBlockUpdated(pos,state,state,2);
        return InteractionResult.SUCCESS;
    }

    // null delegates unrelated items to vanilla. An unchanged state never consumes a part.
    static BlockState fit(BlockState state,ItemStack stack) {
        boolean mat=state.is(PixelPC.deskMat) || state.is(PixelPC.kit);
        if (Block.byItem(stack.getItem()) instanceof Hardware part &&
                (part.kind==Kind.KEYBOARD || part.kind==Kind.MOUSE)) {
            var slot=part.kind==Kind.KEYBOARD?DOCKED:MOUSE;
            if (state.is(PixelPC.kit) || state.getValue(slot)!=Grade.NONE) return state;
            var next=state.setValue(slot,part.grade);
            return next;
        }
        if (mat) return null;
        if (stack.is(PixelPC.kit.asItem())) {
            if (state.getValue(DOCKED)!=Grade.NONE || state.getValue(MOUSE)!=Grade.NONE || state.getValue(PAD)) return state;
            return state.setValue(DOCKED,Grade.STANDARD).setValue(MOUSE,Grade.STANDARD).setValue(PAD,true);
        }
        if (stack.is(PixelPC.webcam)) return state.setValue(CAMERA,true);
        if (stack.is(PixelPC.deskMat.asItem())) return state.setValue(PAD,true);
        return null;
    }

    static BlockState clearSlot(BlockState state,Property<?> slot) {
        if (slot==DOCKED) return state.setValue(DOCKED,Grade.NONE);
        if (slot==MOUSE) return state.setValue(MOUSE,Grade.NONE);
        return state.setValue(slot==CAMERA?CAMERA:PAD,false);
    }

    static ItemStack detach(BlockState state,Property<?> slot) {
        if (slot==CAMERA) return new ItemStack(PixelPC.webcam);
        if (slot==PAD) return new ItemStack(PixelPC.deskMat);
        var key=slot==MOUSE?MOUSE:DOCKED;
        return new ItemStack(PixelPC.input(key.getName(),state.getValue(key)));
    }

    static Property<?> attachmentAt(BlockState state,BlockPos pos,BlockHitResult hit) {
        var point=hit.getLocation().subtract(pos.getX(),pos.getY(),pos.getZ());
        Direction axis=state.getValue(FACING).getClockWise();
        double x=8+16*((point.x-0.5)*axis.getStepX()+(point.z-0.5)*axis.getStepZ());
        if (state.getValue(CAMERA) && point.y*16>=MONITOR_TOP-.15 && Math.abs(x-8)<=1.51) return CAMERA;
        if (point.y*16<1.21) {
            if (state.getValue(MOUSE)!=Grade.NONE && x>=1.59 && x<=3.41 && point.y*16>0.14) return MOUSE;
            if (state.getValue(DOCKED)!=Grade.NONE && x>=4.99 && x<=15.01 && point.y*16>0.14) return DOCKED;
            if (state.getValue(PAD)) return PAD;
        }
        if (state.getValue(DOCKED)!=Grade.NONE) return DOCKED;
        if (state.getValue(MOUSE)!=Grade.NONE) return MOUSE;
        if (state.getValue(PAD)) return PAD;
        return CAMERA;
    }

    @Override protected InteractionResult useWithoutItem(BlockState state,Level level,BlockPos pos,
                                                         Player player,BlockHitResult hit) {
        if (kind!=Kind.MONITOR && kind!=Kind.TOWER) return InteractionResult.PASS;
        if (kind==Kind.TOWER && player.getMainHandItem().isEmpty()) {
            // Keep Shift + click on the other faces available for disk ejection.
            if (player.isShiftKeyDown() && hit.getDirection()==state.getValue(FACING).getClockWise()) {
                if (player instanceof ServerPlayer user && user.mayBuild() && level.mayInteract(user,pos)) {
                    if (state.getValue(LIT)) hint(user,"powerOff");
                    else if (state.getValue(Tower.OPEN) && level.getBlockEntity(pos) instanceof DriveBay bay
                            && bay.rig.ready() && !bay.rig.canFinish()) hint(user,bay.rig.hint());
                    else {
                        level.setBlockAndUpdate(pos,state.cycle(Tower.OPEN));
                        level.playSound(null,pos,state.getValue(Tower.OPEN)?SoundEvents.IRON_TRAPDOOR_CLOSE:SoundEvents.IRON_TRAPDOOR_OPEN,SoundSource.BLOCKS,.35f,1.45f);
                        if (!state.getValue(Tower.OPEN)) hint(user,"panelOff");
                    }
                }
                return InteractionResult.SUCCESS;
            }
            if (state.getValue(Tower.OPEN) && !player.isShiftKeyDown())
                return serviceTower(ItemStack.EMPTY,state,level,pos,player);
        }
        if (kind==Kind.TOWER && !state.getValue(LIT) && player.isShiftKeyDown() && player.getMainHandItem().isEmpty())
            return DriveBay.eject(level,pos,player);
        if (player instanceof ServerPlayer user && user.mayBuild()) {
            if (kind==Kind.TOWER) {
                if (!(level.getBlockEntity(pos) instanceof DriveBay bay) || !bay.rig.ready()) {
                    if (state.getValue(LIT)) level.setBlockAndUpdate(pos,state.setValue(LIT,false).setValue(VIEW,0));
                    if (level.getBlockEntity(pos) instanceof DriveBay tray) Workshop.report(user,tray.rig.post(false),tray.rig);
                    else user.sendSystemMessage(Component.translatable("gui.pixelpc.pc.bench"),true);
                    return InteractionResult.SUCCESS;
                }
                if (!state.getValue(LIT) && !bay.rig.post(false).isEmpty()) {
                    Workshop.report(user,bay.rig.post(false),bay.rig);
                    return InteractionResult.SUCCESS;
                }
                boolean switched=ComputerBlock.setPower(level,pos,!state.getValue(LIT));
                if (switched && !state.getValue(LIT)) Workshop.beep(user,"");
                if (!switched && bay.cooling.locked())
                    user.sendSystemMessage(Component.translatable("gui.pixelpc.bios.cool",bay.cooling.peak()),true);
            } else if (user.isShiftKeyDown() && user.getMainHandItem().isEmpty()
                    && (state.getValue(DOCKED)!=Grade.NONE || state.getValue(CAMERA) || state.getValue(PAD) || state.getValue(MOUSE)!=Grade.NONE)) {
                var slot=attachmentAt(state,pos,hit);
                if (level.setBlockAndUpdate(pos,clearSlot(state,slot))) {
                    level.playSound(null,pos,SoundEvents.LEVER_CLICK,SoundSource.BLOCKS,0.45F,1.0F);
                    if (!user.hasInfiniteMaterials()) {
                        var part=detach(state,slot);
                        if (!user.addItem(part)) user.drop(part,false);
                    }
                }
            } else if (!state.getValue(LIT) || !powered(level,pos)) {
                user.sendSystemMessage(Component.translatable("gui.pixelpc.connect"),true);
            } else if (ServerPlayNetworking.canSend(user,OpenComputer.TYPE)) {
                Minecord.open(user,pos,state.getValue(VIEW)==4);
            }
        }
        return InteractionResult.SUCCESS;
    }
}
