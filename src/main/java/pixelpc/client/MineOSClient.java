package pixelpc.client;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import pixelpc.OpenComputer;
import pixelpc.Minecord;

public final class MineOSClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(Minecord.Message.TYPE, (line, context) -> {
            if (context.client().screen instanceof DesktopScreen desktop) desktop.apps.receive(line);
        });
        ClientPlayNetworking.registerGlobalReceiver(OpenComputer.TYPE, (packet, context) ->
            context.client().setScreen(new DesktopScreen(packet.pos(), packet.coldBoot())));
    }
}
