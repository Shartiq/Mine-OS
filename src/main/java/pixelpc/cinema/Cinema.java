package pixelpc.cinema;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;

// Registration of the projector cinema: blocks, the remote and the network channels.
public final class Cinema {
    private static final List<Item> items=new ArrayList<>();
    public static List<Item> items() { return items; }
    private Cinema() {}

    public static void register() {
        PayloadTypeRegistry.serverboundPlay().register(CinemaMessage.TYPE,CinemaMessage.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(CinemaMessage.TYPE,CinemaMessage.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(CinemaMedia.TYPE,CinemaMedia.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(CinemaMedia.TYPE,CinemaMedia.CODEC);
        ProjectorEntity.register(block("projector",ProjectorBlock::new,SoundType.METAL,1.5f,0,BlockItem::new));
        block("cinema_screen",ScreenBlock::new,SoundType.WOOL,.3f,0,ScreenItem::new);
        block("cinema_tower",SpeakerBlock.Tower::new,SoundType.WOOD,1.5f,0,BlockItem::new);
        block("cinema_center",p->new SpeakerBlock(p,SpeakerBlock.Kind.CENTER),SoundType.WOOD,1.5f,0,BlockItem::new);
        block("cinema_surround",p->new SpeakerBlock(p,SpeakerBlock.Kind.SURROUND),SoundType.WOOD,1.5f,0,BlockItem::new);
        block("cinema_sub",p->new SpeakerBlock(p,SpeakerBlock.Kind.SUB),SoundType.WOOD,1.5f,0,BlockItem::new);
        var key=ResourceKey.create(Registries.ITEM,id("cinema_remote"));
        items.add(Registry.register(BuiltInRegistries.ITEM,key,new CinemaRemote(new Item.Properties().setId(key).stacksTo(1))));
        CinemaServer.register();
    }

    private static Identifier id(String name) { return Identifier.fromNamespaceAndPath("pixelpc",name); }

    private interface ItemFactory { Item create(Block block,Item.Properties properties); }

    private static Block block(String name,Function<BlockBehaviour.Properties,Block> factory,SoundType sound,float strength,int light,ItemFactory item) {
        var blockKey=ResourceKey.create(Registries.BLOCK,id(name));
        var itemKey=ResourceKey.create(Registries.ITEM,id(name));
        var block=Registry.register(BuiltInRegistries.BLOCK,blockKey,factory.apply(BlockBehaviour.Properties.of().setId(blockKey)
            .strength(strength).sound(sound).noOcclusion().lightLevel(state->light)));
        items.add(Registry.register(BuiltInRegistries.ITEM,itemKey,item.create(block,new Item.Properties().setId(itemKey).useBlockDescriptionPrefix())));
        return block;
    }
}
