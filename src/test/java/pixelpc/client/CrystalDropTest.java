package pixelpc.client;

import java.util.Arrays;
import static pixelpc.client.CrystalDrop.*;

public final class CrystalDropTest {
    public static void main(String[] args) {
        var g=new CrystalDrop(21);
        int bottom=(H-1)*W;
        int next=g.nextA;
        for (int i=0;i<10;i++) g.move(-1);
        assert g.x==0;
        g.rotate();
        g.rotate();
        assert g.angle==2 && g.x==1;
        int a=g.a,b=g.b;
        g.fall(true);
        assert g.board[bottom]==b && g.board[bottom+1]==a && g.a==next;
        for (int i=0;i<g.delay();i++) g.tick();
        assert g.y==1;

        Arrays.fill(g.board,0);
        // Three on the left connect to the fourth after the vertical group clears.
        Arrays.fill(g.board,bottom,bottom+3,2);
        for (int i=0;i<4;i++) g.board[bottom+3-i*W]=1;
        g.board[bottom+3-4*W]=2;
        g.resolve();
        assert g.chain==2 && g.score==120 && Arrays.stream(g.board).sum()==0;

        // Opposite edges of adjacent rows are not neighbors.
        g.board[bottom]=g.board[bottom+1]=g.board[bottom-1]=g.board[bottom+W-1]=3;
        g.resolve();
        assert g.chain==0 && g.score==120;
        Arrays.fill(g.board,0);
        for (int i=0;i<4;i++) {
            g.board[bottom+i]=1;
            g.board[bottom+i+4]=2;
        }
        g.resolve();
        assert g.chain==1 && g.score==200;
        for (int i=0;i<H;i++) g.board[i*W+3]=1+i%3;
        g.x=0;
        g.y=0;
        g.angle=0;
        g.fall(true);
        assert g.over;
        int[] frozen=g.board.clone();
        g.tick();
        g.fall(true);
        assert Arrays.equals(frozen,g.board);
        System.out.println("Crystal Drop: rotation, gravity, groups, combos, score and game over passed");
    }
}
