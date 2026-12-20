package pixelpc;

import java.io.*;
import java.nio.file.*;
import java.util.*;

// One virtual drive per desktop. User-supplied names never become host paths.
public class Drive {
    public static final int LIMIT=1024, BIN=-1;
    private static final int TRASH=1, RESTORE=2, PURGE=3, EMPTY=4;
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
    // A device can be shared by multiple MineIDs. Its legacy files have no owner
    // metadata, so never import them automatically into the first login.
    protected Drive(Path config,UUID device,UUID account) {
        old=null;
        file=config.resolve("mine-os-files").resolve(account.toString()).resolve(device+".vfs");
    }
    private java.util.function.Consumer<byte[]> sender;
    private boolean shared,readOnly;
    private int pending,unansweredTicks;
    private boolean interrupted;
    // A late acknowledgment cannot safely turn a failed write back into a new edit.
    public boolean checkConnection() {
        if (pending>0 && ++unansweredTicks>=400) {
            reject();
            interrupted=true;
        }
        boolean notify=interrupted;
        interrupted=false;
        return notify;
    }
    private Medium medium;
    private CloudPlan cloud;
    public CloudPlan plan() { return cloud; }
    private int maxEntries() {
        return medium==null?MAX:Math.max(MAX,medium.capacity/4);
    }
    public int capacity() { return cloud!=null?cloud.capacity:medium!=null?medium.capacity:0; }
    public void upgrade(CloudPlan plan) {
        if (cloud==null || plan.capacity<cloud.capacity) throw new IllegalArgumentException();
        cloud=plan;
    }
    public static Drive cloud(Path world,UUID account,CloudPlan plan) {
        var d=server(world.resolve("mine-cloud").resolve(account+".vfs"));
        d.cloud=plan;
        return d;
    }
    private int cost(String body) {
        return cloud==null?Medium.cost(body):Math.max(1,Math.ceilDiv(body.length(),256));
    }
    private boolean noSpace;
    public Medium medium() { return medium; }
    public boolean noSpace() { return noSpace; }
    public int used() { return entries.values().stream().mapToInt(e->cost(e.body)).sum(); }
    private boolean fits(Entry prev,String body) {
        return capacity()==0 || used()-(prev==null?0:cost(prev.body))+cost(body)<=capacity();
    }
    public static Drive mounted(Path world,Medium.Disk disk) {
        var d=server(disk.path(world));
        d.medium=disk.model();
        return d;
    }
    public boolean temporary() { return !shared && file==null; }
    public boolean shared() { return shared; }
    public boolean readOnly() { return readOnly; }
    public boolean pending() { return pending>0; }
    public void acknowledge() { if (pending>0) { pending--; unansweredTicks=0; } }
    public void reject() { failed=readOnly=true; pending=0; }
    public static Drive server(Path path) { return new Drive(path); }
    private Drive(Path path) { file=path; old=null; }
    public static Drive remote(byte[] snapshot,java.util.function.Consumer<byte[]> send) throws IOException {
        return remote(snapshot,send,null);
    }
    public static Drive remote(byte[] snapshot,java.util.function.Consumer<byte[]> send,Medium medium) throws IOException {
        return remote(snapshot,send,medium,null);
    }
    public static Drive remote(byte[] snapshot,java.util.function.Consumer<byte[]> send,Medium medium,CloudPlan plan) throws IOException {
        Drive d=new Drive();
        d.medium=medium;
        d.cloud=plan;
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
        return entries.values().stream().filter(e->parent==BIN?e.parent<0:e.parent==parent)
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
                if (capacity()==0) {
                    String body=old==null?"":migrate();
                    entries.put(1,new Entry(1,0,"Notes.txt",false,body));
                    next=2;
                }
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
        if (count<0 || count>maxEntries()) throw new IOException();
        for (int i=0;i<count;i++) {
            Entry e=new Entry(in.readInt(),in.readInt(),in.readUTF(),in.readBoolean(),in.readUTF());
            if ((!e.folder && !e.name.endsWith(".txt")) || e.body.length()>LIMIT || (e.folder && !e.body.isEmpty()) || e.id<1 || e.id>=Integer.MAX_VALUE || entries.put(e.id,e)!=null) throw new IOException();
            next=Math.max(next,e.id+1);
        }
        if (in.read()!=-1 || capacity()!=0 && used()>capacity()) throw new IOException();
        for (Entry e:entries.values())
            if (!validChain(e.id,e.parent) || !validName(e.name) || (e.parent>=0 && duplicate(e.id,e.parent,e.name)))
                throw new IOException();
    }

    private void selectFirst() {
        current=entries.values().stream().filter(e->!e.folder && !trashed(e.id)).mapToInt(Entry::id).findFirst().orElse(0);
        text=current==0?"":get(current).body;
    }
    public void select(int id) {
        Entry e=get(id);
        if (e==null || e.folder || trashed(id)) return;
        if (id!=current && dirty) {
            save();
            if (dirty) return;
        }
        current=id;
        noSpace=false;
        text=e.body;
    }
    public void edit(String value) {
        if (readOnly || !loaded || value.equals(text) || value.length()>LIMIT) return;
        noSpace=!fits(get(current),value);
        if (noSpace) return;
        if (current==0) {
            String name="Notes.txt";
            for (int i=2;duplicate(0,0,name);i++) name="Notes "+i+".txt";
            if (entries.size()>=maxEntries()) { failed=true; return; }
            current=next++;
            entries.put(current,new Entry(current,0,name,false,""));
        }
        Entry e=get(current);
        entries.put(current,new Entry(current,e.parent,e.name,false,value));
        text=value;
        dirty=true;
    }
    private boolean validParent(int id,int parent) {
        return parent>=0 && validChain(id,parent) && !trashed(parent);
    }
    private boolean validChain(int id,int parent) {
        for (int i=0;parent>0;i++) {
            Entry p=get(parent);
            if (p==null || !p.folder || parent==id || i>=maxEntries()) return false;
            parent=p.parent;
        }
        return parent!=Integer.MIN_VALUE;
    }
    // A negative parent marks a detached subtree. Its complement is the original directory.
    public boolean trashed(int id) {
        while (id>0) {
            Entry e=get(id);
            if (e==null) return false;
            id=e.parent;
        }
        return id<0;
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
        return put(id,parent,raw,folder,"");
    }
    public String copy(int parent,Entry source) {
        if (source==null || source.folder || source.body.length()>LIMIT) return "error";
        return put(0,parent,source.name,false,source.body);
    }
    private String put(int id,int parent,String raw,boolean folder,String body) {
        if (readOnly || !loaded) return "error";
        Entry prev=get(id);
        if (id!=0 && (prev==null || prev.folder!=folder || trashed(id))) return "error";
        if (!validParent(id,parent)) return "cycle";
        if (id==0 && !fits(null,body)) return "noSpace";
        if (id==0 && entries.size()>=maxEntries()) return "full";
        String name=raw.strip();
        if (!folder && name.toLowerCase(Locale.ROOT).endsWith(".txt")) name=name.substring(0,name.length()-4).strip();
        if (!validName(name)) return "invalid";
        if (!folder) name+=".txt";
        if (!validName(name)) return "invalid";
        if (duplicate(id,parent,name)) return "duplicate";
        // Remote puts send just one entry. Flush unrelated edits before queuing it,
        // including a newly typed document that already reserved the next ID.
        if (shared && dirty && current!=id) {
            save();
            if (dirty) return "error";
        }
        int key=id==0?next:id;
        entries.put(key,new Entry(key,parent,name,folder,prev==null?body:prev.body));
        if (!persist(key)) {
            if (prev==null) entries.remove(key); else entries.put(key,prev);
            return "error";
        }
        if (id==0) next++;
        if (current==0 && !folder) select(key);
        return "";
    }
    public String trash(int id) { return recycle(TRASH,id); }
    public String restore(int id) { return recycle(RESTORE,id); }
    public String purge(int id) { return recycle(PURGE,id); }
    public String emptyBin() { return recycle(EMPTY,0); }

    private String recycle(int op,int id) { return recycle(op,id,false); }

    private String recycle(int op,int id,boolean incoming) {
        if (!loaded || (readOnly && !incoming)) return "error";
        Entry e=get(id);
        if (op==EMPTY) {
            if (id!=0 || list(BIN).isEmpty()) return "error";
        } else if (e==null || (op==TRASH?trashed(id):e.parent>=0)) return "error";
        save();
        if (dirty) return "error";
        var before=new LinkedHashMap<>(entries);
        switch (op) {
            case TRASH -> entries.put(id,new Entry(id,~e.parent,e.name,e.folder,e.body));
            case RESTORE -> {
                int parent=~e.parent;
                if (!validParent(id,parent)) parent=0;
                String name=e.name;
                String ext=e.folder?"":".txt";
                String stem=name.substring(0,name.length()-ext.length());
                for (int i=2;duplicate(id,parent,name);i++) {
                    String suffix=" ("+i+")"+ext;
                    int end=Math.min(stem.length(),36-suffix.length());
                    if (end>0 && Character.isHighSurrogate(stem.charAt(end-1))) end--;
                    name=stem.substring(0,end)+suffix;
                }
                entries.put(id,new Entry(id,parent,name,e.folder,e.body));
            }
            case PURGE, EMPTY -> {
                Set<Integer> gone=new HashSet<>();
                for (Entry item:entries.values()) {
                    int root=item.id;
                    while (get(root).parent>0) root=get(root).parent;
                    if (op==EMPTY?get(root).parent<0:root==id) gone.add(item.id);
                }
                gone.forEach(entries::remove);
                // A separately deleted child must not return into a reused directory ID.
                entries.replaceAll((key,item)->item.parent<0 && gone.contains(~item.parent)
                    ?new Entry(key,BIN,item.name,item.folder,item.body):item);
            }
            default -> { return "error"; }
        }
        if (!incoming && !persist(id,op)) {
            entries.clear();
            entries.putAll(before);
            return "error";
        }
        noSpace=false;
        if (current==0 || get(current)==null || trashed(current)) selectFirst();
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
        return change(data,false);
    }

    // A viewer receives validated operations only after the server has saved them.
    public boolean follow(byte[] data) {
        if (!loaded || !shared || !readOnly || failed || sender!=null) return false;
        return change(data,true);
    }

    private boolean change(byte[] data,boolean incoming) {
        try (var in=new DataInputStream(new ByteArrayInputStream(data))) {
            int key=in.readInt();
            if (key==0) {
                int op=in.readUnsignedByte(), id=in.readInt();
                return in.available()==0 && recycle(op,id,incoming).isEmpty();
            }
            if (key<0 || trashed(key)) return false;
            Entry e=new Entry(key,in.readInt(),in.readUTF(),in.readBoolean(),in.readUTF());
            Entry prev=get(key);
            if (in.available()!=0 || key<=0 || key==Integer.MAX_VALUE || e.body.length()>LIMIT
                || (e.folder && !e.body.isEmpty()) || !validName(e.name)
                || (!e.folder && !e.name.endsWith(".txt")) || !validParent(key,e.parent)
                || !fits(prev,e.body) || duplicate(key,e.parent,e.name) || (prev!=null && prev.folder!=e.folder)
                || (prev==null && (entries.size()>=maxEntries() || (!incoming && key!=next)))) return false;
            entries.put(key,e);
            if (incoming) {
                // Snapshots omit purged IDs. Only the writer must allocate sequentially.
                next=Math.max(next,key+1);
                if (current==key) text=e.body;
                else if (current==0 && !e.folder) select(key);
                return true;
            }
            if (!persist(key)) {
                if (prev==null) entries.remove(key); else entries.put(key,prev);
                return false;
            }
            if (prev==null) next++;
            return true;
        } catch (IOException ex) { return false; }
    }

    private boolean persist(int key) { return persist(key,0); }
    private boolean persist(int key,int op) {
        if (shared) {
            if (readOnly) return false;
            try {
                var bytes=new ByteArrayOutputStream();
                var out=new DataOutputStream(bytes);
                if (op==0) writeEntry(out,get(key));
                else { out.writeInt(0); out.writeByte(op); out.writeInt(key); }
                pending++;
                try { sender.accept(bytes.toByteArray()); }
                catch (RuntimeException disconnected) {
                    reject();
                    interrupted=true;
                    System.getLogger("Mine-OS").log(System.Logger.Level.WARNING,"Disk update not confirmed",disconnected);
                    return false;
                }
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
