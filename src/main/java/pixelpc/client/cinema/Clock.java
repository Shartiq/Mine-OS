package pixelpc.client.cinema;

// Wall clock in milliseconds that never jumps while the game runs.
final class Clock {
    private static final long base=System.currentTimeMillis()-System.nanoTime()/1_000_000;
    private Clock() {}
    static long now() { return base+System.nanoTime()/1_000_000; }
}
