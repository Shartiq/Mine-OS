package pixelpc.client.apps.files;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.UUID;
import net.minecraft.client.input.KeyEvent;
import pixelpc.CloudPlan;
import pixelpc.Drive;
import pixelpc.client.DesktopApp;

public final class SharingTest {
    public static void main(String[] args) throws Exception {
        var owner=UUID.randomUUID();
        var server=Drive.cloud(Files.createTempDirectory("shares-ui"),owner,CloudPlan.Free);
        server.load();
        assert server.copy(0,new Drive.Entry(0,0,"Lyrics.txt",false,"word")).isEmpty();
        var writes=new ArrayList<byte[]>();
        var disk=Drive.remote(server.snapshot(),writes::add,null,CloudPlan.Free);
        var commands=new ArrayList<String>();
        var app=new App(new DesktopApp.Context(null,null,null,owner));
        app.sharing(UUID.randomUUID(),commands::add);
        app.bind(disk,()->{});
        app.open();
        app.click(182,55);
        app.click(275,197);
        assert app.shares.open && app.shares.editable();
        app.type("sam@minemail");
        app.key(new KeyEvent(257,0,0));
        app.click(290,150);
        assert commands.size()==1 && commands.getFirst().startsWith("1 share 1 ") && commands.getFirst().endsWith(" sam@minemail");
        app.shares.receive("1 sent");
        assert app.shares.recipient.isEmpty();
        app.click(190,57);
        assert commands.getLast().equals("2 out");
        String list="list\nSam grant Lyrics.txt";
        app.shares.receive("2 "+list);
        app.click(370,83);
        assert commands.size()==2;
        app.click(370,83);
        assert commands.getLast().equals("3 revoke grant");
        app.shares.receive("3 revoked");
        app.click(100,57);
        assert commands.getLast().equals("4 in");
        app.shares.receive("4 "+list);
        app.click(260,83);
        assert commands.getLast().equals("5 copy grant");
        app.key(new KeyEvent(256,0,0));
        app.shares.receive("5 file\nLate.txt\nignored");
        assert writes.isEmpty() && !app.shares.open;
        app.click(275,197);
        app.click(100,57);
        app.shares.receive("6 "+list);
        app.click(260,83);
        app.shares.receive("5 file\nLate.txt\nignored");
        assert writes.isEmpty();
        app.shares.receive("7 file\nCopy.txt\nfirst\nlast\n");
        assert writes.size()==1 && server.apply(writes.getFirst());
        assert server.get(2).body().equals("first\nlast\n");
        disk.acknowledge();
        app.tick(true);
        app.click(260,83);
        app.shares.receive("8 file\nCopy.txt\nother");
        assert writes.size()==1;
        app.close();
        assert !app.shares.open;
        System.out.println("MineDisk UI: share, confirm, revoke, stale replies, copy and duplicates passed");
    }
}
