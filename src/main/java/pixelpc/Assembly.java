package pixelpc;

import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.state.BlockState;

public final class Assembly {
    private Assembly() {}
    public static final int UNDO=-1, FINISH=-2, REMOVE=-3, SYNC=-4, REMOVE_SSD=-5, CABLE=-6, BRUSH=-7, REMOVE_PSU=-8, ORDER=-9;
    public record View(BlockPos pos,UUID revision,ItemContainerContents contents,String status) implements CustomPacketPayload {
        public static final Type<View> TYPE=new Type<>(Identifier.fromNamespaceAndPath("pixelpc","assembly_view"));
        static final StreamCodec<RegistryFriendlyByteBuf,View> CODEC=StreamCodec.composite(
            BlockPos.STREAM_CODEC,View::pos, UUIDUtil.STREAM_CODEC,View::revision,
            ItemContainerContents.STREAM_CODEC,View::contents,ByteBufCodecs.STRING_UTF8,View::status,View::new);
        public Type<View> type() { return TYPE; }
    }
    // The client supplies a slot and an expected item ID, never item data or counts.
    public record Action(BlockPos pos,UUID revision,int slot,int mount,int item) implements CustomPacketPayload {
        public static final Type<Action> TYPE=new Type<>(Identifier.fromNamespaceAndPath("pixelpc","assembly_action"));
        static final StreamCodec<RegistryFriendlyByteBuf,Action> CODEC=StreamCodec.composite(
            BlockPos.STREAM_CODEC,Action::pos, UUIDUtil.STREAM_CODEC,Action::revision,
            ByteBufCodecs.INT,Action::slot,ByteBufCodecs.INT,Action::mount,ByteBufCodecs.INT,Action::item,Action::new);
        public Type<Action> type() { return TYPE; }
    }
    // Mounts 0..5 are ordinary fan slots. 100..103 encode individual
    // fastening actions and 104..107 start a new sequence.
    public static final int STEP=100, START=104, PASTE=1000;
    // Eight step codes per mount and orientation, with the same start bit as STEP.
    private static final int FAN_STEP=200;
    public static int fanStep(int mount,boolean flip,int code) {
        return FAN_STEP+16*mount+(flip?8:0)+code-STEP;
    }
    private record Pending(UUID revision,int slot,int item,int state,int group) {}
    private static final java.util.Map<ServerPlayer,Pending> pending=new java.util.WeakHashMap<>();
    static void register() {
        PayloadTypeRegistry.clientboundPlay().register(View.TYPE,View.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(Action.TYPE,Action.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(Action.TYPE,(packet,ctx)->handle(ctx.player(),packet));
    }
    public static boolean bench(BlockState state) { return state.getBlock() instanceof AssemblyBlock; }
    public static int chassis(BlockState state) {
        if (bench(state)) return state.getValue(AssemblyBlock.CASE);
        return switch (BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath()) {
            case "tower_basic" -> 1;
            case "tower_pro" -> 2;
            default -> 0;
        };
    }
    public static BlockState preview(Rig rig) {
        return model(BuiltInRegistries.BLOCK.getValue(Identifier.fromNamespaceAndPath("pixelpc","assembly_bench")).defaultBlockState(),rig);
    }
    static BlockState model(BlockState state,Rig rig) {
        return state.setValue(AssemblyBlock.STEP,rig.stage()).setValue(AssemblyBlock.CASE,rig.chassis())
            .setValue(AssemblyBlock.CPU,rig.chip()).setValue(AssemblyBlock.GPU,rig.card());
    }
    private static DriveBay nearby(ServerPlayer user,BlockPos pos) {
        var level=user.level();
        if (!user.isAlive() || !user.mayBuild() || user.isSpectator() || user.containerMenu!=user.inventoryMenu
                || !user.isWithinBlockInteractionRange(pos,0.5) || !level.hasChunkAt(pos)
                || !level.mayInteract(user,pos) || !bench(level.getBlockState(pos))
                || !ServerPlayNetworking.canSend(user,View.TYPE)) return null;
        return level.getBlockEntity(pos) instanceof DriveBay bay?bay:null;
    }
    static void open(ServerPlayer user,BlockPos pos) {
        var bay=nearby(user,pos);
        pending.remove(user);
        if (bay!=null) send(user,bay,"open");
    }
    private static void send(ServerPlayer user,DriveBay bay,String status) {
        ServerPlayNetworking.send(user,new View(bay.getBlockPos(),bay.revision,bay.rig.contents(),status));
    }
    private static void handle(ServerPlayer user,Action action) {
        var pos=action.pos;
        var bay=nearby(user,pos);
        if (bay==null) return;
        if (!bay.revision.equals(action.revision)) { send(user,bay,"changed"); return; }
        if (action.slot==SYNC) return;
        var rig=bay.rig;
        ItemStack back=ItemStack.EMPTY;
        String result="";
        var inv=user.getInventory();
        if (action.slot>=0 && action.slot<36) {
            var held=inv.getItem(action.slot);
            if (held.isEmpty() || BuiltInRegistries.ITEM.getId(held.getItem())!=action.item) {
                send(user,bay,"changed"); return;
            }
            int encoded=action.mount-FAN_STEP;
            boolean caseStep=encoded>=0 && encoded<16*Fan.CPU;
            int code=caseStep?STEP+(encoded&7):action.mount;
            int group=caseStep?encoded/8:-1;
            boolean step=code>=STEP && code<START+4;
            int mount=caseStep?encoded/16:step?Fan.CPU:action.mount;
            var fitting=Fitting.of(held,mount);
            if (caseStep && (fitting!=Fitting.CASE_FAN || !rig.mountAvailable(mount))) {
                send(user,bay,"changed"); return;
            }
            if (step || fitting!=null) {
                var previous=pending.remove(user);
                boolean start=code>=START;
                if (!step || fitting==null || !rig.fits(held) || fitting==Fitting.COOLER && !rig.canMountCooler()
                        || !start && (previous==null || !previous.revision.equals(bay.revision)
                            || previous.group!=group || previous.slot!=action.slot || previous.item!=action.item)) {
                    send(user,bay,"changed"); return;
                }
                int state=start?0:previous.state;
                int next=fitting.advance(state,code-(start?START:STEP));
                if (next==state) { send(user,bay,"changed"); return; }
                if (fitting.progress(next)<fitting.total()) {
                    pending.put(user,new Pending(bay.revision,action.slot,action.item,next,group));
                    return;
                }
            }
            boolean syringe=Rig.syringe(held);
            if (syringe) {
                int mask=action.mount-PASTE;
                if (!rig.applyPaste(mask,ThermalPaste.remaining(held))) { send(user,bay,"changed"); return; }
                ThermalPaste.spend(held,Integer.bitCount(mask),user);
            } else if (Fan.model(held)!=0) {
                if (!rig.mountAvailable(mount)) { send(user,bay,"case"); return; }
                if (mount==Fan.CPU && !rig.canMountCooler()) {
                    send(user,bay,"remove"); return;
                }
                back=caseStep?rig.mountFan(mount,held,(encoded&8)!=0):rig.swapFan(mount,held);
            } else {
                String issue=rig.insert(held);
                if (issue.isEmpty() && fitting==Fitting.BOARD) rig.startWiring();
                if (!issue.isEmpty()) { send(user,bay,issue); return; }
            }
            if (Rig.isSsd(held)) held.shrink(1);
            else if (!syringe) held.consume(1,user);
            inv.setChanged();
        } else if (action.slot==ORDER) {
            pending.remove(user);
            result="order."+ServiceOrders.act(user,bay,action.mount);
        } else if (action.slot==BRUSH) {
            pending.remove(user);
            if (!rig.brush(action.mount)) { send(user,bay,"changed"); return; }
        } else if (action.slot==CABLE) {
            pending.remove(user);
            if (action.mount<0 || !rig.connect(action.item,action.mount%8,action.mount/8)) {
                send(user,bay,"changed"); return;
            }
        } else {
            if (action.slot==UNDO) back=rig.undo();
            else if (action.slot==REMOVE_PSU) back=rig.takeSupply();
            else if (action.slot==REMOVE_SSD) back=rig.takeSsd();
            else if (action.slot==FINISH) back=rig.finish();
            else if (action.slot==REMOVE && rig.mountAvailable(action.mount))
                back=rig.swapFan(action.mount,ItemStack.EMPTY);
            if (back.isEmpty()) { send(user,bay,rig.hint()); return; }
            if (action.slot==REMOVE && action.mount==Fan.CPU || action.slot==UNDO && Fan.model(back)>0)
                rig.unplug(Cables.CPU);
            if ((rig.fanMask()&0x7fff)==0) rig.unplug(Cables.SYS);
        }
        bay.revision=UUID.randomUUID();
        if (!back.isEmpty() && !user.addItem(back)) user.drop(back,false);
        user.inventoryMenu.broadcastChanges();
        bay.setChanged();
        var level=user.level();
        level.setBlockAndUpdate(pos,bay.visualState());
        level.sendBlockUpdated(pos,bay.getBlockState(),bay.getBlockState(),2);
        level.playSound(action.slot==CABLE || action.slot==BRUSH?user:null,pos,SoundEvents.LEVER_CLICK,SoundSource.BLOCKS,0.55F,0.8F+rig.stage()*0.09F);
        send(user,bay,action.slot==FINISH?"done":result);
    }
}
