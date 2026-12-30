package pixelpc;

import java.util.*;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.*;
import net.minecraft.resources.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;

public final class Workshop extends Item {
    static final List<Workshop> stock=new ArrayList<>();
    boolean visible() { return watts>0 || BuiltInRegistries.ITEM.getKey(this).getPath().startsWith("box_"); }
    private static final Map<Item,Item> boxes=new HashMap<>();
    static Item packed(Item item) { return boxes.getOrDefault(item,item); }
    private final int watts;
    private final Item inside;
    private Workshop(Properties props,int watts,Item inside) {
        super(props);
        this.watts=watts;
        this.inside=inside;
    }
    private static Workshop add(String name,int watts,Item inside) {
        var key=ResourceKey.create(Registries.ITEM,Identifier.fromNamespaceAndPath("pixelpc",name));
        var item=new Workshop(new Item.Properties().setId(key).stacksTo(name.startsWith("box_")?64:1),watts,inside);
        Registry.register(BuiltInRegistries.ITEM,key,item);
        stock.add(item);
        return item;
    }
    static void register() {
        for (int w:new int[]{450,750}) box("psu_"+w,add("psu_"+w,w,null));
        for (var p:PcPart.values()) box(p.name(),BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath("pixelpc",p.name())));
        for (var f:Fan.values()) box(f.name(),f.item);
    }
    private static void box(String id,Item part) {
        var cap=add("cap_"+id,0,part);
        var bag=add("bag_"+id,0,cap);
        boxes.put(part,add("box_"+id,0,bag));
    }
    public static int watts(ItemStack stack) {
        return stack.getItem() instanceof Workshop w?w.watts:0;
    }
    @Override public InteractionResult use(Level level,Player player,InteractionHand hand) {
        if (inside==null || !player.getItemInHand(hand).is(this)) return InteractionResult.PASS;
        if (player instanceof ServerPlayer server) {
            var result=new ItemStack(inside);
            server.sendSystemMessage(result.getHoverName(),true);
            var held=server.getItemInHand(hand);
            if (held.getCount()==1) server.setItemInHand(hand,result);
            else {
                held.shrink(1);
                if (!server.addItem(result)) server.drop(result,false);
            }
            level.playSound(null,server.blockPosition(),net.minecraft.sounds.SoundEvents.BUNDLE_REMOVE_ONE,
                net.minecraft.sounds.SoundSource.PLAYERS,.5f,1.2f);
        }
        return InteractionResult.SUCCESS;
    }
    public static int beeps(String code) {
        if (code.isEmpty()) return 1;
        return switch(code.charAt(0)) { case 'M' -> 3; case 'V' -> 4; case 'F','C' -> 5; default -> 2; };
    }
    private static final Map<ServerPlayer,Integer> pulses=new WeakHashMap<>();
    static void beep(ServerPlayer player,String code) { pulses.put(player,beeps(code)); }
    static void pulse() {
        pulses.entrySet().removeIf(entry->{
            var player=entry.getKey();
            if (player.isRemoved()) return true;
            var count=entry.getValue();
            player.level().playSound(null,player.blockPosition(),net.minecraft.sounds.SoundEvents.NOTE_BLOCK_BIT.value(),
                net.minecraft.sounds.SoundSource.BLOCKS,.45f,1.6f);
            entry.setValue(count-1);
            return count<=1;
        });
    }
    static void report(ServerPlayer user,String code,Rig rig) {
        beep(user,code);
        user.sendSystemMessage(Component.literal("POST  "+code+"   ").append(Component.translatable(
            "gui.pixelpc.pc.workshop."+code)).append("  "+rig.demand(100,100)+" / "+rig.watts()+" W"),false);
    }
}
