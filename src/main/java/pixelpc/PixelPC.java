package pixelpc;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.creativetab.v1.FabricCreativeModeTab;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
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
        var remoteKey=ResourceKey.create(Registries.ITEM,Identifier.fromNamespaceAndPath("pixelpc","tv_remote"));
        var remote=Registry.register(BuiltInRegistries.ITEM,remoteKey,new TvRemote(new Item.Properties().setId(remoteKey).stacksTo(1)));
        for (var part:PcPart.values()) {
            var key=ResourceKey.create(Registries.ITEM,Identifier.fromNamespaceAndPath("pixelpc",part.name()));
            var item=Registry.register(BuiltInRegistries.ITEM,key,new Item(new Item.Properties().setId(key)));
            part.bind(item);
        }
        register("atm",AtmBlock::new);
        TvDisplay.register(register("television",TelevisionBlock::new));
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
        }
        register("desk",DeskBlock::new);
        for (var kind : Hardware.Kind.values()) {
            if (kind==Hardware.Kind.TOWER) continue;
            var hardware=register(kind.name().toLowerCase(java.util.Locale.ROOT), p -> kind==Hardware.Kind.MONITOR?new Hardware.Monitor(p):new Hardware(p,kind));
            if (kind==Hardware.Kind.KEYBOARD) keyboard=hardware;
        }
        var tab=ResourceKey.create(Registries.CREATIVE_MODE_TAB,Identifier.fromNamespaceAndPath("pixelpc","mine_os"));
        Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB,tab,FabricCreativeModeTab.builder()
            .title(Component.translatable("itemGroup.pixelpc.mine_os"))
            .icon(()->new ItemStack(computer)).build());
        CreativeModeTabEvents.modifyOutputEvent(tab).register(output->{
            for (String name:java.util.List.of("computer","minebook_go","minebook_one","minebook_pro",
                    "desk","chair","monitor","keyboard","tower","assembly_bench"))
                output.accept(tabItem(name));
            output.accept(remote);
            for (var part:PcPart.values()) output.accept(tabItem(part.name()));
            for (var drive:Medium.values()) output.accept(tabItem(drive.name()));
            for (String name:java.util.List.of("webcam","microphone","speaker","console","disc","atm","television"))
                output.accept(tabItem(name));
        });
    }

    private static Item tabItem(String name) {
        return BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath("pixelpc",name)).orElseThrow();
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
        Registry.register(BuiltInRegistries.ITEM, itemKey,new BlockItem(computer,properties));
        return computer;
    }
}
