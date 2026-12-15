package pixelpc;

import java.io.*;
import java.nio.file.*;
import java.util.*;

public final class TrackStore {
    public static final int MAX=32000*300, CHUNK=24000;
    public record Song(UUID id,UUID owner,String author,String title,int size) {}
    private final Path dir;
    private final Map<UUID,Song> songs=new LinkedHashMap<>();
    public TrackStore(Path dir) throws IOException {
        this.dir=Files.createDirectories(dir);
        try (var files=Files.newDirectoryStream(dir,"*.pcm")) {
            for (Path file:files) {
                if (songs.size()>=32) break;
                if (!Files.isRegularFile(file,LinkOption.NOFOLLOW_LINKS)) continue;
                try (var in=new DataInputStream(Files.newInputStream(file))) {
                    Song s=header(in);
                    if (file.equals(path(s.id())) && valid(s) && in.available()==s.size()) songs.put(s.id(),s);
                } catch (IOException | IllegalArgumentException ignored) {}
            }
        }
    }
    private Path path(UUID id) { return dir.resolve(id+".pcm"); }
    private static Song header(DataInputStream in) throws IOException {
        return new Song(UUID.fromString(in.readUTF()),UUID.fromString(in.readUTF()),in.readUTF(),in.readUTF(),in.readInt());
    }
    public static boolean valid(Song s) {
        return s.size()>0 && s.size()<=MAX && s.size()%1600==0 && s.title().length()<=48 &&
            !s.title().isBlank() && s.title().chars().noneMatch(ch->Character.isISOControl(ch) || ch=='§' || ch=='|')
            && !s.author().isBlank() && s.author().length()<=48;
    }
    public List<Song> list() { return List.copyOf(songs.values()); }
    public boolean allowed(Song song) {
        return valid(song) && songs.size()<32 &&
            songs.values().stream().filter(s->s.owner().equals(song.owner())).count()<4 &&
            songs.values().stream().noneMatch(s->s.owner().equals(song.owner()) && s.title().equalsIgnoreCase(song.title()));
    }
    public void publish(Song song,byte[] data) throws IOException {
        if (!allowed(song) || data.length!=song.size()) throw new IOException("Invalid release");
        Path tmp=Files.createTempFile(dir,"release",".tmp");
        try {
            try (var out=new DataOutputStream(Files.newOutputStream(tmp))) {
                out.writeUTF(song.id().toString());
                out.writeUTF(song.owner().toString());
                out.writeUTF(song.author());
                out.writeUTF(song.title());
                out.writeInt(data.length);
                out.write(data);
            }
            Files.move(tmp,path(song.id()));
            songs.put(song.id(),song);
        } finally { Files.deleteIfExists(tmp); }
    }
    public byte[] load(UUID id) throws IOException {
        Song song=songs.get(id);
        if (song==null) throw new IOException();
        try (var in=new DataInputStream(Files.newInputStream(path(id)))) {
            if (!song.equals(header(in))) throw new IOException();
            byte[] data=new byte[song.size()];
            in.readFully(data);
            return data;
        }
    }
    public void remove(UUID id,UUID owner) throws IOException {
        if (!songs.containsKey(id) || !songs.get(id).owner().equals(owner)) throw new IOException();
        Files.delete(path(id));
        songs.remove(id);
    }
}
