package pixelpc;

import net.fabricmc.api.ModInitializer;

public final class SeatTest implements ModInitializer {
    @Override
    public void onInitialize() {
        // Entity.startRiding checks this on the server even when forced.
        if (!Seat.TYPE.canSerialize()) throw new AssertionError("Minecraft rejects non-serializable mounts");
        System.out.println("Chair seat passes the server mount eligibility check");
    }
}
