package pixelpc.client.apps.steamine;

import java.io.IOException;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

// Local game profiles only. Never send these credentials to a server.
final class Profile {
    private final Path file, installation;
    private final Properties data;

    private Profile(Path file,Path installation,Properties data) {
        this.file=file;
        this.installation=installation;
        this.data=data;
    }

    private static byte[] derive(String pin,byte[] salt) throws GeneralSecurityException {
        var spec=new PBEKeySpec(pin.toCharArray(),salt,210000,256);
        try { return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded(); }
        finally { spec.clearPassword(); }
    }

    static Profile access(Path root,UUID device,String name,String pin,boolean register)
            throws IOException,GeneralSecurityException {
        if (!name.matches("[A-Za-z0-9_]{3,16}") || !pin.matches("[0-9]{6,8}")) return null;
        Path file=root.resolve("user-"+name.toLowerCase(Locale.ROOT)+".properties");
        var data=new Properties();
        if (register) {
            Files.createDirectories(root);
            byte[] salt=new byte[16];
            new SecureRandom().nextBytes(salt);
            data.setProperty("name",name);
            data.setProperty("salt",HexFormat.of().formatHex(salt));
            data.setProperty("hash",HexFormat.of().formatHex(derive(pin,salt)));
            try(var out=Files.newOutputStream(file,StandardOpenOption.CREATE_NEW)) {
                data.store(out,"Steamine");
            }
        } else {
            if (Files.notExists(file)) return null;
            try(var in=Files.newInputStream(file)) { data.load(in); }
            var hex=HexFormat.of();
            byte[] candidate=derive(pin,hex.parseHex(data.getProperty("salt","")));
            if (!MessageDigest.isEqual(candidate,hex.parseHex(data.getProperty("hash","")))) return null;
        }
        return new Profile(file,root.resolve(device+".mine"),data);
    }

    String name() { return data.getProperty("name","?"); }
    boolean owns() { return Boolean.parseBoolean(data.getProperty("mine")); }
    boolean favorite() { return Boolean.parseBoolean(data.getProperty("star")); }
    boolean installed() { return owns() && Files.isRegularFile(installation); }

    void install() throws IOException {
        if (!owns()) throw new IllegalStateException("License required");
        Files.writeString(installation,"mine-v1");
    }

    void purchase() throws IOException { if (!owns()) update("mine",true); }
    void favorite(boolean value) throws IOException { update("star",value); }

    private void update(String key,boolean value) throws IOException {
        Properties next=new Properties();
        next.putAll(data);
        next.setProperty(key,Boolean.toString(value));
        Path tmp=Files.createTempFile(file.getParent(),"steamine-",".tmp");
        try {
            try(var out=Files.newOutputStream(tmp)) { next.store(out,"Steamine"); }
            Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING);
            data.putAll(next);
        } finally { Files.deleteIfExists(tmp); }
    }
}
