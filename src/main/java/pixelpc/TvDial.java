package pixelpc;

// Volume is stored as ten steps on the TV, independent of desktop and voice settings.
record TvDial(boolean on,boolean music,int volume) {
    TvDial press(String button) {
        if (button.equals("power")) return new TvDial(!on,music,volume);
        if (!on) return this;
        return switch (button) {
            case "channel" -> new TvDial(true,!music,volume);
            case "up" -> new TvDial(true,music,Math.min(10,volume+1));
            case "down" -> new TvDial(true,music,Math.max(0,volume-1));
            default -> this;
        };
    }
}
