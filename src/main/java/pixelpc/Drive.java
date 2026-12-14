package pixelpc;

import java.io.*;
import java.nio.file.*;
import java.util.*;

// One virtual drive per desktop. User-supplied names never become host paths.
public class Drive {
    public static final int LIMIT=1024;
    private static final int MAX=256, MAGIC=0x4d465301;
    public record Entry(int id,int parent,String name,boolean folder,String body) {}
    private final Map<Integer,Entry> entries=new LinkedHashMap<>();
    private final Path file,old;
    private int current,next=1;
    private boolean loaded;
    public String text="";
    public boolean dirty,failed;

    public Drive() { file=old=null; }
    public Drive(Path config,UUID device) {
        old=config.resolve("mine-os-notes").resolve(device+".txt");
        file=config.resolve("mine-os-files").resolve(device+".vfs");
    }
    private java.util.function.Consumer<byte[]> sender;
    private boolean shared,readOnly;
    private int pending;
    public boolean temporary() { return !shared && file==null; }
    public boolean shared() { return shared; }
    public boolean readOnly() { return readOnly; }
    public boolean pending() { return pending>0; }
    public void acknowledge() { if (pending>0) pending--; }
    public void reject() { failed=readOnly=true; pending=0; }
    public static Drive server(Path path) { return new Drive(path); }
    private Drive(Path path) { file=path; old=null; }
    public static Drive remote(byte[] snapshot,java.util.function.Consumer<byte[]> send) throws IOException {
        Drive d=new Drive();
        d.shared=true;
        d.sender=send;
        d.readOnly=send==null;
        try (var in=new DataInputStream(new ByteArrayInputStream(snapshot))) { d.read(in); }
        d.loaded=true;
        d.selectFirst();
        return d;
    }
    public boolean failed() { return failed; }
    public Entry get(int id) { return entries.get(id); }
    public int current() { return current; }
    public List<Entry> list(int parent) {
        return entries.values().stream().filter(e->e.parent==parent)
            .sorted(Comparator.comparing(Entry::folder).reversed().thenComparing(Entry::name,String.CASE_INSENSITIVE_ORDER)).toList();
    }

    private String migrate() throws IOException {
        if (Files.exists(old)) return Files.readString(old);
        Path legacy=old.getParent().getParent().resolve("mine-os-notes.txt");
        if (Files.notExists(legacy)) return "";
        Files.createDirectories(old.getParent());
        Path first=old.resolveSibling("legacy-device");
        if (Files.notExists(first)) Files.writeString(first,old.getFileName().toString(),StandardOpenOption.CREATE_NEW);
        return Files.readString(first).equals(old.getFileName().toString())?Files.readString(legacy):"";
    }

    public void load() {
        if (loaded) return;
        entries.clear();
        next=1;
        try {
            if (temporary() || Files.notExists(file)) {
                String body=old==null?"":migrate();
                entries.put(1,new Entry(1,0,"Notes.txt",false,body));
                next=2;
            } else try (var in=new DataInputStream(new BufferedInputStream(Files.newInputStream(file)))) {
                read(in);
            }
            loaded=true;
            failed=false;
            selectFirst();
        } catch (IOException ex) {
            entries.clear();
            failed=true;
        }
    }

    private void read(DataInputStream in) throws IOException {
        if (in.readInt()!=MAGIC) throw new IOException();
        int count=in.readInt();
        if (count<0 || count>MAX) throw new IOException();
        for (int i=0;i<count;i++) {
            Entry e=new Entry(in.readInt(),in.readInt(),in.readUTF(),in.readBoolean(),in.readUTF());
            if (e.body.length()>LIMIT || (e.folder && !e.body.isEmpty()) || e.id<1 || e.id>=Integer.MAX_VALUE || entries.put(e.id,e)!=null) throw new IOException();
            next=Math.max(next,e.id+1);
        }
        if (in.read()!=-1) throw new IOException();
        for (Entry e:entries.values())
            if (!validParent(e.id,e.parent) || !validName(e.name) || duplicate(e.id,e.parent,e.name))
                throw new IOException();
    }

    private void selectFirst() {
        current=entries.values().stream().filter(e->!e.folder).mapToInt(Entry::id).findFirst().orElse(0);
        text=current==0?"":get(current).body;
    }
    public void select(int id) {
        Entry e=get(id);
        if (e==null || e.folder) return;
        if (id!=current && dirty) {
            save();
            if (dirty) return;
        }
        current=id;
        text=e.body;
    }
    public void edit(String value) {
        if (readOnly || !loaded || value.equals(text) || value.length()>LIMIT) return;
        if (current==0) {
            String name="Notes.txt";
            for (int i=2;duplicate(0,0,name);i++) name="Notes "+i+".txt";
            if (entries.size()>=MAX) { failed=true; return; }
            current=next++;
            entries.put(current,new Entry(current,0,name,false,""));
        }
        Entry e=get(current);
        entries.put(current,new Entry(current,e.parent,e.name,false,value));
        text=value;
        dirty=true;
    }
    private boolean validParent(int id,int parent) {
        for (int i=0;parent!=0;i++) {
            Entry p=get(parent);
            if (p==null || !p.folder || parent==id || i>=MAX) return false;
            parent=p.parent;
        }
        return true;
    }
    private static boolean validName(String name) {
        return !name.isBlank() && name.length()<=36 && !name.equals(".") && !name.equals("..")
            && name.chars().noneMatch(c->Character.isISOControl(c) || "\\/:*?\"<>|".indexOf(c)>=0);
    }
    private boolean duplicate(int id,int parent,String name) {
        return entries.values().stream().anyMatch(e->e.id!=id && e.parent==parent && e.name.equalsIgnoreCase(name));
    }

    // ID 0 creates an entry. Renames and moves keep the editor's document identity.
    public String put(int id,int parent,String raw,boolean folder) {
        if (readOnly || !loaded) return "error";
        Entry prev=get(id);
        if (id!=0 && (prev==null || prev.folder!=folder)) return "error";
        if (!validParent(id,parent)) return "cycle";
        if (id==0 && entries.size()>=MAX) return "full";
        String name=raw.strip();
        if (!folder && name.toLowerCase(Locale.ROOT).endsWith(".txt")) name=name.substring(0,name.length()-4).strip();
        if (!validName(name)) return "invalid";
        if (!folder) name+=".txt";
        if (!validName(name)) return "invalid";
        if (duplicate(id,parent,name)) return "duplicate";
        int key=id==0?next:id;
        entries.put(key,new Entry(key,parent,name,folder,prev==null?"":prev.body));
        if (!persist(key)) {
            if (prev==null) entries.remove(key); else entries.put(key,prev);
            return "error";
        }
        if (id==0) next++;
        if (current==0 && !folder) select(key);
        return "";
    }
    public String remove(int id) {
        if (readOnly || !loaded || get(id)==null) return "error";
        if (!list(id).isEmpty()) return "nonempty";
        Entry prev=entries.remove(id);
        if (!persist(-id)) { entries.put(id,prev); return "error"; }
        if (id==current) selectFirst();
        return "";
    }
    public void save() { if (dirty && !readOnly) persist(current); }

    private static void writeEntry(DataOutputStream out,Entry e) throws IOException {
        out.writeInt(e.id);
        out.writeInt(e.parent);
        out.writeUTF(e.name);
        out.writeBoolean(e.folder);
        out.writeUTF(e.body);
    }
    public byte[] snapshot() throws IOException {
        if (!loaded) throw new IOException("Drive unavailable");
        var bytes=new ByteArrayOutputStream();
        try (var out=new DataOutputStream(bytes)) {
            out.writeInt(MAGIC);
            out.writeInt(entries.size());
            for (Entry e:entries.values()) writeEntry(out,e);
        }
        return bytes.toByteArray();
    }

    // Clients may change one document at a time. Only the server selects the backing file.
    public boolean apply(byte[] data) {
        if (!loaded || file==null || old!=null) return false;
        try (var in=new DataInputStream(new ByteArrayInputStream(data))) {
            int key=in.readInt();
            if (key<0) return in.available()==0 && remove(-key).isEmpty();
            Entry e=new Entry(key,in.readInt(),in.readUTF(),in.readBoolean(),in.readUTF());
            Entry prev=get(key);
            if (in.available()!=0 || key<=0 || key==Integer.MAX_VALUE || e.body.length()>LIMIT
                || (e.folder && !e.body.isEmpty()) || !validName(e.name)
                || (!e.folder && !e.name.endsWith(".txt")) || !validParent(key,e.parent)
                || duplicate(key,e.parent,e.name) || (prev!=null && prev.folder!=e.folder)
                || (prev==null && (entries.size()>=MAX || key!=next))) return false;
            entries.put(key,e);
            if (!persist(key)) {
                if (prev==null) entries.remove(key); else entries.put(key,prev);
                return false;
            }
            if (prev==null) next++;
            return true;
        } catch (IOException ex) { return false; }
    }

    private boolean persist(int key) {
        if (shared) {
            if (readOnly) return false;
            try {
                var bytes=new ByteArrayOutputStream();
                var out=new DataOutputStream(bytes);
                if (key<0) out.writeInt(key); else writeEntry(out,get(key));
                pending++;
                sender.accept(bytes.toByteArray());
                dirty=false;
                return true;
            } catch (IOException ex) { failed=true; return false; }
        }
        if (!temporary()) try {
            Files.createDirectories(file.getParent());
            Path tmp=Files.createTempFile(file.getParent(),"drive-", ".tmp");
            try {
                Files.write(tmp,snapshot());
                try { Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING); }
                catch (AtomicMoveNotSupportedException ex) { Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING); }
            } finally { Files.deleteIfExists(tmp); }
        } catch (IOException ex) {
            failed=true;
            return false;
        }
        failed=dirty=false;
        return true;
    }
}
