package pixelpc;

import java.nio.file.Files;
import java.util.UUID;

public class RoomsTest {
    public static void main(String[] args) throws Exception {
        var rooms=new Rooms();
        UUID a=UUID.randomUUID(), b=UUID.randomUUID();
        assert Rooms.direct(a,b).equals(Rooms.direct(b,a));
        assert !Rooms.direct(a,b).equals(Rooms.direct(a,a));
        var guild=rooms.create(a,"Стройка");
        assert rooms.create(a,"Duplicate")==null;
        assert rooms.create(b,"A|B")==null;
        assert rooms.add(b,guild.id(),"Private",true)==null;
        assert rooms.add(a,guild.id(),"general",false)==null;
        assert rooms.add(a,guild.id(),"База",true)!=null;
        assert rooms.add(a,guild.id(),"шахта",false)!=null;
        var path=Files.createTempFile("minecord-test",".txt");
        try {
            rooms.save(path);
            var restored=Rooms.load(path);
            var saved=restored.all().stream().filter(g->a.equals(g.owner())).findFirst().orElseThrow();
            assert saved.name().equals("Стройка");
            assert saved.channels().get(3).voice();
            assert saved.channels().get(4).name().equals("шахта");
        } finally { Files.deleteIfExists(path); }
        System.out.println("Room permissions, DM identity and persistence passed");
    }
}
