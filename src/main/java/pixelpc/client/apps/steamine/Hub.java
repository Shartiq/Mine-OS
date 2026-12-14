package pixelpc.client.apps.steamine;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import pixelpc.steamine.Service;
import pixelpc.steamine.Wire;

// Transport from the Steamine client to the server service.
interface Hub {
    void send(String op,Wire.Msg msg);
    default boolean available() { return true; }

    // In-game: custom payload to the Minecraft server.
    static Hub remote() {
        return new Hub() {
            public void send(String op,Wire.Msg msg) {
                if (available()) net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(
                    new pixelpc.SteaminePacket(op,msg.encode()));
            }
            public boolean available() {
                return net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.canSend(pixelpc.SteaminePacket.TYPE);
            }
        };
    }

    // Tests and the screenshot preview: the real service in-process, replies delivered at once.
    // Apps created with the same folder share one service, like players on one server.
    Map<Path,Service> LOCAL=new HashMap<>();

    static Hub local(Path root,UUID device,BiConsumer<String,Wire.Msg> replies) {
        Service service;
        synchronized (LOCAL) { service=LOCAL.computeIfAbsent(root.toAbsolutePath(),r->new Service(r,Runnable::run,Runnable::run)); }
        UUID player=UUID.randomUUID();
        Service.Client client=new Service.Client() {
            public UUID player() { return player; }
            public UUID device() { return device; }
            // Round-trip through the text format, as over the network.
            public void send(String op,Wire.Msg msg) { replies.accept(op,Wire.Msg.decode(msg.encode())); }
        };
        return (op,msg)->service.handle(client,op,Wire.Msg.decode(msg.encode()));
    }
}
