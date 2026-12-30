package pixelpc.cinema;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

// A rectangle of screen panels. The corner is the bottom left panel as seen by the audience,
// u grows to the viewer's right and v grows upwards. The picture is always one surface.
public record ScreenArea(BlockPos corner,Direction facing,int width,int height) {
    public static final int MAX_WIDTH=64, MAX_HEIGHT=36, MAX_CELLS=4096;
    // Distance from the block edge behind the panel to its visible cloth.
    public static final double DEPTH=1.0/16;

    public static Direction right(Direction facing) { return facing.getCounterClockWise(); }

    public BlockPos cell(int u,int v) { return corner.relative(right(facing),u).above(v); }

    public boolean contains(BlockPos pos) {
        if (pos.get(facing.getAxis())!=corner.get(facing.getAxis())) return false;
        var side=right(facing);
        int u=(pos.getX()-corner.getX())*side.getStepX()+(pos.getZ()-corner.getZ())*side.getStepZ();
        int v=pos.getY()-corner.getY();
        return u>=0 && u<width && v>=0 && v<height;
    }

    // A point on the cloth, with u and v in blocks from the bottom left corner.
    public Vec3 point(double u,double v) {
        var side=right(facing);
        int dx=side.getStepX(), dz=side.getStepZ();
        double x=corner.getX()+(dx<0?1:0)+dx*u, z=corner.getZ()+(dz<0?1:0)+dz*u;
        // The panel hangs on the side of its block that is away from the audience.
        if (facing.getStepX()!=0) x=corner.getX()+(facing.getStepX()>0?DEPTH:1-DEPTH);
        else z=corner.getZ()+(facing.getStepZ()>0?DEPTH:1-DEPTH);
        return new Vec3(x,corner.getY()+v,z);
    }

    public Vec3 center() { return point(width*.5,height*.5); }

    public AABB bounds() { return new AABB(point(0,0),point(width,height)).inflate(.1); }

    // True when a point is on the audience side.
    public boolean inFront(Vec3 p) {
        var c=center();
        return (p.x-c.x)*facing.getStepX()+(p.z-c.z)*facing.getStepZ()>.02;
    }

    // Collects the panels connected to one of them and returns the largest full rectangle.
    static ScreenArea find(BlockPos start,Direction facing,Predicate<BlockPos> panel) {
        if (!panel.test(start)) return null;
        var side=right(facing);
        var seen=new HashSet<BlockPos>();
        var queue=new ArrayDeque<BlockPos>();
        seen.add(start.immutable());
        queue.add(start.immutable());
        while (!queue.isEmpty() && seen.size()<MAX_CELLS) {
            var pos=queue.poll();
            for (var dir:new Direction[]{side,side.getOpposite(),Direction.UP,Direction.DOWN}) {
                var next=pos.relative(dir);
                if (!seen.contains(next) && panel.test(next)) { seen.add(next); queue.add(next); }
            }
        }
        return largest(seen,facing);
    }

    static ScreenArea largest(Set<BlockPos> cells,Direction facing) {
        var side=right(facing);
        int dx=side.getStepX(),dz=side.getStepZ();
        int minU=Integer.MAX_VALUE,maxU=Integer.MIN_VALUE,minV=minU,maxV=maxU;
        BlockPos any=null;
        for (var p:cells) {
            int u=p.getX()*dx+p.getZ()*dz;
            minU=Math.min(minU,u); maxU=Math.max(maxU,u);
            minV=Math.min(minV,p.getY()); maxV=Math.max(maxV,p.getY());
            any=p;
        }
        if (any==null) return null;
        int w=maxU-minU+1,h=maxV-minV+1;
        var grid=new boolean[h][w];
        for (var p:cells) grid[p.getY()-minV][p.getX()*dx+p.getZ()*dz-minU]=true;
        int[] best=rectangle(grid);
        if (best==null) return null;
        int u=best[0]+minU;
        // Undo the projection onto the horizontal axis of the screen.
        var corner=new BlockPos(dx!=0?u*dx:any.getX(),best[1]+minV,dz!=0?u*dz:any.getZ());
        return new ScreenArea(corner,facing,best[2],best[3]);
    }

    // Largest filled rectangle in a grid as {u,v,width,height}, limited to the supported size.
    static int[] rectangle(boolean[][] grid) {
        int h=grid.length,w=h==0?0:grid[0].length,area=0;
        int[] best=null,run=new int[w];
        for (int v=0;v<h;v++) {
            for (int u=0;u<w;u++) run[u]=grid[v][u]?Math.min(run[u]+1,MAX_HEIGHT):0;
            for (int u=0;u<w;u++) {
                int height=run[u];
                for (int left=u;left>=0 && u-left<MAX_WIDTH && run[left]>0;left--) {
                    height=Math.min(height,run[left]);
                    int size=height*(u-left+1);
                    if (size>area) {
                        area=size;
                        best=new int[]{left,v-height+1,u-left+1,height};
                    }
                }
            }
        }
        return best;
    }
}
