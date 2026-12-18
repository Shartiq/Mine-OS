package pixelpc;

import java.nio.file.Files;
import java.util.UUID;

public class WorkstationTest {
    public static void main(String[] args) throws Exception {
        var root=Files.createTempDirectory("workstations");
        var user=UUID.randomUUID();
        var friend=UUID.randomUUID();
        var a=Workstation.resolve(root,user,"overworld",7);
        var b=Workstation.resolve(root,user,"overworld",8);
        var other=Workstation.resolve(root,friend,"overworld",7);
        var serial="minebook/"+UUID.randomUUID();
        var laptop=Workstation.resolve(root,user,serial);
        assert laptop.equals(Workstation.resolve(root,user,serial));
        assert !laptop.device().equals(Workstation.resolve(root,friend,serial).device());
        assert !laptop.device().equals(Workstation.resolve(root,user,"minebook/"+UUID.randomUUID()).device());
        assert a.account().equals(user);
        assert !b.account().equals(a.account());
        assert !a.device().equals(b.device()) && !a.device().equals(other.device());
        assert !a.device().equals(Workstation.resolve(root,user,"nether",7).device());
        assert !a.device().equals(Workstation.resolve(root.resolve("world2"),user,"overworld",7).device());
        assert a.equals(Workstation.resolve(root,user,"overworld",7));
        assert b.equals(Workstation.resolve(root,user,"overworld",8));
        assert !Rooms.direct(friend,a.account()).equals(Rooms.direct(friend,b.account()));
        var profile=new MineProfile("Second","",1);
        profile.save(root,b.account());
        assert MineProfile.load(root,b.account()).equals(profile);
        assert MineProfile.load(root,a.account()).equals(MineProfile.DEFAULT);
        try (var paths=Files.walk(root)) {
            for (var path:paths.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(path);
        }
        System.out.println("Workstation bindings, worlds, players, profiles and DM keys passed");
    }
}
