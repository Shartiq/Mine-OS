package pixelpc;

import java.nio.file.Files;
import java.util.UUID;

public final class MailPrivacyTest {
    public static void main(String[] args) throws Exception {
        var dir=Files.createTempDirectory("mail-privacy");
        try {
            var a=UUID.randomUUID();
            var b=UUID.randomUUID();
            var mail=new MineMail(dir);
            assert mail.request(a,"create","alice",1).startsWith("alice@minemail|");
            assert mail.request(b,"inbox","",2).equals("|0||");
            assert mail.request(b,"create","bob",3).startsWith("bob@minemail|");
            var again=new MineMail(dir);
            assert again.request(b,"inbox","",4).startsWith("bob@minemail|");
            assert again.request(a,"inbox","",5).startsWith("alice@minemail|");
            System.out.println("PASS: MineMail owner separation and restart");
        } finally {
            try (var files=Files.walk(dir)) {
                for (var f:files.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(f);
            }
        }
    }
}
