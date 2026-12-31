package pixelpc.cinema;

import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import static net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LIT;

public final class ProjectorEntity extends BlockEntity {
    public static BlockEntityType<ProjectorEntity> type;
    private CinemaState state=new CinemaState();
    // Set when panels or speakers near this projector changed; handled on the next cinema tick.
    boolean recheck=true;

    static void register(Block block) {
        type=Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,Identifier.fromNamespaceAndPath("pixelpc","projector"),
            FabricBlockEntityTypeBuilder.create(ProjectorEntity::new,block).build());
    }
    public ProjectorEntity(BlockPos pos,BlockState block) { super(type,pos,block); }

    public CinemaState state() { return state; }
    public boolean on() { return getBlockState().getValue(LIT); }

    void placed(ServerPlayer player) {
        state.owner=player.getUUID();
        state.ownerName=player.getGameProfile().name();
        CinemaServer.autoSetup(this,(ServerLevel)getLevel());
        changed();
    }
    void power(boolean on) {
        if (on()!=on) getLevel().setBlockAndUpdate(getBlockPos(),getBlockState().setValue(LIT,on));
    }
    void rotate() {
        getLevel().setBlockAndUpdate(getBlockPos(),getBlockState().setValue(FACING,getBlockState().getValue(FACING).getClockWise()));
        recheck=true;
    }
    // Saves and sends the new settings to everyone who has the chunk.
    void changed() {
        setChanged();
        if (getLevel() instanceof ServerLevel level) level.sendBlockUpdated(getBlockPos(),getBlockState(),getBlockState(),2);
    }

    @Override public void preRemoveSideEffects(BlockPos pos,BlockState old) {
        super.preRemoveSideEffects(pos,old);
        if (getLevel() instanceof ServerLevel level) CinemaServer.dark(this,level);
    }
    @Override protected void saveAdditional(ValueOutput out) {
        super.saveAdditional(out);
        out.putString("Cinema",state.encode(false));
    }
    @Override protected void loadAdditional(ValueInput in) {
        super.loadAdditional(in);
        var live=state;
        state=CinemaState.decode(in.getStringOr("Cinema",""));
        // A reload of the saved data on the server must not lose the running show.
        if (getLevel()==null || !getLevel().isClientSide()) {
            state.stream=live.stream;
            state.host=live.host;
            state.hostName=live.hostName;
            state.paused=live.paused;
            state.shared=live.shared;
        }
    }
    @Override public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        var tag=new CompoundTag();
        tag.putString("Cinema",state.encode(true));
        return tag;
    }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
