package pixelpc.client;

/** Local to one Minecord session. Deafen never overwrites the mute preference. */
public final class CallControls {
    private boolean muted, deaf;
    public boolean muted() { return muted; }
    public boolean deaf() { return deaf; }
    public boolean blocked() { return muted || deaf; }
    public void mute() { if (!deaf) muted=!muted; }
    public void deafen() { deaf=!deaf; }
}
