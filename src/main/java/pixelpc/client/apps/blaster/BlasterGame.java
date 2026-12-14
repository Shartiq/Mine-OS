package pixelpc.client.apps.blaster;

import java.util.ArrayDeque;
import java.util.Random;

// Blaster rules: a 9 x 9 field with 10 TNT blocks. The first opened cell and its
// neighbours are always safe. Empty cells open their neighbours automatically.
public final class BlasterGame {
    public static final int SIZE=9, TNT=10;

    public enum State { READY, RUNNING, WON, LOST }

    private final Random random;
    final boolean[][] tnt=new boolean[SIZE][SIZE], open=new boolean[SIZE][SIZE], flag=new boolean[SIZE][SIZE];
    State state=State.READY;
    int ticks, hitX=-1, hitY=-1;

    public BlasterGame(long seed) { random=new Random(seed); }

    public void reset() {
        for (int y=0;y<SIZE;y++) for (int x=0;x<SIZE;x++) tnt[y][x]=open[y][x]=flag[y][x]=false;
        state=State.READY;
        ticks=0;
        hitX=hitY=-1;
    }

    // Places TNT away from the first click.
    void place(int sx,int sy) {
        int placed=0;
        while (placed<TNT) {
            int x=random.nextInt(SIZE), y=random.nextInt(SIZE);
            if (tnt[y][x] || (Math.abs(x-sx)<=1 && Math.abs(y-sy)<=1)) continue;
            tnt[y][x]=true;
            placed++;
        }
    }

    public int around(int x,int y) {
        int n=0;
        for (int dy=-1;dy<=1;dy++) for (int dx=-1;dx<=1;dx++) {
            int ax=x+dx, ay=y+dy;
            if ((dx!=0 || dy!=0) && inside(ax,ay) && tnt[ay][ax]) n++;
        }
        return n;
    }

    static boolean inside(int x,int y) { return x>=0 && y>=0 && x<SIZE && y<SIZE; }

    public void reveal(int x,int y) {
        if (!inside(x,y) || state==State.WON || state==State.LOST || flag[y][x] || open[y][x]) return;
        if (state==State.READY) { place(x,y); state=State.RUNNING; }
        if (tnt[y][x]) {
            open[y][x]=true;
            hitX=x;
            hitY=y;
            state=State.LOST;
            return;
        }
        var queue=new ArrayDeque<int[]>();
        queue.add(new int[]{x,y});
        while (!queue.isEmpty()) {
            int[] c=queue.poll();
            if (open[c[1]][c[0]] || flag[c[1]][c[0]]) continue;
            open[c[1]][c[0]]=true;
            if (around(c[0],c[1])==0)
                for (int dy=-1;dy<=1;dy++) for (int dx=-1;dx<=1;dx++) {
                    int ax=c[0]+dx, ay=c[1]+dy;
                    if (inside(ax,ay) && !open[ay][ax] && !tnt[ay][ax]) queue.add(new int[]{ax,ay});
                }
        }
        int closed=0;
        for (int yy=0;yy<SIZE;yy++) for (int xx=0;xx<SIZE;xx++) if (!open[yy][xx]) closed++;
        if (closed==TNT) state=State.WON;
    }

    public void toggleFlag(int x,int y) {
        if (!inside(x,y) || open[y][x] || state==State.WON || state==State.LOST) return;
        flag[y][x]=!flag[y][x];
    }

    public void tick() { if (state==State.RUNNING) ticks++; }

    public int flagsLeft() {
        int n=TNT;
        for (int y=0;y<SIZE;y++) for (int x=0;x<SIZE;x++) if (flag[y][x]) n--;
        return n;
    }

    public State state() { return state; }
    public int seconds() { return ticks/20; }
    public boolean isOpen(int x,int y) { return open[y][x]; }
    public boolean isFlag(int x,int y) { return flag[y][x]; }
    public boolean isTnt(int x,int y) { return tnt[y][x]; }
}
