package pixelpc;

import java.nio.file.Files;
import java.util.*;

// Run inside the Fabric init test with the registered packet codecs.
public final class TrackTransferTest {
    public static void verify() throws Exception {
        var root=Files.createTempDirectory("music-world");
        var store=new TrackStore(root);
        var hub=new TrackServer(store);
        UUID owner=UUID.randomUUID(), player=UUID.randomUUID(), listener=UUID.randomUUID();
        var replies=new ArrayList<TrackPacket>();
        byte[] music=new byte[32000];
        new Random(42).nextBytes(music);
        hub.handle(player,owner,"artist",new TrackPacket("put","sample",music.length),replies);
        for (int off=0;off<music.length;off+=TrackStore.CHUNK) {
            if (replies.getLast().offset()!=off) throw new AssertionError();
            hub.handle(player,owner,"artist",new TrackPacket("part","",off,
                Arrays.copyOfRange(music,off,Math.min(music.length,off+TrackStore.CHUNK))),replies);
        }
        if (!replies.getLast().action().equals("saved")) throw new AssertionError();
        hub=new TrackServer(new TrackStore(root));
        hub.handle(listener,listener,"viewer",new TrackPacket("list","",0),replies);
        var row=replies.get(replies.size()-2);
        if (!row.key().endsWith("|artist|sample") || row.offset()!=0) throw new AssertionError();
        String id=row.key().substring(0,36);
        hub.handle(listener,listener,"viewer",new TrackPacket("get",id,0),replies);
        var out=new java.io.ByteArrayOutputStream();
        out.write(replies.getLast().data());
        hub.handle(listener,listener,"viewer",new TrackPacket("more","",out.size()),replies);
        out.write(replies.getLast().data());
        if (!Arrays.equals(music,out.toByteArray())) throw new AssertionError();
        hub.handle(player,owner,"artist",new TrackPacket("remove",id,0),replies);
        Files.delete(root);
    }
}
