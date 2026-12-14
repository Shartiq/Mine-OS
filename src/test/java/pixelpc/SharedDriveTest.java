package pixelpc;

import java.nio.file.Files;
import java.util.ArrayList;

public class SharedDriveTest {
    public static void main(String[] args) throws Exception {
        var dir=Files.createTempDirectory("shared");
        var path=dir.resolve("A.vfs");
        var server=Drive.server(path);
        server.load();
        var changes=new ArrayList<byte[]>();
        var a=Drive.remote(server.snapshot(),changes::add);
        assert a.put(0,0,"New",true).isEmpty();
        assert a.put(0,2,"Doc",false).isEmpty();
        a.select(3);
        a.edit("Тест 🌲");
        a.select(1); // Clicking another desktop file must flush pending edits.
        assert a.current()==1;
        assert a.pending();
        for (var action:changes) {
            assert action.length<4096 && server.apply(action);
            a.acknowledge();
        }
        assert !a.pending();
        assert !server.apply(new byte[]{0,1});
        assert !server.apply(new byte[]{-1,-1,-1,-2});
        var snapshot=Drive.remote(server.snapshot(),null);
        snapshot.select(3);
        assert snapshot.text.equals("Тест 🌲");
        snapshot.edit("overwrite");
        assert snapshot.readOnly() && snapshot.text.equals("Тест 🌲");
        assert !snapshot.remove(3).isEmpty() && !snapshot.put(0,0,"x",false).isEmpty();
        var other=Drive.server(dir.resolve("B.vfs"));
        other.load();
        assert other.get(3)==null;
        server=Drive.server(path);
        server.load();
        changes.clear();
        var b=Drive.remote(server.snapshot(),changes::add);
        assert b.get(3).body().equals("Тест 🌲");
        assert b.put(3,0,"Moved",false).isEmpty();
        assert b.remove(2).isEmpty();
        for (var action:changes) assert server.apply(action);
        assert server.get(3).parent()==0 && server.get(2)==null;
        b.reject();
        assert b.failed() && b.readOnly();
        Files.delete(path);
        Files.delete(dir);
        System.out.println("Shared drive write, read-only snapshot, restart and isolation passed");
    }
}
