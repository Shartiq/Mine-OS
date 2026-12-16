package pixelpc;

import java.nio.file.Files;
import java.util.UUID;

public class MineDiskTest {
    private record User(UUID player,UUID id) {
        String send(MineIdStore store,String message) {
            return store.mineDisk(player,id,message).join();
        }
    }
    private static User register(MineIdStore store,String name) {
        UUID player=UUID.randomUUID();
        var result=store.submit(player,true,name,"4321").join();
        assert result.status().equals("ok");
        return new User(player,result.account());
    }
    public static void main(String[] args) throws Exception {
        var world=Files.createTempDirectory("MineDisk");
        var dir=world.resolve("mineid");
        User alice,bob,third;
        String key;
        var source= new Drive.Entry(0,0,"First song.txt",false,"one\ntwo\n");
        Drive drive;
        try (var store=new MineIdStore(dir)) {
            alice=register(store,"Alice");
            bob=register(store,"Bob");
            third=register(store,"Eve");
            assert store.mail(bob.id,"create","blue.box").join().startsWith("blue.box@minemail");
            drive=Drive.cloud(world,alice.id,CloudPlan.Free);
            drive.load();
            assert drive.copy(0,source).isEmpty();
            assert drive.put(0,0,"Folder",true).isEmpty();
            String share="share 1 "+MineDisk.fingerprint(source)+" ";
            assert alice.send(store,share+"Nobody").equals("unknownUser");
            assert alice.send(store,share+"ALICE").equals("ownFile");
            assert alice.send(store,share+"bOb").equals("sent");
            assert alice.send(store,"share 2 "+MineDisk.fingerprint(source)+" Bob").equals("outdated");
            assert alice.send(store,"out").startsWith("list\nBob ");
            assert third.send(store,"in").equals("list\n");
            String first=bob.send(store,"in").split(" ")[1];
            assert alice.send(store,share+"Blue.Box@MineMail").equals("sent");
            assert bob.send(store,"in").lines().count()==2;
            key=bob.send(store,"in").split(" ")[1];
            assert bob.send(store,"copy "+first).equals("denied");
            assert store.mineDisk(third.player,bob.id,"in").join().equals("denied");
            assert third.send(store,"copy "+key).equals("denied");
            assert third.send(store,"revoke "+key).equals("denied");
            assert bob.send(store,"copy bad").equals("denied");
            assert alice.send(store,"copy "+key).equals("denied");
        }
        try (var store=new MineIdStore(dir)) {
            String file=bob.send(store,"copy "+key);
            assert file.equals("file\nFirst song.txt\none\ntwo\n");
            Drive dest=Drive.cloud(world,bob.id,CloudPlan.Free);
            dest.load();
            assert dest.copy(0,new Drive.Entry(0,0,"big.txt",false,"a".repeat(1024))).isEmpty();
            assert dest.put(0,0,"full",true).isEmpty();
            assert dest.copy(0,source).equals("noSpace");
            assert dest.trash(2).isEmpty() && dest.purge(2).isEmpty();
            assert dest.copy(0,source).isEmpty();
            assert alice.send(store,"revoke "+key).equals("revoked");
            assert bob.send(store,"copy "+key).equals("denied");
            assert dest.get(3).body().equals(source.body());
            assert bob.send(store,"in").equals("list\n");
            String share="share 1 "+MineDisk.fingerprint(source)+" Bob";
            assert alice.send(store,share).equals("sent");
            key=bob.send(store,"in").split(" ")[1];
            drive.select(1);
            drive.edit("private draft");
            drive.save();
            assert bob.send(store,"copy "+key).equals("outdated");
            assert alice.send(store,share).equals("outdated");
            assert alice.send(store,"share 1 "+MineDisk.fingerprint(drive.get(1))+" Bob").equals("sent");
            key=bob.send(store,"in").split(" ")[1];
            assert drive.trash(1).isEmpty();
            assert bob.send(store,"copy "+key).equals("outdated");
            assert bob.send(store,"revoke "+key).equals("revoked");
        }
        try (var store=new MineIdStore(dir)) {
            assert bob.send(store,"in").equals("list\n");
            assert bob.send(store,"copy "+key).equals("denied");
        }
        System.out.println("MineDisk: MineID, MineMail, restart, quotas, isolation, changed files and revocation passed");
    }
}
