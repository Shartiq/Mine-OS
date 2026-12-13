package pixelpc.client.apps.mine;

// Local profile totals, shared by all desktops using this Minecraft installation.
public record MineStats(long strikes,long mined,long upgrades,int descents) {
    public enum Medal {
        FIRST("first",1), RHYTHM("rhythm",100), ENGINEER("engineer",10),
        GOLD("gold",10000), DEPTH("depth",1), EXPERT("expert",12);

        public final String key;
        public final int target;
        Medal(String key,int target) { this.key=key; this.target=target; }
    }

    public long progress(Medal medal) {
        return switch (medal) {
            case FIRST, RHYTHM -> strikes;
            case ENGINEER -> upgrades;
            case GOLD -> mined;
            case DEPTH, EXPERT -> descents;
        };
    }

    public boolean earned(Medal medal) { return progress(medal)>=medal.target; }
}
