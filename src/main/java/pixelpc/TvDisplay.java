package pixelpc;

import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

// Visual state is transient. No video or color history is written to the world.
public final class TvDisplay extends BlockEntity {
    public static BlockEntityType<TvDisplay> type;
    public final TvTint.Fade tint=new TvTint.Fade();

    static void register(Block tv) {
        type=Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE,
            Identifier.fromNamespaceAndPath("pixelpc","tv_display"),
            FabricBlockEntityTypeBuilder.create(TvDisplay::new,tv).build());
    }
    TvDisplay(BlockPos pos,BlockState state) { super(type,pos,state); }
}
