package pixelpc.client;

import java.util.Random;

// Two crystals fall together. Once grounded, each settles independently.
final class CrystalDrop {
    static final int W=8,H=14;
    private static final int[] DX={1,0,-1,0}, DY={0,1,0,-1};
    private final Random rng;
    final int[] board=new int[W*H];
    int x,y,angle,a,b,nextA,nextB,score,chain,wait;
    boolean over;

    CrystalDrop(long seed) {
        rng=new Random(seed);
        nextA=gem();
        nextB=gem();
        spawn();
    }
    private int gem() { return 1+rng.nextInt(4); }
    int delay() { return Math.max(3,14-score/300); }
    private void spawn() {
        x=W/2-1;
        y=angle=0;
        a=nextA;
        b=nextB;
        nextA=gem();
        nextB=gem();
        wait=delay();
        over=!fits(x,y,angle);
    }
    private boolean free(int col,int row) {
        return col>=0 && col<W && row>=0 && row<H && board[row*W+col]==0;
    }
    private boolean fits(int col,int row,int direction) {
        return free(col,row) && free(col+DX[direction],row+DY[direction]);
    }
    int cell(int col,int row) {
        if (!over && col==x && row==y) return a;
        if (!over && col==x+DX[angle] && row==y+DY[angle]) return b;
        return board[row*W+col];
    }
    void move(int step) {
        if (!over && fits(x+step,y,angle)) x+=step;
    }
    void rotate() {
        if (over) return;
        int next=(angle+1)%4;
        for (int shift:new int[]{0,-1,1}) if (fits(x+shift,y,next)) {
            x+=shift;
            angle=next;
            return;
        }
    }
    void tick() { if (!over && --wait<=0) fall(false); }
    void fall(boolean instant) {
        if (over) return;
        wait=delay();
        while (fits(x,y+1,angle)) {
            y++;
            if (!instant) return;
        }
        board[y*W+x]=a;
        board[(y+DY[angle])*W+x+DX[angle]]=b;
        resolve();
        spawn();
    }

    private void settle() {
        for (int col=0;col<W;col++) {
            int target=H-1;
            for (int row=H-1;row>=0;row--) {
                int gem=board[row*W+col];
                if (gem!=0) board[target--*W+col]=gem;
            }
            while (target>=0) board[target--*W+col]=0;
        }
    }

    // Resolve every matching group in the same round before applying gravity again.
    void resolve() {
        chain=0;
        int[] queue=new int[board.length];
        while (true) {
            settle();
            boolean[] seen=new boolean[board.length];
            int cleared=0;
            for (int start=0;start<board.length;start++) {
                int color=board[start];
                if (color==0 || seen[start]) continue;
                seen[start]=true;
                queue[0]=start;
                int size=1;
                for (int i=0;i<size;i++) {
                    int cell=queue[i];
                    for (int dir=0;dir<4;dir++) {
                        int col=cell%W+DX[dir],row=cell/W+DY[dir];
                        if (col<0 || col>=W || row<0 || row>=H) continue;
                        int index=row*W+col;
                        if (!seen[index] && board[index]==color) {
                            queue[size++]=index;
                            seen[index]=true;
                        }
                    }
                }
                if (size<4) continue;
                for (int i=0;i<size;i++) board[queue[i]]=0;
                cleared+=size;
            }
            if (cleared==0) return;
            chain++;
            score+=10*cleared*chain;
        }
    }
}
