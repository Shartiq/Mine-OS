package pixelpc.client.apps.snake;

import java.util.ArrayDeque;
import java.util.Random;

// Ore Snake rules, independent of drawing. The snake moves one cell every "delay" ticks,
// eats ores for points, grows and speeds up. Hitting a wall or itself ends the run.
public final class SnakeGame {
    public static final int COLS=18, ROWS=13;
    // Ore kinds: points and spawn weight.
    public static final int[] POINTS={1,2,3,5}, WEIGHT={50,30,15,5};

    public enum State { READY, RUNNING, OVER }

    private final Random random;
    final ArrayDeque<int[]> body=new ArrayDeque<>();
    int dx=1, dy=0, nextDx=1, nextDy=0;
    int foodX, foodY, foodKind;
    int score, eaten, wait;
    State state=State.READY;

    public SnakeGame(long seed) { random=new Random(seed); reset(); }

    public void reset() {
        body.clear();
        // Tail first, head last.
        for (int i=0;i<3;i++) body.addLast(new int[]{3+i,ROWS/2});
        dx=nextDx=1;
        dy=nextDy=0;
        score=eaten=0;
        wait=delay();
        state=State.READY;
        spawn();
    }

    public void start() { if (state!=State.RUNNING) { if (state==State.OVER) reset(); state=State.RUNNING; } }

    // Ticks between moves: starts at 6, one faster every 4 ores, never below 2.
    public int delay() { return Math.max(2,6-eaten/4); }

    public void turn(int x,int y) {
        if (state==State.READY) start();
        if (x==-dx && y==-dy) return; // no reversing into the neck
        nextDx=x;
        nextDy=y;
    }

    public boolean occupied(int x,int y) {
        for (int[] c:body) if (c[0]==x && c[1]==y) return true;
        return false;
    }

    private void spawn() {
        if (body.size()>=COLS*ROWS) return;
        do { foodX=random.nextInt(COLS); foodY=random.nextInt(ROWS); } while (occupied(foodX,foodY));
        int roll=random.nextInt(100), sum=0;
        foodKind=0;
        for (int i=0;i<WEIGHT.length;i++) { sum+=WEIGHT[i]; if (roll<sum) { foodKind=i; break; } }
    }

    // Returns true when the snake moved this tick.
    public boolean tick() {
        if (state!=State.RUNNING || --wait>0) return false;
        wait=delay();
        dx=nextDx;
        dy=nextDy;
        int[] head=body.peekLast();
        int x=head[0]+dx, y=head[1]+dy;
        boolean eat=x==foodX && y==foodY;
        // The tail moves away first, so the head may enter the cell it leaves.
        int[] tail=eat?null:body.pollFirst();
        if (x<0 || y<0 || x>=COLS || y>=ROWS || occupied(x,y)) {
            if (tail!=null) body.addFirst(tail);
            state=State.OVER;
            return true;
        }
        body.addLast(new int[]{x,y});
        if (eat) {
            score+=POINTS[foodKind];
            eaten++;
            spawn();
        }
        return true;
    }

    public int foodX() { return foodX; }
    public int foodY() { return foodY; }
    public int foodKind() { return foodKind; }
    public int score() { return score; }
    public int length() { return body.size(); }
    public State state() { return state; }
    public int[] head() { return body.peekLast(); }
}
