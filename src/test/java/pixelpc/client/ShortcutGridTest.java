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
        var box=new ShortcutGrid(dir.resolve("marquee.properties"));
        var group=List.of("files","#2","#3","minecord");
        box.arrange(group);
        for (int x:new int[]{1,70}) for (int y:new int[]{4,74}) {
            box.press(x,y);
            box.move(71-x,78-y);
            assert box.selecting && box.dragging && box.count()==3;
            assert box.selected("files") && box.selected("#2") && box.selected("#3");
            assert box.release(71-x,78-y)==null && box.count()==3;
        }
        box.press(200,100);
        box.move(144,121);
        assert box.count()==0;
        box.cancel();
        assert box.count()==3;
        box.press(23,19);
        box.release(23,54); // A non-selected icon blocks the entire move.
        assert box.at(0).equals("files") && box.at(3).equals("minecord");
        box.press(23,19);
        box.release(83,51);
        assert box.at(7).equals("files") && box.at(8).equals("#2") && box.at(9).equals("#3");
        box.press(80,54);
        box.release(390,183); // No wrapping past the bottom row.
        assert box.at(7).equals("files");
        box.press(280,85);
        box.release(280,85);
        assert box.count()==0;
        box.press(421,215);
        box.release(-40,-65);
        assert box.count()==4 && box.left==0 && box.top==0;
        box.turn(1);
        assert box.count()==0;
        var saved=new ShortcutGrid(dir.resolve("marquee.properties"));
        saved.arrange(group);
        assert saved.at(7).equals("files") && saved.at(9).equals("#3");
        saved.selectPage();
        assert saved.count()>0;
        saved.compact();
        assert saved.count()==0 && saved.at(0).equals(group.get(0));
        Files.delete(dir.resolve("marquee.properties"));
        Files.delete(file);
        Files.delete(dir);
        System.out.println("Shortcut click, swap, cancel, restore and paging passed");
    }
}
