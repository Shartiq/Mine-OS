package pixelpc.cinema;

import net.minecraft.world.phys.Vec3;

// Role of a speaker. The order is stored in worlds and sent over the network.
public enum Channel {
    LEFT("left"), RIGHT("right"), CENTER("center"), SUB("sub"), SIDE_LEFT("sideLeft"), SIDE_RIGHT("sideRight"), MONO("mono");

    public final String key;
    Channel(String key) { this.key=key; }
    public Channel next() { return values()[(ordinal()+1)%values().length]; }
    public static Channel of(int id) { return id>=0 && id<values().length?values()[id]:MONO; }

    // Picks a role from the speaker model and where it stands relative to the screen.
    static Channel suggest(SpeakerBlock.Kind kind,ScreenArea screen,Vec3 speaker) {
        if (kind==SpeakerBlock.Kind.SUB) return SUB;
        if (screen==null) return MONO;
        var side=ScreenArea.right(screen.facing());
        var center=screen.center();
        double across=(speaker.x-center.x)*side.getStepX()+(speaker.z-center.z)*side.getStepZ();
        double depth=(speaker.x-center.x)*screen.facing().getStepX()+(speaker.z-center.z)*screen.facing().getStepZ();
        if (kind==SpeakerBlock.Kind.CENTER) return CENTER;
        boolean rear=kind==SpeakerBlock.Kind.SURROUND?depth>1.5:depth>Math.max(4,screen.width()*.6);
        if (rear) return across<0?SIDE_LEFT:SIDE_RIGHT;
        if (Math.abs(across)<screen.width()*.12) return CENTER;
        return across<0?LEFT:RIGHT;
    }
}
