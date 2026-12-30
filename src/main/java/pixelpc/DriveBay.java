package pixelpc;

import java.util.*;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.*;

public final class DriveBay extends BlockEntity {
    static BlockEntityType<DriveBay> type;
    public static BlockEntityType<DriveBay> type() { return type; }
    UUID revision=UUID.randomUUID();
    final TowerCooling cooling=new TowerCooling();
    private int rgb;
    public int rgb() { return rgb; }
    void setRgb(int value) {
        if (value<0 || value>=72) return;
        rgb=value;
        setChanged();
        var state=getBlockState();
        getLevel().sendBlockUpdated(getBlockPos(),state,state,2);
    }
    private int clientFans,visuals,dustStage;
    public int dustStage() { return dustStage; }
    private int speeds=30030;
    private long spinTime;
    private float cpuPhase,casePhase;
    // Use the same per-group duty values for rotor animation and local fan audio.
    public float fanSpeed() {
        if (!(getBlockState().getBlock() instanceof Hardware.Tower)) return .4f;
        return TowerCooling.soundSpeed(clientFans,speeds/1000,speeds%1000);
    }
    public float spin(boolean cpu,float dt) {
        long ticks=getLevel().getGameTime()-spinTime;
        int duty=cpu?speeds/1000:speeds%1000;
        return (cpu?cpuPhase:casePhase)+((ticks%3000)+dt)*duty*.12f;
    }
    void syncFans() {
        int next=cooling.duty(true)*1000+cooling.duty(false);
        if (speeds==next && dustStage==cooling.dustStage()) return;
        dustStage=cooling.dustStage();
        speeds=next;
        var state=getBlockState();
        getLevel().sendBlockUpdated(getBlockPos(),state,state,2);
    }
    private int clientPaste,clientCables;
    public int cables() { return clientCables; }
    public int pasteMask() { return clientPaste; }
    public int visuals() { return visuals; }
    public int visibleFans() { return clientFans; }
    @Override public net.minecraft.nbt.CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        var tag=new net.minecraft.nbt.CompoundTag();
        tag.putInt("Rgb",rgb);
        tag.putInt("FanDuty",speeds);
        tag.putInt("DustStage",cooling.dustStage());
        tag.putInt("CaseFans",rig.fanMask());
        tag.putInt("PasteMask",rig.canMountCooler()?rig.pasteMask():0);
        tag.putInt("Cables",rig.visibleCables());
        tag.putInt("AssemblyVisuals",rig.visuals());
        return tag;
    }
    @Override public net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket getUpdatePacket() {
        return net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket.create(this);
    }
    static final Map<Item,Medium> models=new LinkedHashMap<>();
    private ItemStack disk=ItemStack.EMPTY;

    Rig rig=new Rig();
    private Edition installed;
    boolean installSystem(Edition os) {
        if (os==null || !os.needs.supports(specs())) return false;
        installed=os;
        setChanged();
        return true;
    }

    static void register(Block... blocks) {
        type=Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,
            Identifier.fromNamespaceAndPath("pixelpc","drive_bay"),
            FabricBlockEntityTypeBuilder.create(DriveBay::new,blocks).build());
        net.fabricmc.fabric.api.event.lifecycle.v1.ServerBlockEntityEvents.BLOCK_ENTITY_LOAD.register((entity,level)->{
            if (entity instanceof DriveBay bay && (bay.visualState()!=bay.getBlockState()
                    || bay.getBlockState().getBlock() instanceof Hardware.Tower && bay.getBlockState().getValue(ComputerBlock.LIT)))
                level.scheduleTick(bay.getBlockPos(),bay.getBlockState().getBlock(),1);
        });
    }
    // Reconstruct block models from saved parts, including worlds predating the layout properties.
    BlockState visualState() {
        var state=getBlockState();
        if (state.getBlock() instanceof AssemblyBlock)
            return Assembly.model(state,rig);
        if (!(state.getBlock() instanceof Hardware.Tower)) return state;
        if (state.getBlock() instanceof Hardware.WindowedTower) {
            var model=models.get(disk.getItem());
            state=state.setValue(Hardware.WindowedTower.DRIVE,model==null?0:model.ordinal()+1);
        }
        return state.setValue(ComputerBlock.LIT,rig.ready() && state.getValue(ComputerBlock.LIT))
            .setValue(Hardware.VIEW,rig.ready()?rig.card()+1:0)
            .setValue(Hardware.Tower.LAYOUT,rig.chip()+(rig.stage()==7?3:0));
    }

    static DriveBay running(net.minecraft.world.level.BlockGetter world,BlockPos pos) {
        var state=world.getBlockState(pos);
        return state.getBlock() instanceof Hardware.Tower && state.getValue(ComputerBlock.LIT)
            && world.getBlockEntity(pos) instanceof DriveBay bay && bay.rig.ready()?bay:null;
    }

    private UUID portableId;
    final MineBook.Heat heat=new MineBook.Heat();
    MineBook model() {
        return getBlockState().getBlock() instanceof ComputerBlock pc?pc.model:null;
    }

    DriveBay(BlockPos pos,BlockState state) {
        super(type,pos,state);
        if (ComputerBlock.laptop(state)) portableId=UUID.randomUUID();
    }

    String address() {
        return portableId==null?null:"minebook/"+portableId;
    }

    private void restoreId(String saved) {
        if (portableId==null) return;
        try { portableId=UUID.fromString(saved); }
        catch (IllegalArgumentException ignored) { /* Keep the fresh serial. */ }
    }

    @Override protected void collectImplicitComponents(net.minecraft.core.component.DataComponentMap.Builder builder) {
        super.collectImplicitComponents(builder);
        if (portableId==null) return;
        var tag=new net.minecraft.nbt.CompoundTag();
        tag.putString("minebook_id",portableId.toString());
        tag.putInt("ActiveSeconds",heat.duration());
        tag.putInt("Temperature",heat.raw());
        tag.putLong("HeatTime",heat.time());
        tag.putBoolean("Overheated",heat.locked());
        if (installed!=null) tag.putString("OperatingSystem",installed.name());
        builder.set(DataComponents.CUSTOM_DATA,CustomData.of(tag));
    }

    @Override protected void applyImplicitComponents(net.minecraft.core.component.DataComponentGetter components) {
        super.applyImplicitComponents(components);
        if (portableId==null) return;
        var data=components.get(DataComponents.CUSTOM_DATA);
        if (data==null) return;
        var tag=data.copyTag();
        restoreId(tag.getStringOr("minebook_id",""));
        heat.restore(tag.getIntOr("Temperature",320),tag.getLongOr("HeatTime",-1),tag.getBooleanOr("Overheated",false),
            tag.getIntOr("ActiveSeconds",0));
        installed=Edition.parse(tag.getStringOr("OperatingSystem",""));
    }

    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.putInt("Rgb",rgb);
        if (getBlockState().getBlock() instanceof Hardware.Tower) out.putString("TowerCooling",cooling.save());
        if (portableId!=null) {
            out.putString("minebook_id",portableId.toString());
            out.putInt("ActiveSeconds",heat.duration());
            out.putInt("Temperature",heat.raw());
            out.putLong("HeatTime",heat.time());
            out.putBoolean("Overheated",heat.locked());
        }
        if (installed!=null) out.putString("OperatingSystem",installed.name());
        if (!rig.empty()) out.store("Assembly",net.minecraft.world.item.component.ItemContainerContents.CODEC,rig.contents());
        if (!disk.isEmpty()) out.store("Disk",ItemStack.CODEC,disk);
    }
    @Override protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        rgb=Math.clamp(in.getIntOr("Rgb",0),0,71);
        cooling.restore(in.getStringOr("TowerCooling",""));
        if (getLevel()!=null && getLevel().isClientSide()) {
            cpuPhase=spin(true,0)%360;
            casePhase=spin(false,0)%360;
            spinTime=getLevel().getGameTime();
        }
        speeds=in.getIntOr("FanDuty",30030);
        dustStage=in.getIntOr("DustStage",cooling.dustStage());
        clientFans=in.getIntOr("CaseFans",0);
        clientPaste=in.getIntOr("PasteMask",0)&ThermalPaste.ALL;
        clientCables=in.getIntOr("Cables",0);
        visuals=in.getIntOr("AssemblyVisuals",clientFans);
        restoreId(in.getStringOr("minebook_id",""));
        if (portableId!=null) heat.restore(in.getIntOr("Temperature",320),in.getLongOr("HeatTime",-1),in.getBooleanOr("Overheated",false),
            in.getIntOr("ActiveSeconds",0));
        installed=Edition.parse(in.getStringOr("OperatingSystem",""));
        rig=in.read("Assembly",net.minecraft.world.item.component.ItemContainerContents.CODEC)
            .map(Rig::load).orElseGet(Rig::new);
        disk=in.read("Disk",ItemStack.CODEC).orElse(ItemStack.EMPTY);
    }
    @Override public void preRemoveSideEffects(BlockPos pos,BlockState replacement) {
        if (replacement.getBlock()==getBlockState().getBlock()) return;
        if (getLevel()!=null && !getLevel().isClientSide()) {
            boolean bench=getBlockState().getBlock() instanceof AssemblyBlock;
            while (!rig.empty()) {
                var part=rig.undo();
                // A placed tower already drops its chassis via the normal loot table.
                if (bench || !rig.empty()) Block.popResource(getLevel(),getBlockPos(),part);
            }
        }
        if (getLevel()!=null && !getLevel().isClientSide() && !disk.isEmpty()) {
            Block.popResource(getLevel(),getBlockPos(),disk);
            disk=ItemStack.EMPTY;
        }
        super.preRemoveSideEffects(pos,replacement);
    }
    private static UUID serial(ItemStack stack) {
        String value=stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag()
            .getStringOr("pixelpc_drive","");
        try { return UUID.fromString(value); }
        catch (IllegalArgumentException invalid) { return null; }
    }
    void install(ItemStack stack) {
        if (!disk.isEmpty() || !models.containsKey(stack.getItem()) || stack.isEmpty())
            throw new IllegalArgumentException("Invalid disk insertion");
        disk=stack.split(1);
        if (serial(disk)==null) {
            var id=UUID.randomUUID();
            CustomData.update(DataComponents.CUSTOM_DATA,disk,
                tag->tag.putString("pixelpc_drive",id.toString()));
            disk.set(DataComponents.ITEM_NAME,Component.literal(
                models.get(disk.getItem()).label()+" · "+id.toString().substring(0,6)));
        }
    }
    ItemStack take() {
        var item=disk;
        disk=ItemStack.EMPTY;
        return item;
    }
    Medium.Disk mounted() {
        Medium model=models.get(disk.getItem());
        UUID id=model==null?null:serial(disk);
        return id==null?null:new Medium.Disk(model,id);
    }
    static Medium.Disk find(Level level,BlockPos pos) {
        var bay=resolve(level,pos);
        return bay==null?null:bay.mounted();
    }
    PcSpecs specs() {
        var mounted=mounted();
        var model=mounted==null?null:mounted.model();
        var pc=portableId!=null?model().specs
            :getBlockState().getBlock() instanceof ComputerBlock?PcSpecs.retro(model)
            :new PcSpecs(rig.cpu(),rig.ready()?rig.memory():8,rig.gpu(),model);
        return installed==null?pc:pc.withSystem(installed);
    }
    static PcSpecs specs(Level level,BlockPos pos) {
        var bay=resolve(level,pos);
        if (bay!=null) return bay.specs();
        // Old saves may not yet have a block entity at this position.
        return level.getBlockState(pos).getBlock() instanceof ComputerBlock?PcSpecs.retro(null):PcSpecs.LEGACY;
    }
    static DriveBay resolve(Level level,BlockPos pos) {
        if (level.getBlockEntity(pos) instanceof DriveBay bay) return bay;
        DriveBay fallback=null;
        if (Hardware.monitor(level.getBlockState(pos))) {
            for (var dir:Direction.values()) {
                var p=pos.relative(dir);
                var bay=running(level,p);
                if (bay!=null) {
                    if (!bay.disk.isEmpty()) return bay;
                    if (fallback==null) fallback=bay;
                }
            }
        }
        return fallback;
    }
    private void driveChanged() {
        setChanged();
        if (getBlockState().getBlock() instanceof Hardware.WindowedTower && getLevel()!=null)
            getLevel().setBlockAndUpdate(getBlockPos(),visualState());
    }

    static InteractionResult insert(Level level,BlockPos pos,Player player,ItemStack stack) {
        if (player instanceof ServerPlayer user && user.mayBuild()) {
            var state=level.getBlockState(pos);
            if (state.getValue(ComputerBlock.LIT)) message(user,"powerOff");
            else {
                var entity=level.getBlockEntity(pos);
                // Computers placed before 0.30 have no saved block entity.
                if (entity==null) {
                    entity=new DriveBay(pos,state);
                    level.setBlockEntity(entity);
                }
                if (entity instanceof DriveBay bay) {
                    if (!bay.disk.isEmpty()) message(user,"occupied");
                    else {
                        bay.install(stack);
                        bay.driveChanged();
                        message(user,"inserted");
                    }
                }
            }
        }
        return InteractionResult.SUCCESS;
    }
    static InteractionResult eject(Level level,BlockPos pos,Player player) {
        if (player instanceof ServerPlayer user && user.mayBuild()) {
            if (level.getBlockState(pos).getValue(ComputerBlock.LIT)) message(user,"powerOff");
            else if (level.getBlockEntity(pos) instanceof DriveBay bay && !bay.disk.isEmpty()) {
                var item=bay.take();
                bay.driveChanged();
                if (!user.addItem(item)) user.drop(item,false);
                message(user,"ejected");
            } else message(user,"noDrive");
        }
        return InteractionResult.SUCCESS;
    }
    private static void message(ServerPlayer player,String key) {
        player.sendSystemMessage(Component.translatable("gui.pixelpc.fs."+key),true);
    }
}
