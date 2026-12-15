package pixelpc.client.apps.minetify;

import pixelpc.MusicRange;
import pixelpc.TrackStore;
import java.nio.file.Files;
import java.util.UUID;

public final class MusicTest {
    static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    public static void main(String[] args) throws Exception {
        check(MusicRange.gain(6,false)==.25 && MusicRange.gain(6,true)==.07);
        check(MusicRange.gain(10,true)==0 && MusicRange.gain(2,false)==1);
        var dir=Files.createTempDirectory("minetify-test");
        var store=new TrackStore(dir);
        UUID owner=UUID.randomUUID(), id=UUID.randomUUID();
        byte[] data=new byte[32000];
        data[30000]=123;
        var song=new TrackStore.Song(id,owner,"test","demo",data.length);
        check(!store.allowed(new TrackStore.Song(id,owner,"test","bad|name",data.length)));
        check(!store.allowed(new TrackStore.Song(id,owner,"test","long",TrackStore.MAX+1600)));
        store.publish(song,data);
        check(!store.allowed(song));
        store=new TrackStore(dir);
        check(store.list().equals(java.util.List.of(song)));
        check(java.util.Arrays.equals(store.load(id),data));
        try { store.remove(id,UUID.randomUUID()); throw new AssertionError(); }
        catch (java.io.IOException expected) {}
        store.remove(id,owner);
        check(new TrackStore(dir).list().isEmpty());
        Files.delete(dir);
        System.out.println("Minetify checks passed");
    }
}
