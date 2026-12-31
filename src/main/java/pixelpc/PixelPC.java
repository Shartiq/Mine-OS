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
    static Block keyboard,mouse,deskMat,kit,tower;
    static Item webcam,paste;

    private static final java.util.Map<String,Block> inputs=new java.util.LinkedHashMap<>();
    static Block input(String key,Hardware.Grade grade) {
        return inputs.get(grade==Hardware.Grade.STANDARD?key:key+"_"+grade.getSerializedName());
    }

    @Override
    public void onInitialize() {
        PayloadTypeRegistry.clientboundPlay().register(OpenComputer.TYPE, OpenComputer.CODEC);
        Assembly.register();
        Minecord.register();
        TrackServer.register();
        SteamineServer.register();
        Seat.register();
        var cameraKey=ResourceKey.create(Registries.ITEM,Identifier.fromNamespaceAndPath("pixelpc","webcam"));
        webcam=Registry.register(BuiltInRegistries.ITEM,cameraKey,new Item(new Item.Properties().setId(cameraKey)));
        var pasteKey=ResourceKey.create(Registries.ITEM,Identifier.fromNamespaceAndPath("pixelpc","thermal_paste_syringe"));
        paste=Registry.register(BuiltInRegistries.ITEM,pasteKey,new Item(new Item.Properties().setId(pasteKey)));
        for (var model:PhoneModel.values()) {
            var key=ResourceKey.create(Registries.ITEM,Identifier.fromNamespaceAndPath("pixelpc",model.id()));
            Registry.register(BuiltInRegistries.ITEM,key,new PhoneItem(new Item.Properties().setId(key).stacksTo(1),model));
        }
        var remoteKey=ResourceKey.create(Registries.ITEM,Identifier.fromNamespaceAndPath("pixelpc","tv_remote"));
        Registry.register(BuiltInRegistries.ITEM,remoteKey,new TvRemote(new Item.Properties().setId(remoteKey).stacksTo(1)));
        for (var part:PcPart.values()) {
            var key=ResourceKey.create(Registries.ITEM,Identifier.fromNamespaceAndPath("pixelpc",part.name()));
            var item=Registry.register(BuiltInRegistries.ITEM,key,new Item(new Item.Properties().setId(key)));
            part.bind(item);
        }
        for (var fan:Fan.values()) {
            var key=ResourceKey.create(Registries.ITEM,Identifier.fromNamespaceAndPath("pixelpc",fan.name()));
            fan.item=Registry.register(BuiltInRegistries.ITEM,key,new Item(new Item.Properties().setId(key)));
        }
        Workshop.register();
        pixelpc.cinema.Cinema.register();
        register("atm",AtmBlock::new);
        TvDisplay.register(register("television",TelevisionBlock::new));
        register("speaker",AccessoryBlock.Speaker::new);
        register("microphone_basic",p->new AccessoryBlock.Microphone(p,Hardware.Grade.BASIC));
        register("microphone",AccessoryBlock.Microphone::new);
        register("microphone_pro",p->new AccessoryBlock.Microphone(p,Hardware.Grade.PRO));
        register("arcpad",AccessoryBlock.Gamepad::new);
        register("console",AccessoryBlock.Console::new);
        register("disc",AccessoryBlock.Discs::new);
        register("chair",ChairBlock::new);
        var computer=register("computer",ComputerBlock::new);
        tower=register("tower",Hardware.WindowedTower::new);
        var bench=register("assembly_bench",AssemblyBlock::new);
        var go=register("minebook_go",p -> new ComputerBlock.Laptop(p,MineBook.GO));
        var one=register("minebook_one",p -> new ComputerBlock.Laptop(p,MineBook.ONE));
        var pro=register("minebook_pro",p -> new ComputerBlock.Laptop(p,MineBook.PRO));
        var classic=register("tower_basic",Hardware.WindowedTower::new);
        var prism=register("tower_pro",Hardware.WindowedTower::new);
        DriveBay.register(computer,tower,bench,go,one,pro,classic,prism);
        register("monitor_basic",Hardware.Monitor::new);
        register("monitor_pro",Hardware.Monitor::new);
        for (var model:Medium.values()) {
            var key=ResourceKey.create(Registries.ITEM,Identifier.fromNamespaceAndPath("pixelpc",model.name()));
            var item=Registry.register(BuiltInRegistries.ITEM,key,new Item(new Item.Properties().setId(key).stacksTo(1)));
            DriveBay.models.put(item,model);
        }
        register("desk",DeskBlock::new);
        for (var kind : Hardware.Kind.values()) {
            if (kind==Hardware.Kind.TOWER) continue;
            var hardware=register(kind.name().toLowerCase(java.util.Locale.ROOT), p -> switch(kind) {
                case MONITOR -> new Hardware.Monitor(p);
                case DESK_MAT -> new Hardware.Mat(p);
                default -> new Hardware(p,kind);
            });
            if (kind==Hardware.Kind.KEYBOARD) keyboard=hardware;
            if (kind==Hardware.Kind.MOUSE) mouse=hardware;
            if (kind==Hardware.Kind.DESK_MAT) deskMat=hardware;
            if (kind==Hardware.Kind.DESK_KIT) kit=hardware;
        }
        inputs.put("keyboard",keyboard);
        inputs.put("mouse",mouse);
        for (var grade:java.util.List.of(Hardware.Grade.BASIC,Hardware.Grade.PRO)) {
            for (var kind:java.util.List.of(Hardware.Kind.KEYBOARD,Hardware.Kind.MOUSE)) {
                String id=kind.name().toLowerCase(java.util.Locale.ROOT)+"_"+grade.getSerializedName();
                inputs.put(id,register(id,p->new Hardware(p,kind,grade)));
            }
        }
        var tab=ResourceKey.create(Registries.CREATIVE_MODE_TAB,Identifier.fromNamespaceAndPath("pixelpc","mine_os"));
        Registry.register(BuiltInRegistries.CREATIVE_MODE_TAB,tab,FabricCreativeModeTab.builder()
            .title(Component.translatable("itemGroup.pixelpc.mine_os"))
            .icon(()->new ItemStack(computer)).build());
        CreativeModeTabEvents.modifyOutputEvent(tab).register(output->{
            for (String name:java.util.List.of("computer","minebook_go","minebook_one","minebook_pro",
                    "desk","chair","monitor_basic","monitor_pro","monitor","keyboard_basic","keyboard","keyboard_pro",
                    "mouse_basic","mouse_pro","mouse","desk_mat","tower_basic","tower","tower_pro","assembly_bench"))
                output.accept(tabItem(name));
            for (var fan:Fan.values()) output.accept(fan.item);
            for (var item:Workshop.stock) if (item.visible()) output.accept(item);
            output.accept(paste);
            for (var model:PhoneModel.values()) output.accept(tabItem(model.id()));
            for (var part:PcPart.values()) output.accept(tabItem(part.name()));
            // Keep Medium ordinals stable for saved disks and network packets.
            java.util.Arrays.stream(Medium.values()).filter(d->d!=Medium.hdd_128 && d!=Medium.hdd_512)
                .sorted(java.util.Comparator.comparing((Medium drive)->drive.type).thenComparingInt(drive->drive.capacity))
                .forEach(drive->output.accept(tabItem(drive.name())));
            for (String name:java.util.List.of("webcam","microphone_basic","microphone","microphone_pro","speaker","console","arcpad","disc","television","tv_remote","atm"))
                output.accept(tabItem(name));
            for (var item:pixelpc.cinema.Cinema.items()) output.accept(item);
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
