package pixelpc.cinema;

import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.ChatFormatting;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.level.Level;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;

// Places single panels like any block. With Shift, two clicks mark opposite corners and the
// whole rectangle is filled from the inventory.
public final class ScreenItem extends BlockItem {
    private record Corner(GlobalPos pos,Direction facing,long until) {}
    private static final Map<UUID,Corner> corners=new ConcurrentHashMap<>();

    public ScreenItem(Block block,Properties properties) { super(block,properties); }

    static void forget(UUID player) { corners.remove(player); }

    @Override public InteractionResult useOn(UseOnContext context) {
        var player=context.getPlayer();
        if (player==null || !player.isShiftKeyDown()) return super.useOn(context);
        if (!(player instanceof ServerPlayer user)) return InteractionResult.SUCCESS;
        var place=new BlockPlaceContext(context);
        var level=user.level();
        var pos=place.getClickedPos().immutable();
        var facing=ScreenBlock.facing(place);
        // A click on a panel itself marks that panel.
        if (level.getBlockState(context.getClickedPos()).getBlock() instanceof ScreenBlock) {
            pos=context.getClickedPos().immutable();
            facing=level.getBlockState(pos).getValue(ScreenBlock.FACING);
        }
        long now=level.getGameTime();
        var first=corners.get(user.getUUID());
        if (first==null || now>first.until || !first.pos.dimension().equals(level.dimension())
                || first.facing.getAxis()!=facing.getAxis() && first.pos.pos().get(first.facing.getAxis())!=pos.get(first.facing.getAxis())) {
            corners.put(user.getUUID(),new Corner(GlobalPos.of(level.dimension(),pos),facing,now+1200));
            user.sendSystemMessage(Component.translatable("gui.pixelpc.cinema.corner").withStyle(ChatFormatting.AQUA),true);
            return InteractionResult.SUCCESS;
        }
        corners.remove(user.getUUID());
        fill(user,first.pos.pos(),pos,first.facing,context.getItemInHand());
        return InteractionResult.SUCCESS;
    }

    private void fill(ServerPlayer user,BlockPos a,BlockPos b,Direction facing,ItemStack held) {
        var level=user.level();
        if (a.get(facing.getAxis())!=b.get(facing.getAxis())) {
            user.sendSystemMessage(Component.translatable("gui.pixelpc.cinema.plane").withStyle(ChatFormatting.RED),true);
            return;
        }
        int w=Math.max(Math.abs(a.getX()-b.getX()),Math.abs(a.getZ()-b.getZ()))+1,h=Math.abs(a.getY()-b.getY())+1;
        if (w>ScreenArea.MAX_WIDTH || h>ScreenArea.MAX_HEIGHT) {
            user.sendSystemMessage(Component.translatable("gui.pixelpc.cinema.tooBig",ScreenArea.MAX_WIDTH,ScreenArea.MAX_HEIGHT).withStyle(ChatFormatting.RED),true);
            return;
        }
        var state=getBlock().defaultBlockState().setValue(ScreenBlock.FACING,facing);
        int missing=0,placed=0,blocked=0;
        for (var pos:BlockPos.betweenClosed(a,b)) {
            var old=level.getBlockState(pos);
            if (ScreenBlock.panel(old,facing)) continue;
            if (!old.canBeReplaced() || !level.isInWorldBounds(pos) || !user.mayInteract(level,pos) || !user.mayBuild() || !allowed(user,level,pos.immutable(),facing)) { blocked++; continue; }
            var stack=user.hasInfiniteMaterials()?held:next(user);
            if (stack==null) { missing++; continue; }
            if (!level.setBlock(pos.immutable(),state,2)) { blocked++; continue; }
            if (!user.hasInfiniteMaterials()) stack.shrink(1);
            placed++;
        }
        // Join the borders once, after every panel is in place.
        for (var pos:BlockPos.betweenClosed(a,b)) {
            var now=level.getBlockState(pos);
            if (!(now.getBlock() instanceof ScreenBlock block)) continue;
            var joined=block.connect(now,level,pos);
            if (joined!=now) level.setBlock(pos.immutable(),joined,3);
        }
        if (placed>0) {
            var sound=state.getSoundType();
            level.playSound(null,b,sound.getPlaceSound(),SoundSource.BLOCKS,sound.getVolume(),sound.getPitch());
            CinemaServer.screenChanged(level,a);
        }
        var text=missing>0?Component.translatable("gui.pixelpc.cinema.missing",placed,missing):blocked>0
            ?Component.translatable("gui.pixelpc.cinema.blocked",placed,blocked):Component.translatable("gui.pixelpc.cinema.filled",w,h);
        user.sendSystemMessage(text.withStyle(missing+blocked>0?ChatFormatting.YELLOW:ChatFormatting.GREEN),true);
    }

    // Mods that protect land see a click on every place that gets a panel.
    private static boolean allowed(ServerPlayer user,Level level,BlockPos pos,Direction facing) {
        var hit=new BlockHitResult(pos.getCenter(),facing,pos,false);
        return UseBlockCallback.EVENT.invoker().interact(user,level,InteractionHand.MAIN_HAND,hit)==InteractionResult.PASS;
    }
    private ItemStack next(ServerPlayer user) {
        var inventory=user.getInventory();
        for (int i=0;i<inventory.getContainerSize();i++) if (inventory.getItem(i).is(this)) return inventory.getItem(i);
        return null;
    }

    @Override public void appendHoverText(ItemStack stack,TooltipContext context,TooltipDisplay display,Consumer<Component> lines,TooltipFlag flag) {
        lines.accept(Component.translatable("gui.pixelpc.cinema.screenHint").withStyle(ChatFormatting.GRAY));
        lines.accept(Component.translatable("gui.pixelpc.cinema.screenHint2").withStyle(ChatFormatting.GRAY));
    }
}
