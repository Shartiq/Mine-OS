package pixelpc.client.apps.notes;

import java.nio.file.Files;
import java.util.UUID;

public class NotesTest {
    public static void main(String[] args) throws Exception {
        var guest=new Notes();
        guest.load();
        guest.edit("temporary");
        guest.save();
        assert guest.temporary() && guest.text.equals("temporary") && new Notes().text.isEmpty();
        var dir=Files.createTempDirectory("notes");
        var legacy=dir.resolve("mine-os-notes.txt");
        Files.writeString(legacy,"старый текст");
        UUID a=UUID.randomUUID(), b=UUID.randomUUID();
        var first=new Notes(dir,a);
        first.load();
        assert first.text.equals("старый текст");
        first.edit("one");
        first.save();
        var second=new Notes(dir,b);
        second.load();
        assert second.text.isEmpty();
        second.edit("two");
        second.save();
        first=new Notes(dir,a);
        first.load();
        second=new Notes(dir,b);
        second.load();
        assert first.text.equals("one") && second.text.equals("two");
        assert Files.readString(legacy).equals("старый текст");
        try (var paths=Files.walk(dir)) {
            for (var path:paths.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(path);
        }
        System.out.println("Notes migration and independent saves passed");
    }
}
