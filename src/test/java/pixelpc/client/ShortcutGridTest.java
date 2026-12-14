package pixelpc.client;

import java.nio.file.Files;
import java.util.List;
import java.util.stream.IntStream;

public class ShortcutGridTest {
    public static void main(String[] args) throws Exception {
        var dir=Files.createTempDirectory("layout");
        var file=dir.resolve("pc.properties");
        var grid=new ShortcutGrid(file);
        var keys=List.of("minecord","files","#3");
        grid.arrange(keys);
        grid.press(30,22);
        assert grid.release(31,23).equals("minecord");
        assert !Files.exists(file);
        grid.press(30,22);
        grid.move(400,180);
        assert grid.dragging && grid.release(400,180)==null;
        assert grid.at(0)==null && grid.at(41).equals("minecord");
        grid.press(400,180);
        grid.release(29,51);
        assert grid.at(1).equals("minecord") && grid.at(41).equals("files");
        grid.press(400,180);
        grid.release(14,225);
        assert grid.at(41).equals("files");
        grid=new ShortcutGrid(file);
        grid.arrange(List.of("steamine","#3","files","minecord"));
        assert grid.at(1).equals("minecord") && grid.at(41).equals("files");
        assert grid.at(0).equals("steamine");
        grid.arrange(IntStream.range(0,43).mapToObj(i->"app"+i).toList());
        grid.turn(1);
        assert grid.at(grid.hit(30,22)).equals("app42");
        grid.press(30,22);
        grid.cancel();
        assert grid.release(30,22)==null;
        Files.delete(file);
        Files.delete(dir);
        System.out.println("Shortcut click, swap, cancel, restore and paging passed");
    }
}
