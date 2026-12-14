package pixelpc;

import java.io.IOException;
import java.nio.file.*;
import java.util.UUID;

// One world-local record per MineID. All file operations run on the MineID worker.
public record GameLibrary(long balance,boolean mine) {
    public static final long MINE_PRICE=0;
    public static final GameLibrary EMPTY=new GameLibrary(0,false);

    public GameLibrary {
        if (balance<0) throw new IllegalArgumentException("Negative MineCoin balance");
    }

    public String encode() { return "v1 "+balance+" "+(mine?"1":"0"); }

    public static GameLibrary decode(String data) {
        if (!data.matches("v1 [0-9]{1,19} [01]")) throw new IllegalArgumentException("Invalid library");
        return new GameLibrary(Long.parseLong(data.split(" ")[1]),data.endsWith("1"));
    }

    GameLibrary purchase(long price) {
        if (price<0) throw new IllegalArgumentException("Negative price");
        return mine || balance<price?this:new GameLibrary(balance-price,true);
    }

    static GameLibrary legacy(Path dir,UUID account) throws IOException {
        Path file=dir.resolve(account+".txt");
        return Files.notExists(file)?EMPTY:decode(Files.readString(file));
    }
}
