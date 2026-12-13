package pixelpc;

import java.nio.file.Files;
import java.util.UUID;

public class MineProfileTest {
    public static void main(String[] args) throws Exception {
        var root=Files.createTempDirectory("minecord-profiles");
        UUID a=UUID.randomUUID(), b=UUID.randomUUID();
        try {
            assert MineProfile.load(root,a).equals(MineProfile.DEFAULT);
            var first=new MineProfile(" Кіт ","Привет | мир ; 🎧",5);
            var second=new MineProfile(" player ","abc\u202edef§",2);
            first.save(root,a);
            second.save(root,b);
            assert MineProfile.load(root,a).equals(first);
            assert MineProfile.load(root,b).equals(second);
            assert second.bio().equals("abcdef");
            assert first.display("Account").equals("Кіт");
            MineProfile.DEFAULT.save(root,a);
            assert MineProfile.load(root,a).display("Account").equals("Account");
            assert MineProfile.load(root,b).equals(second);
            for (String invalid:new String[]{"6\nx\n", "-1\n\n","1\nx\ny\nz",
                    "1\n"+"x".repeat(17)+"\n","1\n\n"+"x".repeat(65)}) {
                try { MineProfile.decode(invalid); throw new AssertionError(invalid); }
                catch (IllegalArgumentException expected) {}
            }
            System.out.println("Profile storage, identity isolation and validation passed");
        } finally {
            Files.deleteIfExists(root.resolve(a+".txt"));
            Files.deleteIfExists(root.resolve(b+".txt"));
            Files.delete(root);
        }
    }
}
