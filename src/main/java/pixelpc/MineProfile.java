package pixelpc;

import java.io.IOException;
import java.nio.file.*;
import java.util.UUID;

public record MineProfile(String name,String bio,int color) {
    public static final int NAME=16, BIO=64, COLORS=6;
    public static final MineProfile DEFAULT=new MineProfile("","",0);

    public MineProfile {
        name=clean(name);
        bio=clean(bio);
        if (name.length()>NAME || bio.length()>BIO || color<0 || color>=COLORS)
            throw new IllegalArgumentException("Invalid profile");
    }

    private static String clean(String value) {
        return value.replaceAll("[\\p{Cc}\\p{Cf}§\\p{Zl}\\p{Zp}]","").strip();
    }

    public String encode() { return color+"\n"+name+"\n"+bio; }
    public static MineProfile decode(String data) {
        String[] fields=data.split("\n",-1);
        if (fields.length!=3) throw new IllegalArgumentException("Invalid profile data");
        return new MineProfile(fields[1],fields[2],Integer.parseInt(fields[0]));
    }

    public String display(String account) { return name.isBlank()?account:name; }

    static MineProfile load(Path dir,UUID id) throws IOException {
        Path file=dir.resolve(id+".txt");
        return Files.exists(file)?decode(Files.readString(file)):DEFAULT;
    }

    void save(Path dir,UUID id) throws IOException {
        Files.createDirectories(dir);
        Path tmp=Files.createTempFile(dir,"profile-", ".tmp");
        try {
            Files.writeString(tmp,encode());
            Files.move(tmp,dir.resolve(id+".txt"),StandardCopyOption.REPLACE_EXISTING);
        } finally { Files.deleteIfExists(tmp); }
    }
}
