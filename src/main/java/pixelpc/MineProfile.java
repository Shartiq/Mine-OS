package pixelpc;

import java.io.IOException;
import java.nio.file.*;
import java.util.UUID;

public record MineProfile(String name,String bio,int color,int presence,String status,String avatar,String banner) {
    public static final int STATUS=40, AVATAR=48, WIDTH=180, HEIGHT=48, MAX_WIRE=30_000;
    public static final int ONLINE=0, IDLE=1, DND=2, INVISIBLE=3;

    public MineProfile(String name,String bio,int color) {
        this(name,bio,color,ONLINE,"","","");
    }

    public MineProfile forViewer(boolean connected) {
        if (connected || presence==INVISIBLE) return this;
        return new MineProfile(name,bio,color,INVISIBLE,status,avatar,banner);
    }

    private static void validate(String pixels,int count) {
        if (pixels.isEmpty()) return;
        if (pixels.length()!=count*8/3 || java.util.Base64.getDecoder().decode(pixels).length!=count*2)
            throw new IllegalArgumentException("Invalid RGB565 size");
    }

    public static final int NAME=16, BIO=64, COLORS=6;
    public static final MineProfile DEFAULT=new MineProfile("","",0);

    public MineProfile {
        validate(avatar,AVATAR*AVATAR);
        validate(banner,WIDTH*HEIGHT);
        status=clean(status);
        if (presence<ONLINE || presence>INVISIBLE || status.length()>STATUS)
            throw new IllegalArgumentException("Invalid status");
        name=clean(name);
        bio=clean(bio);
        if (name.length()>NAME || bio.length()>BIO || color<0 || color>=COLORS)
            throw new IllegalArgumentException("Invalid profile");
    }

    private static String clean(String value) {
        return value.replaceAll("[\\p{Cc}\\p{Cf}§\\p{Zl}\\p{Zp}]","").strip();
    }

    public String encode() {
        return String.join("\n",Integer.toString(color),name,bio,Integer.toString(presence),status,avatar,banner);
    }
    public static MineProfile decode(String data) {
        if (data.length()>MAX_WIRE) throw new IllegalArgumentException("Profile too large");
        String[] fields=data.split("\n",8);
        if (fields.length==7) return new MineProfile(fields[1],fields[2],Integer.parseInt(fields[0]),
            Integer.parseInt(fields[3]),fields[4],fields[5],fields[6]);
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
