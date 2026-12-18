package pixelpc;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;

public final class PixelPC implements ModInitializer {
    static Block keyboard,tower;
    static Item webcam;

    @Override
    public void onInitialize() {
        PayloadTypeRegistry.clientboundPlay().register(OpenComputer.TYPE, OpenComputer.CODEC);
        Minecord.register();
        TrackServer.register();
        SteamineServer.register();
        Seat.register();
        var cameraKey=ResourceKey.create(Registries.ITEM,Identifier.fromNamespaceAndPath("pixelpc","webcam"));
        webcam=Registry.register(BuiltInRegistries.ITEM,cameraKey,new Item(new Item.Properties().setId(cameraKey)));
        var tab=ResourceKey.create(Registries.CREATIVE_MODE_TAB,Identifier.withDefaultNamespace("functional_blocks"));
        CreativeModeTabEvents.modifyOutputEvent(tab).register(output->output.accept(webcam));
        for (var part:PcPart.values()) {
            var key=ResourceKey.create(Registries.ITEM,Identifier.fromNamespaceAndPath("pixelpc",part.name()));
            var item=Registry.register(BuiltInRegistries.ITEM,key,new Item(new Item.Properties().setId(key)));
            part.bind(item);
            CreativeModeTabEvents.modifyOutputEvent(tab).register(output->output.accept(item));
        }
        register("atm",AtmBlock::new);
        register("speaker",AccessoryBlock.Speaker::new);
        register("microphone",AccessoryBlock.Microphone::new);
        register("console",AccessoryBlock.Console::new);
        register("disc",AccessoryBlock.Discs::new);
        register("chair",ChairBlock::new);
        var computer=register("computer",ComputerBlock::new);
        tower=register("tower",Hardware.Tower::new);
        var bench=register("assembly_bench",AssemblyBlock::new);
        var go=register("minebook_go",p -> new ComputerBlock.Laptop(p,MineBook.GO));
        var one=register("minebook_one",p -> new ComputerBlock.Laptop(p,MineBook.ONE));
        var pro=register("minebook_pro",p -> new ComputerBlock.Laptop(p,MineBook.PRO));
        DriveBay.register(computer,tower,bench,go,one,pro);
        for (var model:Medium.values()) {
            var key=ResourceKey.create(Registries.ITEM,Identifier.fromNamespaceAndPath("pixelpc",model.name()));
            var item=Registry.register(BuiltInRegistries.ITEM,key,new Item(new Item.Properties().setId(key).stacksTo(1)));
            DriveBay.models.put(item,model);
            CreativeModeTabEvents.modifyOutputEvent(tab).register(output->output.accept(item));
        }
        register("desk",DeskBlock::new);
        for (var kind : Hardware.Kind.values()) {
            if (kind==Hardware.Kind.TOWER) continue;
            var hardware=register(kind.name().toLowerCase(java.util.Locale.ROOT), p -> kind==Hardware.Kind.MONITOR?new Hardware.Monitor(p):new Hardware(p,kind));
            if (kind==Hardware.Kind.KEYBOARD) keyboard=hardware;
        }
    }

    private Block register(String name,java.util.function.Function<BlockBehaviour.Properties,Block> factory) {
        var id = Identifier.fromNamespaceAndPath("pixelpc", name);
        var blockKey = ResourceKey.create(Registries.BLOCK, id);
        var itemKey = ResourceKey.create(Registries.ITEM, id);
        var computer = Registry.register(BuiltInRegistries.BLOCK, blockKey,
            factory.apply(BlockBehaviour.Properties.of().setId(blockKey)
                .strength(1.5F).sound(SoundType.METAL).noOcclusion()
                .lightLevel(state -> state.hasProperty(ComputerBlock.LIT) && state.getValue(ComputerBlock.LIT) ? 6 : 0)));
        var properties=new Item.Properties().setId(itemKey).useBlockDescriptionPrefix();
        if (ComputerBlock.laptop(computer.defaultBlockState())) properties.stacksTo(1);
        var item = Registry.register(BuiltInRegistries.ITEM, itemKey,new BlockItem(computer,properties));
        var tab = ResourceKey.create(Registries.CREATIVE_MODE_TAB, Identifier.withDefaultNamespace("functional_blocks"));
        CreativeModeTabEvents.modifyOutputEvent(tab).register(output -> output.accept(item));
        return computer;
    }
}
