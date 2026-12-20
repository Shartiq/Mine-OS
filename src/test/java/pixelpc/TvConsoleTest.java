package pixelpc;

import net.minecraft.core.BlockPos;

public final class TvConsoleTest {
    public static void main(String[] args) {
        var origin=new BlockPos(-16,80,31);
        for (int x=-4;x<=4;x++) for (int y=-4;y<=4;y++) for (int z=-4;z<=4;z++) {
            var other=origin.offset(x,y,z);
            var actual=TvConsole.nearest(origin,other::equals);
            boolean valid=origin.distSqr(other)<=9 && !origin.equals(other);
            assert valid?other.equals(actual):actual==null;
        }
        var near=origin.offset(1,1,1);
        var far=origin.offset(-3,0,0);
        assert near.equals(TvConsole.nearest(origin,p->p.equals(near) || p.equals(far)));
        assert TvConsole.nearest(origin,p->false)==null;
        System.out.println("TV pairing: 729 positions, multiple candidates and missing TV passed");
    }
}
