package pixelpc;

import java.util.function.Predicate;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

public final class TvConsole {
    static BlockPos nearest(BlockPos origin,Predicate<BlockPos> matches) {
        BlockPos result=null;
        double best=10;
        for (var candidate:BlockPos.betweenClosed(origin.offset(-3,-3,-3),origin.offset(3,3,3))) {
            double distance=origin.distSqr(candidate);
            if (distance>0 && distance<best && matches.test(candidate)) {
                best=distance;
                result=candidate.immutable();
            }
        }
        return result;
    }

    public static boolean connected(Level level,BlockPos tv,BlockPos console) {
        return tv.distSqr(console)<=9 && level.hasChunkAt(tv) && level.hasChunkAt(console)
            && TelevisionBlock.isOn(level.getBlockState(tv))
            && level.getBlockState(console).getBlock() instanceof AccessoryBlock.Console;
    }

    static void open(ServerPlayer player,BlockPos origin,boolean remote) {
        var level=player.level();
        if (!player.isAlive() || player.isSpectator() || !ServerPlayNetworking.canSend(player,Control.TYPE)) return;
        if (remote?!TvRemote.aimed(player,origin):!player.isWithinBlockInteractionRange(origin,1.0)) return;
        var other=nearest(origin,p->level.hasChunkAt(p) && (remote
            ?level.getBlockState(p).getBlock() instanceof AccessoryBlock.Console
            :TelevisionBlock.isOn(level.getBlockState(p))));
        if (other==null) {
            player.sendSystemMessage(Component.translatable(remote?"gui.pixelpc.arcade.noConsole":"gui.pixelpc.arcade.noTv"),true);
            return;
        }
        BlockPos tv=remote?origin:other, console=remote?other:origin;
        if (connected(level,tv,console)) ServerPlayNetworking.send(player,
            new Control("tvGames",Long.toString(tv.asLong()),Long.toString(console.asLong())));
    }
}
