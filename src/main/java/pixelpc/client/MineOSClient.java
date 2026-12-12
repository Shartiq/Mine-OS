package pixelpc.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import pixelpc.OpenComputer;
import pixelpc.Seat;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.renderer.entity.NoopRenderer;
import pixelpc.Minecord;
import pixelpc.Control;
import pixelpc.Voice;

public final class MineOSClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(Seat.TYPE,NoopRenderer::new);
        ClientPlayNetworking.registerGlobalReceiver(Minecord.Message.TYPE, (line, context) -> {
            if (context.client().screen instanceof DesktopScreen desktop) desktop.apps.panel.receive(line);
        });
        ClientPlayNetworking.registerGlobalReceiver(Control.TYPE, (packet, context) -> {
            if (context.client().screen instanceof DesktopScreen desktop) desktop.apps.panel.receive(packet);
        });
        ClientPlayNetworking.registerGlobalReceiver(Voice.TYPE, (packet, context) -> {
            if (context.client().screen instanceof DesktopScreen desktop) desktop.apps.panel.receive(packet);
        });
        ClientPlayNetworking.registerGlobalReceiver(OpenComputer.TYPE, (packet, context) ->
            context.client().setScreen(new DesktopScreen(packet.pos(), packet.coldBoot())));
    }
}
