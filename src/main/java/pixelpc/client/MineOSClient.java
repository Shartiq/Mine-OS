package pixelpc.client;

import pixelpc.client.apps.minecord.TvScreen;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import pixelpc.OpenComputer;
import pixelpc.Seat;
import pixelpc.client.apps.minetify.Minetify;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.renderer.entity.NoopRenderer;
import pixelpc.Minecord;
import pixelpc.Control;
import pixelpc.Voice;

public final class MineOSClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        StudioMeshes.register();
        AssemblyRenderer.register();
        pixelpc.client.cinema.CinemaClient.register();
        ClientPlayNetworking.registerGlobalReceiver(pixelpc.Assembly.View.TYPE,(packet,ctx)->{
            if ("open".equals(packet.status())) ctx.client().setScreen(new AssemblyScreen(packet));
            else if (ctx.client().screen instanceof AssemblyScreen screen) screen.receive(packet);
        });
        DesktopAudio.set(new DesktopPreferences(net.fabricmc.loader.api.FabricLoader.getInstance()
            .getConfigDir().resolve("mine-os-desktop.properties")).output());
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(Minetify.INSTANCE::tick);
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(PhoneAlarm::tick);
        var power=new PowerSounds();
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(power::tick);
        // Background screenshot tour, only with -Dpixelpc.preview=<folder>.
        if (pixelpc.client.apps.steamine.Preview.enabled())
            net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(mc->{
                if (mc.getOverlay()!=null || mc.screen==null) return;
                if (Boolean.getBoolean("pixelpc.assembly")) {
                    if (!(mc.screen instanceof AssemblyPreview)) mc.setScreen(AssemblyPreview.create());
                } else if (!(mc.screen instanceof pixelpc.client.apps.steamine.Preview))
                    mc.setScreen(new pixelpc.client.apps.steamine.Preview());
            });
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register(
            (handler,mc)->{
                power.clear();
                VoiceAudio.disconnect();
                Minetify.INSTANCE.disconnect();
            });
        EntityRendererRegistry.register(Seat.TYPE,NoopRenderer::new);
        net.fabricmc.fabric.api.client.rendering.v1.BlockEntityRendererRegistry.register(
            pixelpc.TvDisplay.type,context->new TvGlowRenderer());
        ClientPlayNetworking.registerGlobalReceiver(Minecord.Message.TYPE, (line, context) -> {
            if (context.client().screen instanceof DesktopScreen desktop) desktop.receive(line);
        });
        ClientPlayNetworking.registerGlobalReceiver(pixelpc.TrackPacket.TYPE,
            (packet,context)->Minetify.INSTANCE.releasePacket(packet));
        ClientPlayNetworking.registerGlobalReceiver(pixelpc.MusicFrame.TYPE,
            (packet,context)->Minetify.INSTANCE.receive(context.client(),packet));
        ClientPlayNetworking.registerGlobalReceiver(pixelpc.DiskPacket.TYPE,(packet,context)->{
            if (context.client().screen instanceof DesktopScreen desktop) desktop.receive(packet);
        });
        ClientPlayNetworking.registerGlobalReceiver(Control.TYPE, (packet, context) -> {
            if (packet.action().equals("tvGlow")) {
                TvGlowRenderer.receive(context.client(),packet);
                return;
            }
            if (packet.action().equals("phoneOpen")) {
                DesktopScreen.openPhone(context.client(),packet);
                return;
            }
            if (packet.action().equals("tvGames")) {
                ConsoleScreen.open(context.client(),packet);
                return;
            }
            if (packet.action().equals("tvReport")) {
                if (context.client().screen instanceof TvRemoteScreen tv) tv.receive(packet);
                return;
            }
            if (packet.action().equals("tvPanel") || packet.action().equals("tvMusic")) {
                TvRemoteScreen.open(context.client(),packet);
                return;
            }
            if (packet.action().equals("tvOpen") || packet.action().equals("tvIdle")) { TvScreen.open(context.client(),packet); return; }
            if (packet.action().equals("tvEnd")) {
                if (context.client().screen instanceof TvScreen tv) tv.end(packet.target());
                return;
            }
            if (packet.action().equals("power")) {
                power.receive(context.client(),packet);
                return;
            }
            if (packet.action().equals("atmOpen")) {
                try {
                    context.client().setScreen(new AtmScreen(java.util.UUID.fromString(packet.target()),
                        net.minecraft.core.BlockPos.of(Long.parseLong(packet.value()))));
                } catch (IllegalArgumentException ignored) {}
                return;
            }
            if (context.client().screen instanceof AtmScreen atm) atm.receive(packet);
            if (packet.action().equals("speakers")) {
                Minetify.INSTANCE.output(packet.target());
            }
            if (context.client().screen instanceof DesktopScreen desktop) desktop.receive(packet);
        });
        ClientPlayNetworking.registerGlobalReceiver(pixelpc.VideoFrame.TYPE, (packet, context) -> {
            if (packet.channel().equals("!tv")) {
                if (context.client().screen instanceof TvScreen tv) tv.receive(packet);
                return;
            }
            if (context.client().screen instanceof DesktopScreen desktop) desktop.receive(packet);
        });
        ClientPlayNetworking.registerGlobalReceiver(pixelpc.SteaminePacket.TYPE, (packet, context) -> {
            if (context.client().screen instanceof DesktopScreen desktop) desktop.receive(packet);
        });
        ClientPlayNetworking.registerGlobalReceiver(Voice.TYPE, (packet, context) -> {
            if (context.client().screen instanceof DesktopScreen desktop) desktop.receive(packet);
        });
        ClientPlayNetworking.registerGlobalReceiver(OpenComputer.TYPE, (packet, context) ->
            context.client().setScreen(new DesktopScreen(packet.pos(),packet.coldBoot(),packet.device(),packet.session(),pixelpc.PcSpecs.unpack(packet.hardware()))));
    }
}
