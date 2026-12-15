package pixelpc.steamine;

// Games sold in Steamine: id and price in MineCoin cents. The server charges these prices;
// the client catalog adds titles, art and store texts.
public final class Games {
    private Games() {}

    public record Game(String id,long price) {}

    public static final String MINE="mine", SNAKE="snake", BLASTER="blaster", STUDIO="minestudio";
    public static final Game[] ALL={new Game(MINE,0),new Game(SNAKE,500),new Game(BLASTER,1000),new Game(STUDIO,150000)};

    public static Game get(String id) {
        for (Game g:ALL) if (g.id().equals(id)) return g;
        return null;
    }
}
