package pixelpc.client.apps.mine;

import java.util.ArrayDeque;
import java.util.EnumSet;
import pixelpc.client.apps.mine.MineStats.Medal;

final class MedalNotices {
    static final int DURATION=60;
    private static final Medal[] ALL=Medal.values();
    private final EnumSet<Medal> known=EnumSet.noneOf(Medal.class);
    private final ArrayDeque<Medal> queue=new ArrayDeque<>();
    private int remaining;

    MedalNotices(MineStats saved) {
        for (Medal medal:ALL) if (saved.earned(medal)) known.add(medal);
    }

    boolean update(MineStats stats) {
        boolean changed=false;
        for (Medal medal:ALL) {
            if (stats.earned(medal) && known.add(medal)) {
                if (queue.isEmpty()) remaining=DURATION;
                queue.addLast(medal);
                changed=true;
            }
        }
        return changed;
    }

    void tick(boolean visible) {
        if (visible && !queue.isEmpty() && --remaining==0) {
            queue.removeFirst();
            remaining=queue.isEmpty()?0:DURATION;
        }
    }

    Medal current() { return queue.peekFirst(); }
    int remaining() { return remaining; }
}
