package pixelpc.client.apps.blaster;

public final class BlasterGameTest {
    public static void main(String[] args) {
        var game=new BlasterGame(7);
        game.reveal(4,4);
        int tnt=0;
        for (int y=0;y<BlasterGame.SIZE;y++) for (int x=0;x<BlasterGame.SIZE;x++) if (game.isTnt(x,y)) tnt++;
        assert tnt==BlasterGame.TNT && game.state()==BlasterGame.State.RUNNING;
        // The first cell and its neighbours are safe, and an empty cell opens its area.
        for (int dy=-1;dy<=1;dy++) for (int dx=-1;dx<=1;dx++) assert !game.isTnt(4+dx,4+dy);
        assert game.isOpen(4,4);
        // Flags block opening and count down.
        int cx=-1, cy=-1;
        for (int y=0;y<BlasterGame.SIZE && cx<0;y++) for (int x=0;x<BlasterGame.SIZE;x++)
            if (!game.isOpen(x,y)) { cx=x; cy=y; break; }
        game.toggleFlag(cx,cy);
        assert game.isFlag(cx,cy) && game.flagsLeft()==BlasterGame.TNT-1;
        game.reveal(cx,cy);
        assert !game.isOpen(cx,cy);
        game.toggleFlag(cx,cy);
        // Opening every safe cell wins.
        for (int y=0;y<BlasterGame.SIZE;y++) for (int x=0;x<BlasterGame.SIZE;x++) if (!game.isTnt(x,y)) game.reveal(x,y);
        assert game.state()==BlasterGame.State.WON;
        // Opening TNT loses.
        game.reset();
        game.reveal(0,0);
        for (int y=0;y<BlasterGame.SIZE && game.state()==BlasterGame.State.RUNNING;y++)
            for (int x=0;x<BlasterGame.SIZE;x++) if (game.isTnt(x,y)) { game.reveal(x,y); break; }
        assert game.state()==BlasterGame.State.LOST;
        System.out.println("Blaster safe start, flood fill, flags, win and loss");
    }
}
