package pixelpc;

import java.util.UUID;
import java.nio.file.Files;

public final class MineMailTest {
    public static void main(String[] args) throws Exception {
        var dir=Files.createTempDirectory("mine-mail");
        var a=UUID.randomUUID();
        var b=UUID.randomUUID();
        var m=new MineMail(dir);
        assert m.request(a,"create","../unsafe",0).contains("|invalid|");
        assert m.request(a,"create","Alex",1).equals("alex@minemail|0|created|");
        assert m.request(b,"create","ALEX",1).contains("|taken|");
        assert m.request(a,"create","other",1).contains("|exists|");
        assert m.request(a,"send","",2).endsWith("|sent|");
        assert m.request(a,"send","",3).endsWith("|cooldown|");
        assert m.request(b,"inbox","",4).equals("|0||");
        String code=m.request(a,"inbox","",4).split("[|]")[3];
        assert code.matches("[0-9]{6}");
        assert m.request(a,"verify",code,302).contains("|expired|");
        m.request(a,"send","",303);
        for(int i=0;i<5;i++) m.request(a,"verify","bad",304);
        assert m.request(a,"verify","bad",305).contains("|locked|");
        m.request(a,"send","",335);
        code=m.request(a,"inbox","",336).split("[|]")[3];
        assert m.request(a,"verify",code,337).equals("alex@minemail|1|verified|");
        assert m.request(a,"verify",code,338).equals("alex@minemail|1||");
        assert new MineMail(dir).request(a,"status","",339).equals("alex@minemail|1||");
        Files.delete(dir.resolve("minemail.properties"));
        Files.delete(dir);
        System.out.println("MineMail: addresses, isolation, code expiry, throttling, lockout, restart and Dime signup OK");
    }
}