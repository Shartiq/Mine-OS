package pixelpc.cinema;

import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

// Opens the bound projector from any seat. Shift and click binds a projector, picks its screen
// or connects a speaker.
public final class CinemaRemote extends Item {
    public CinemaRemote(Properties properties) { super(properties); }

    private static void bind(ItemStack stack,Level level,BlockPos pos) {
        var tag=new CompoundTag();
        tag.putLong("projector",pos.asLong());
        tag.putString("dimension",level.dimension().identifier().toString());
        CustomData.set(DataComponents.CUSTOM_DATA,stack,tag);
    }
    private static ProjectorEntity bound(ItemStack stack,ServerPlayer player) {
        var tag=stack.getOrDefault(DataComponents.CUSTOM_DATA,CustomData.EMPTY).copyTag();
        var level=player.level();
        if (tag.contains("projector") && tag.getStringOr("dimension","").equals(level.dimension().identifier().toString())) {
            var pos=BlockPos.of(tag.getLongOr("projector",0));
            if (level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof ProjectorEntity p) return p;
        }
        return null;
    }
    private static void say(ServerPlayer player,String key,ChatFormatting color) {
        player.sendSystemMessage(Component.translatable("gui.pixelpc.cinema."+key).withStyle(color),true);
    }

    @Override public InteractionResult use(Level level,Player player,InteractionHand hand) {
        if (!(player instanceof ServerPlayer user)) return InteractionResult.SUCCESS;
        var projector=bound(user.getItemInHand(hand),user);
        if (projector==null) projector=CinemaServer.nearest(user);
        if (projector==null) say(user,"remoteNone",ChatFormatting.RED);
        else CinemaServer.open(user,projector);
        return InteractionResult.SUCCESS;
    }

    @Override public InteractionResult useOn(UseOnContext context) {
        var player=context.getPlayer();
        if (player==null) return InteractionResult.PASS;
        if (!player.isShiftKeyDown()) return use(context.getLevel(),player,context.getHand());
        if (!(player instanceof ServerPlayer user)) return InteractionResult.SUCCESS;
        var level=user.level();
        var pos=context.getClickedPos();
        var block=level.getBlockState(pos).getBlock();
        if (level.getBlockEntity(pos) instanceof ProjectorEntity) {
            bind(context.getItemInHand(),level,pos);
            say(user,"remoteBound",ChatFormatting.GREEN);
            return InteractionResult.SUCCESS;
        }
        if (!(block instanceof ScreenBlock) && !(block instanceof SpeakerBlock)) return InteractionResult.PASS;
        var projector=bound(context.getItemInHand(),user);
        if (projector==null) projector=CinemaServer.nearest(user);
        if (projector==null) { say(user,"remoteNone",ChatFormatting.RED); return InteractionResult.SUCCESS; }
        if (!CinemaServer.mayRun(user,projector)) { say(user,"denied",ChatFormatting.RED); return InteractionResult.SUCCESS; }
        String done=block instanceof ScreenBlock?CinemaServer.linkScreen(projector,pos):CinemaServer.toggleSpeaker(projector,SpeakerBlock.base(level,pos),user);
        say(user,done,done.startsWith("far") || done.startsWith("no") || done.equals("speakerTaken")?ChatFormatting.RED:ChatFormatting.GREEN);
        return InteractionResult.SUCCESS;
    }

    @Override public void appendHoverText(ItemStack stack,TooltipContext context,TooltipDisplay display,Consumer<Component> lines,TooltipFlag flag) {
        lines.accept(Component.translatable("gui.pixelpc.cinema.remoteHint").withStyle(ChatFormatting.GRAY));
        lines.accept(Component.translatable("gui.pixelpc.cinema.remoteHint2").withStyle(ChatFormatting.GRAY));
    }
}
