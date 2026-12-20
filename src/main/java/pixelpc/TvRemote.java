package pixelpc;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

public final class TvRemote extends Item {
    TvRemote(Properties properties) { super(properties); }

    private static BlockPos target(Player player) {
        if (!player.isAlive() || player.isSpectator() || player.isRemoved()
                || !(player.getMainHandItem().getItem() instanceof TvRemote
                || player.getOffhandItem().getItem() instanceof TvRemote)) return null;
        if (player.pick(12,1,false) instanceof BlockHitResult hit && hit.getType()==HitResult.Type.BLOCK
                && player.level().getBlockState(hit.getBlockPos()).getBlock() instanceof TelevisionBlock)
            return hit.getBlockPos();
        return null;
    }
    public static boolean aimed(Player player,BlockPos pos) { return pos.equals(target(player)); }

    @Override public InteractionResult use(Level level,Player player,InteractionHand hand) {
        if (player instanceof ServerPlayer p && ServerPlayNetworking.canSend(p,Control.TYPE)) {
            var pos=target(p);
            if (pos==null) p.sendSystemMessage(Component.translatable("gui.pixelpc.remoteAim"),true);
            else ServerPlayNetworking.send(p,new Control("tvPanel",Long.toString(pos.asLong()),""));
        }
        return InteractionResult.SUCCESS;
    }

    @Override public InteractionResult useOn(UseOnContext ctx) {
        if (ctx.getPlayer()==null) return InteractionResult.PASS;
        return use(ctx.getLevel(),ctx.getPlayer(),ctx.getHand());
    }

    static void command(ServerPlayer player,Control cmd) {
        // Never trust coordinates supplied by a client. Trace to the first block again.
        if (cmd.value().length()>7) return;
        var pos=target(player);
        if (pos==null || !Long.toString(pos.asLong()).equals(cmd.target())) return;
        var level=player.level();
        var state=level.getBlockState(pos);
        if (cmd.value().equals("games")) {
            if (TelevisionBlock.isOn(state)) TvConsole.open(player,pos,true);
        } else if (cmd.value().equals("watch")) {
            if (TelevisionBlock.isOn(state)) TelevisionBlock.watch(player,pos,state);
        } else if (player.mayBuild() && player.mayInteract(level,pos)
                && state.getBlock() instanceof TelevisionBlock tv) {
            if ((cmd.value().equals("channel") || cmd.value().equals("prev")) && LiveTv.broadcasting(level,pos)) {
                player.sendSystemMessage(Component.translatable("gui.pixelpc.tvBusy"),true);
                return;
            }
            tv.press(level,pos,state,cmd.value());
        }
    }
}
