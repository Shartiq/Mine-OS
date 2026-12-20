package pixelpc;

import java.nio.file.*;
import java.util.UUID;
import pixelpc.steamine.Profile;

// Compile and run against both the legacy and candidate jars, in separate JVMs.
public final class RecoveryFixture {
    public static void main(String[] args) throws Exception {
        var root=Path.of(args[0]);
        var world=root.resolve("world");
        var config=root.resolve("config");
        boolean create=args[1].equals("seed");
        if (create) {
            Files.createDirectories(world);
            Files.createDirectories(config);
            Files.writeString(world.resolve("level.dat"),"test fixture only");
        }
        UUID id=new UUID(1,2), device=new UUID(3,4);
        try (var store=new MineIdStore(world.resolve("mineid"))) {
            if (create) { store.library(id,true).join(); store.exchange(id,"diamond",3); }
            assert store.library(id,false).join().equals(new GameLibrary(2400,true));
        }
        var profile=Profile.access(world.resolve("steamine"),"TestUser","121212",create);
        if (create) { profile.purchase(); profile.install(device); }
        assert profile.installed(device) && !profile.installed(id);
        check(new Drive(config,device),"local note",create);
        check(Drive.server(world.resolve("mine-os-files").resolve(device+".vfs")),"shared",create);
        // Only drives present in the 0.61 fixture.
        for (var model:java.util.List.of(Medium.hdd_128,Medium.hdd_512,Medium.ssd_256,Medium.ssd_1024))
            check(Drive.mounted(world,new Medium.Disk(model,id)),model.name(),create);
        System.out.println("Wallet, apps, notes and all removable drives OK");
    }
    private static void check(Drive drive,String text,boolean create) {
        drive.load();
        if (create) { drive.edit(text); drive.save(); }
        assert !drive.failed() && !drive.dirty && drive.text.equals(text):text;
    }
}
