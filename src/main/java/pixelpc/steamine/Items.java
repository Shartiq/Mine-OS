package pixelpc.steamine;

// Steamine profile items: avatar frames and profile backgrounds. Pure data, used by the
// server (ownership, shop, market) and the client (drawing). Keys are translation keys.
public final class Items {
    private Items() {}

    public enum Kind { FRAME, BACKGROUND }

    public record Item(String id,Kind kind,int index,String key,int cost) {
        // Free starter items cannot be sold.
        public boolean tradable() { return cost>0; }
    }

    public static final int FRAMES=5, BACKGROUNDS=6, CUSTOM_BACKGROUND=5, AVATARS=6, THEMES=4;

    private static final String[] FRAME_KEYS={"frameNone","frameNeon","frameFire","frameEmerald","frameGold"};
    private static final int[] FRAME_COSTS={0,0,300,300,600};
    private static final String[] BACKGROUND_KEYS={"bgDefault","bgShaft","bgSpace","bgSunset","bgRetro","bgCustom"};
    private static final int[] BACKGROUND_COSTS={0,0,400,400,500,0};

    public static Item frame(int index) {
        return new Item("frame"+index,Kind.FRAME,index,FRAME_KEYS[index],FRAME_COSTS[index]);
    }

    public static Item background(int index) {
        return new Item("bg"+index,Kind.BACKGROUND,index,BACKGROUND_KEYS[index],BACKGROUND_COSTS[index]);
    }

    // Paid items, in shop order.
    public static final Item[] SHOP={frame(2),frame(3),frame(4),background(2),background(3),background(4)};

    public static Item item(String id) {
        for (int i=0;i<FRAMES;i++) if (frame(i).id().equals(id)) return frame(i);
        for (int i=0;i<BACKGROUNDS;i++) if (background(i).id().equals(id)) return background(i);
        return null;
    }
}
