package pixelpc.client.apps.minestudio;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

final class StudioLibrary {
    static final int LIMIT=32, NAME=24;
    private static final int MAGIC=0x4d534c01;
    private static final String PREFIX="MS1:";
    record Song(String name,Project project) {}
    private final Path file;
    private List<Song> songs=List.of();
    private int current;

    private StudioLibrary(Path file) { this.file=file; }
    int size() { return songs.size(); }
    int current() { return current; }
    Song get(int i) { return songs.get(i); }
    Song active() { return get(current); }

    static StudioLibrary load(Path legacy,String draft,String demo) throws IOException {
        var lib=new StudioLibrary(legacy.resolveSibling(legacy.getFileName()+".library"));
        if (Files.notExists(lib.file)) {
            boolean fresh=Files.notExists(legacy);
            Project p=new Project();
            if (fresh) p.demo();
            else {
                if (Files.size(legacy)!=Project.SIZE) throw new IOException("Invalid draft");
                p=Project.unpack(Files.readAllBytes(legacy));
            }
            lib.songs=List.of(new Song(fresh?demo:draft,p));
            return lib;
        }
        try (var source=Files.newInputStream(lib.file);
             var in=new DataInputStream(new GZIPInputStream(source))) {
            if (in.readInt()!=MAGIC) throw new IOException("Unknown library");
            int count=in.readUnsignedByte();
            lib.current=in.readUnsignedByte();
            if (count>LIMIT || lib.current>=count) throw new IOException("Invalid index");
            var list=new ArrayList<Song>();
            for (int i=0;i<count;i++) {
                String name=in.readUTF();
                if (!valid(name)) throw new IOException("Invalid name");
                list.add(new Song(name,Project.unpack(in.readNBytes(Project.SIZE))));
            }
            if (in.read()!=-1) throw new IOException("Trailing data");
            lib.songs=List.copyOf(list);
        }
        return lib;
    }
    static boolean valid(String name) {
        return !name.isBlank() && name.length()<=NAME && name.equals(name.strip())
            && name.codePoints().noneMatch(c->Character.isISOControl(c) || c=='§' ||
                Character.getType(c)==Character.FORMAT || Character.getType(c)==Character.SURROGATE);
    }
    boolean taken(String name,int except) {
        for (int i=0;i<size();i++) if (i!=except && get(i).name.equalsIgnoreCase(name)) return true;
        return false;
    }
    String suggest(String base) {
        if (!taken(base,-1)) return base;
        for (int i=2;;i++) {
            String suffix=" "+i;
            int end=Math.min(base.length(),NAME-suffix.length());
            if (Character.isHighSurrogate(base.charAt(end-1))) end--;
            String candidate=base.substring(0,end).stripTrailing()+suffix;
            if (!taken(candidate,-1)) return candidate;
        }
    }
    // Commit selection and music together. Keep the previous index on failed writes.
    private void commit(List<Song> next,int index) throws IOException {
        Files.createDirectories(file.getParent());
        Path tmp=Files.createTempFile(file.getParent(),"studio-",".tmp");
        try {
            try (var sink=Files.newOutputStream(tmp);
                 var out=new DataOutputStream(new GZIPOutputStream(sink))) {
                out.writeInt(MAGIC);
                out.writeByte(next.size());
                out.writeByte(index);
                for (var song:next) {
                    out.writeUTF(song.name);
                    out.write(song.project.pack());
                }
            }
            Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            songs=List.copyOf(next);
            current=index;
        } finally { Files.deleteIfExists(tmp); }
    }
    void save(Project p) throws IOException {
        var next=new ArrayList<>(songs);
        next.set(current,new Song(active().name,p));
        commit(next,current);
    }
    void select(int i) throws IOException {
        Objects.checkIndex(i,size());
        if (i!=current) commit(songs,i);
    }
    void add(String name,Project p) throws IOException {
        if (size()>=LIMIT || !valid(name) || taken(name,-1)) throw new IOException("Invalid project");
        var next=new ArrayList<>(songs);
        next.add(new Song(name,Project.unpack(p.pack())));
        commit(next,next.size()-1);
    }
    void rename(int i,String name) throws IOException {
        if (!valid(name) || taken(name,i)) throw new IOException("Invalid name");
        var next=new ArrayList<>(songs);
        next.set(i,new Song(name,get(i).project));
        commit(next,current);
    }
    void remove(int i) throws IOException {
        if (size()==1) throw new IOException("Last project");
        var next=new ArrayList<>(songs);
        next.remove(i);
        commit(next,i<current?current-1:Math.min(current,next.size()-1));
    }
    static String share(Project p) throws IOException {
        var bytes=new ByteArrayOutputStream();
        try (var out=new GZIPOutputStream(bytes)) { out.write(p.pack()); }
        return PREFIX+Base64.getEncoder().encodeToString(bytes.toByteArray());
    }
    static Project parse(String code) throws IOException {
        if (code.length()>26000 || !code.startsWith(PREFIX)) throw new IOException("Invalid code");
        try (var in=new GZIPInputStream(new ByteArrayInputStream(
                Base64.getDecoder().decode(code.substring(PREFIX.length()))))) {
            return Project.unpack(in.readNBytes(Project.SIZE+1));
        } catch (IllegalArgumentException ex) { throw new IOException("Invalid code",ex); }
    }
    Path exports() { return file.getParent().resolve("exports"); }
}
