package pixelpc.cinema;

// Rate limit in units per second with a bounded burst.
public final class TokenBucket {
    private double rate,burst,level;
    private long last;

    public TokenBucket(double rate,double burst,long now) { this.rate=rate; this.burst=burst; level=burst; last=now; }

    public void rate(double rate,double burst) { this.rate=rate; this.burst=burst; level=Math.min(level,burst); }

    private void refill(long now) {
        if (now-last<=0) return;
        level=Math.min(burst,level+(now-last)*rate/1e9);
        last=now;
    }
    // Times are System.nanoTime().
    public boolean take(double amount,long now) {
        refill(now);
        if (level<amount) return false;
        level-=amount;
        return true;
    }
    // Always spends, returns how long to wait before the balance is positive again.
    public long spend(double amount,long now) {
        refill(now);
        level-=amount;
        return level>=0?0:(long)(-level/rate*1e9);
    }
}
