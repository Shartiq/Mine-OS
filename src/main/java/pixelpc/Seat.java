package pixelpc;

import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.vehicle.DismountHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

public final class Seat extends Entity {
    private static final ResourceKey<EntityType<?>> KEY=ResourceKey.create(Registries.ENTITY_TYPE,
        Identifier.fromNamespaceAndPath("pixelpc","seat"));
    // Minecraft requires serializable mounts. tick() removes empty seats.
    public static final EntityType<Seat> TYPE=EntityType.Builder.<Seat>of(Seat::new,MobCategory.MISC)
        .sized(0.1F,0.1F).passengerAttachments(0F).noSummon().noLootTable().clientTrackingRange(8).build(KEY);

    static void register() { Registry.register(BuiltInRegistries.ENTITY_TYPE,KEY,TYPE); }

    Seat(EntityType<? extends Seat> type,Level level) {
        super(type,level);
        noPhysics=true;
        setNoGravity(true);
        setInvisible(true);
    }

    @Override public void tick() {
        super.tick();
        if (!level().isClientSide() && (!isVehicle() || !(level().getBlockState(blockPosition()).getBlock() instanceof ChairBlock))) {
            ejectPassengers();
            discard();
        }
    }

    @Override public Vec3 getDismountLocationForPassenger(LivingEntity rider) {
        var state=level().getBlockState(blockPosition());
        var front=state.getBlock() instanceof ChairBlock ? state.getValue(ChairBlock.FACING) : Direction.NORTH;
        for (var dir:new Direction[]{front.getClockWise(),front.getCounterClockWise(),front.getOpposite(),front}) {
            var safe=DismountHelper.findSafeDismountLocation(rider.getType(),level(),blockPosition().relative(dir),true);
            if (safe!=null) return safe;
        }
        return super.getDismountLocationForPassenger(rider);
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {}
    @Override protected void readAdditionalSaveData(ValueInput input) {}
    @Override protected void addAdditionalSaveData(ValueOutput output) {}
    @Override public boolean hurtServer(ServerLevel level,DamageSource source,float amount) { return false; }
}
