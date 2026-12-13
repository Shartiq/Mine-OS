package pixelpc.client.apps.notes;

import java.io.*;
import java.nio.file.*;
import java.util.*;

// One virtual drive per desktop. User-supplied names never become host paths.
public final class Notes {
    static final int LIMIT=1024;
    private static final int MAX=256, MAGIC=0x4d465301;
    public record Entry(int id,int parent,String name,boolean folder,String body) {}
    private final Map<Integer,Entry> entries=new LinkedHashMap<>();
    private final Path file,old;
    private int current,next=1;
    private boolean loaded;
    String text="";
    boolean dirty,failed;

    Notes() { file=old=null; }
    Notes(Path config,UUID device) {
        old=config.resolve("mine-os-notes").resolve(device+".txt");
        file=config.resolve("mine-os-files").resolve(device+".vfs");
    }
    public boolean temporary() { return file==null; }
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
                String body=temporary()?"":migrate();
                entries.put(1,new Entry(1,0,"Notes.txt",false,body));
                next=2;
            } else try (var in=new DataInputStream(new BufferedInputStream(Files.newInputStream(file)))) {
                if (in.readInt()!=MAGIC) throw new IOException();
                int count=in.readInt();
                if (count<0 || count>MAX) throw new IOException();
                for (int i=0;i<count;i++) {
                    Entry e=new Entry(in.readInt(),in.readInt(),in.readUTF(),in.readBoolean(),in.readUTF());
                    if (e.id<1 || e.id>=Integer.MAX_VALUE || entries.put(e.id,e)!=null) throw new IOException();
                    next=Math.max(next,e.id+1);
                }
                if (in.read()!=-1) throw new IOException();
                for (Entry e:entries.values())
                    if (!validParent(e.id,e.parent) || !validName(e.name) || duplicate(e.id,e.parent,e.name))
                        throw new IOException();
            }
            loaded=true;
            failed=false;
            selectFirst();
        } catch (IOException ex) {
            entries.clear();
            failed=true;
        }
    }

    private void selectFirst() {
        current=entries.values().stream().filter(e->!e.folder).mapToInt(Entry::id).findFirst().orElse(0);
        text=current==0?"":get(current).body;
    }
    public void select(int id) {
        Entry e=get(id);
        if (e==null || e.folder) return;
        current=id;
        text=e.body;
    }
    void edit(String value) {
        if (!loaded || value.equals(text) || value.length()>LIMIT) return;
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
        if (!loaded) return "error";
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
        if (!persist()) {
            if (prev==null) entries.remove(key); else entries.put(key,prev);
            return "error";
        }
        if (id==0) next++;
        if (current==0 && !folder) select(key);
        return "";
    }
    public String remove(int id) {
        if (!loaded || get(id)==null) return "error";
        if (!list(id).isEmpty()) return "nonempty";
        Entry prev=entries.remove(id);
        if (!persist()) { entries.put(id,prev); return "error"; }
        if (id==current) selectFirst();
        return "";
    }
    void save() { if (dirty) persist(); }
    private boolean persist() {
        if (!temporary()) try {
            Files.createDirectories(file.getParent());
            Path tmp=Files.createTempFile(file.getParent(),"drive-", ".tmp");
            try {
                try (var out=new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(tmp)))) {
                    out.writeInt(MAGIC);
                    out.writeInt(entries.size());
                    for (Entry e:entries.values()) {
                        out.writeInt(e.id);
                        out.writeInt(e.parent);
                        out.writeUTF(e.name);
                        out.writeBoolean(e.folder);
                        out.writeUTF(e.body);
                    }
                }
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
