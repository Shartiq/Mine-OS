package pixelpc;

// Numeric wire values keep localization on the viewer's client.
public record TvBulletin(int channel,int status,int first,int second) {
    public static final int CLEAR=0,RAIN=1,SNOW=2,STORM=3,DRY=4,UNAVAILABLE=5;
    public static TvBulletin weather(int precipitation,boolean wet,boolean thunder,boolean cycle,
                                     int clearTicks,int rainTicks) {
        if (precipitation==UNAVAILABLE || precipitation==DRY)
            return new TvBulletin(4,precipitation,precipitation,-1);
        int now=wet?(thunder?STORM:precipitation):CLEAR;
        if (!cycle) return new TvBulletin(4,now,now,-1);
        if (clearTicks>0) return new TvBulletin(4,CLEAR,CLEAR,clearTicks);
        return new TvBulletin(4,now,wet?CLEAR:precipitation,rainTicks>0?rainTicks:-1);
    }
    public String encode() { return channel+" "+status+" "+first+" "+second; }
    public static TvBulletin parse(String text) {
        String[] parts=text.split(" ",5);
        if (parts.length!=4) return null;
        try {
            var b=new TvBulletin(Integer.parseInt(parts[0]),Integer.parseInt(parts[1]),
                Integer.parseInt(parts[2]),Integer.parseInt(parts[3]));
            if (b.status<0 || b.first<0) return null;
            return switch (b.channel) {
                case 3 -> b.status<=2 && b.second>=0?b:null;
                case 4 -> b.status<=UNAVAILABLE && b.first<=UNAVAILABLE && b.second>=-1?b:null;
                default -> null;
            };
        } catch (NumberFormatException ignored) { return null; }
    }
}
