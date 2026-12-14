package pixelpc.client.apps.snake;

public final class SnakeGameTest {
    public static void main(String[] args) {
        var game=new SnakeGame(1);
        assert game.state()==SnakeGame.State.READY && game.length()==3;
        int[] head=game.head().clone();
        // Reversing into the neck is ignored; a turn starts the run.
        game.turn(-1,0);
        assert game.state()==SnakeGame.State.RUNNING;
        for (int i=0;i<game.delay();i++) game.tick();
        assert game.head()[0]==head[0]+1 && game.head()[1]==head[1];
        // Eating an ore grows the snake and scores its points.
        game.foodX=game.head()[0]+1;
        game.foodY=game.head()[1];
        game.foodKind=3;
        int length=game.length();
        for (int i=0;i<6;i++) game.tick();
        assert game.length()==length+1 && game.score()==SnakeGame.POINTS[3];
        // Running into the wall ends the run without losing the body.
        game.turn(0,-1);
        for (int i=0;i<400 && game.state()==SnakeGame.State.RUNNING;i++) game.tick();
        assert game.state()==SnakeGame.State.OVER && game.length()==length+1;
        game.start();
        assert game.state()==SnakeGame.State.RUNNING && game.length()==3 && game.score()==0;
        // Speed: one tick faster every 4 ores, never below 2.
        game.eaten=40;
        assert game.delay()==2;
        System.out.println("Ore Snake moves, eats, speeds up and ends on walls");
    }
}
