package pixelpc;

import java.nio.file.Files;
import java.util.ArrayList;

public class SharedDriveTest {
    public static void main(String[] args) throws Exception {
        var dir=Files.createTempDirectory("shared");
        var path=dir.resolve("A.vfs");
        var race=Drive.server(dir.resolve("draft.vfs"));
        race.load();
        var queue=new ArrayList<byte[]>();
        var offline=Drive.remote(race.snapshot(),data->{throw new IllegalStateException("test disconnect");});
        offline.edit("Local draft");
        offline.save();
        assert offline.readOnly() && offline.failed() && offline.dirty && !offline.pending();
        assert offline.checkConnection() && !offline.checkConnection() && offline.text.equals("Local draft");
        var slow=Drive.remote(race.snapshot(),data->{});
        slow.edit("No confirmation");
        slow.save();
        for (int i=1;i<400;i++) assert !slow.checkConnection();
        assert slow.checkConnection() && !slow.pending() && slow.readOnly() && slow.failed();
        slow.acknowledge();
        assert slow.readOnly() && slow.text.equals("No confirmation");
        var writer=Drive.remote(race.snapshot(),queue::add);
        var viewer=Drive.remote(race.snapshot(),null);
        writer.edit("Правка до автосохранения");
        assert writer.put(0,0,"Folder",true).isEmpty();
        writer.save();
        for (var change:queue) {
            assert race.apply(change);
            assert viewer.follow(change);
            assert !writer.follow(change);
            assert !race.follow(change);
            writer.acknowledge();
        }
        assert viewer.text.equals("Правка до автосохранения") && viewer.readOnly() && !viewer.pending();
        assert !viewer.follow(new byte[]{1}) && !viewer.apply(queue.getFirst());
        queue.clear();
        assert writer.put(0,2,"Inside",false).isEmpty();
        writer.select(3);
        writer.edit("Nested");
        assert writer.put(2,0,"Renamed",true).isEmpty();
        for (var change:queue) { assert race.apply(change); assert viewer.follow(change); }
        viewer.select(3);
        assert viewer.text.equals("Nested") && viewer.get(2).name().equals("Renamed");
        queue.clear();
        writer.edit("Updated");
        writer.save();
        assert race.apply(queue.getFirst()) && viewer.follow(queue.getFirst());
        assert viewer.current()==3 && viewer.text.equals("Updated");
        queue.clear();
        assert writer.trash(2).isEmpty();
        assert writer.restore(2).isEmpty();
        assert writer.trash(2).isEmpty();
        assert writer.emptyBin().isEmpty();
        for (var change:queue) {
            assert race.apply(change) && viewer.follow(change);
            assert viewer.current()==1 && viewer.readOnly() && !viewer.pending();
            assert java.util.Arrays.equals(viewer.snapshot(),race.snapshot());
        }
        var late=Drive.remote(race.snapshot(),null);
        queue.clear();
        assert writer.put(0,0,"After purge",false).isEmpty();
        assert race.apply(queue.getFirst()) && late.follow(queue.getFirst());
        assert late.get(4)!=null && late.readOnly();
        assert !late.trash(4).isEmpty() && !late.put(0,0,"Blocked",false).isEmpty();
        assert java.util.Arrays.equals(late.snapshot(),race.snapshot());
        assert race.get(1).body().equals("Правка до автосохранения"):"Creating a folder dropped the pending note";
        Files.delete(dir.resolve("draft.vfs"));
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
        assert !snapshot.trash(3).isEmpty() && !snapshot.put(0,0,"x",false).isEmpty();
        var other=Drive.server(dir.resolve("B.vfs"));
        other.load();
        assert other.get(3)==null;
        server=Drive.server(path);
        server.load();
        changes.clear();
        var b=Drive.remote(server.snapshot(),changes::add);
        assert b.get(3).body().equals("Тест 🌲");
        assert b.put(3,0,"Moved",false).isEmpty();
        assert b.trash(2).isEmpty();
        for (var action:changes) assert server.apply(action);
        assert server.get(3).parent()==0 && server.trashed(2);
        changes.clear();
        assert b.restore(2).isEmpty();
        assert b.put(3,2,"Doc",false).isEmpty();
        assert b.trash(2).isEmpty() && b.trashed(3);
        assert !b.put(3,0,"Bypass",false).isEmpty();
        assert !b.purge(1).isEmpty();
        assert b.put(0,0,"New",true).isEmpty();
        assert b.restore(2).isEmpty() && b.get(2).name().equals("New (2)");
        assert b.trash(3).isEmpty() && b.trash(2).isEmpty();
        assert b.purge(2).isEmpty() && b.get(3)!=null;
        assert b.restore(3).isEmpty() && b.get(3).parent()==0;
        assert b.put(3,4,"Doc",false).isEmpty() && b.trash(4).isEmpty();
        for (var action:changes) assert server.apply(action);
        server=Drive.server(path);
        server.load();
        assert server.trashed(3) && server.list(Drive.BIN).size()==1;
        assert server.get(3).body().equals("Тест 🌲");
        assert java.util.Arrays.equals(server.snapshot(),b.snapshot());
        changes.clear();
        assert b.emptyBin().isEmpty();
        assert server.apply(changes.getFirst());
        assert server.get(3)==null && server.get(4)==null && server.get(1)!=null;
        assert server.list(Drive.BIN).isEmpty();
        b.reject();
        assert b.failed() && b.readOnly();
        Files.delete(path);
        Files.delete(dir);
        System.out.println("Shared drive: pending edits, live viewers, trash, restart and isolation passed");
    }
}
