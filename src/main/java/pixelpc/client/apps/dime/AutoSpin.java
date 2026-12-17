package pixelpc.client.apps.dime;

/** One finite series of individual, revision-checked slot requests. */
final class AutoSpin {
    static final int[] SERIES={10,25,50};
    boolean choosing;
    private int count,completed,pause;
    private long amount,expected=-1;
    boolean running() { return count>0; }
    String progress() { return completed+"/"+count; }
    void stop() {
        choosing=false;
        count=completed=pause=0;
        expected=-1;
    }
    void start(int option,long stake) {
        stop();
        if (option<0 || option>=SERIES.length || stake<=0) return;
        count=SERIES[option];
        amount=stake;
    }
    void receive(String status,long revision,long stake) {
        if (!running()) return;
        if (expected<0 || !status.equals("spun") || revision!=expected || stake!=amount) {
            stop();
            return;
        }
        expected=-1;
        completed++;
        pause=15;
    }
    boolean next(boolean visible,boolean busy,long revision,long stake,long balance) {
        if (!visible || revision<0) stop();
        if (!running() || busy || expected>=0) return false;
        if (completed==count || stake!=amount || balance<amount) { stop(); return false; }
        if (pause>0) { pause--; return false; }
        expected=revision+1;
        return true;
    }
}
