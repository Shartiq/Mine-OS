package pixelpc;

// Volume is stored as ten steps on the TV, independent of desktop and voice settings.
record TvDial(boolean on,int channel,int volume) {
    TvDial press(String button) {
        if (button.equals("power")) return new TvDial(!on,channel,volume);
        if (!on) return this;
        return switch (button) {
            case "channel" -> new TvDial(true,channel%5+1,volume);
            case "prev" -> new TvDial(true,channel==1?5:channel-1,volume);
            case "up" -> new TvDial(true,channel,Math.min(10,volume+1));
            case "down" -> new TvDial(true,channel,Math.max(0,volume-1));
            default -> this;
        };
    }
}
