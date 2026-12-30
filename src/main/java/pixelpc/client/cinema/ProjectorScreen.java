package pixelpc.client.cinema;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

public final class ProjectorScreen extends Screen {
    final BlockPos pos;
    ProjectorScreen(BlockPos pos) { super(Component.translatable("block.pixelpc.projector")); this.pos=pos; }
    static Component tr(String key) { return Component.translatable("gui.pixelpc.cinema."+key); }
    void notice(String key) {}
}
