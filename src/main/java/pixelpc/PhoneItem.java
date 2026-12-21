package pixelpc;

import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;

public final class PhoneItem extends Item {
    private static final String KEY="mineos_phone";
    public final PhoneModel model;
    PhoneItem(Properties properties,PhoneModel model) { super(properties); this.model=model; }

    public static UUID serial(ItemStack stack) {
        if (!(stack.getItem() instanceof PhoneItem)) return null;
        var raw=stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag().getStringOr(KEY,"");
        try { return UUID.fromString(raw); }
        catch (IllegalArgumentException invalid) { return null; }
    }

    public record Held(PhoneModel model,InteractionHand hand,UUID serial) {
        public boolean active(Player player) {
            var stack=player.getItemInHand(hand);
            return stack.getItem() instanceof PhoneItem phone && phone.model==model && serial.equals(PhoneItem.serial(stack));
        }
    }

    @Override public InteractionResult use(Level level,Player player,InteractionHand hand) {
        if (player instanceof ServerPlayer user && !player.isSpectator()) {
            var stack=user.getItemInHand(hand);
            if (serial(stack)==null) {
                var id=UUID.randomUUID();
                CustomData.update(DataComponents.CUSTOM_DATA,stack,tag->tag.putString(KEY,id.toString()));
                user.inventoryMenu.broadcastChanges();
            }
            Minecord.openPhone(user,new Held(model,hand,serial(stack)));
        }
        return InteractionResult.SUCCESS;
    }
}
