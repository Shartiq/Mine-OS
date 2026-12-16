package pixelpc;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.function.Function;

/** One grant index per world. Only the serialized MineID worker reads or updates it. */
public final class MineDisk {
    private static final int LIMIT=64;
    private final Path file;
    private Map<UUID,Grant> grants;

    private record Grant(UUID owner,UUID recipient,int entry,String digest,String name) {
        String encode() { return owner+" "+recipient+" "+entry+" "+digest+" "+name; }
        static Grant decode(String value) {
            String[] v=value.split(" ",5);
            if (v.length!=5) throw new IllegalArgumentException();
            return new Grant(UUID.fromString(v[0]),UUID.fromString(v[1]),Integer.parseInt(v[2]),v[3],v[4]);
        }
    }

    MineDisk(Path dir) { file=dir.resolve("minedisk.properties"); }

    // A purged file ID may be reused after restarting. Never share subsequent edits implicitly.
    public static String fingerprint(Drive.Entry entry) {
        try {
            var digest=MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest((entry.name()+"\0"+entry.body()).getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }
    private void load() throws IOException {
        if (grants!=null) return;
        var result=new HashMap<UUID,Grant>();
        if (!Files.notExists(file)) {
            var data=new Properties();
            try (var in=Files.newInputStream(file)) { data.load(in); }
            for (String key:data.stringPropertyNames()) result.put(UUID.fromString(key),Grant.decode(data.getProperty(key)));
        }
        grants=result;
    }
    private void save(Map<UUID,Grant> next) throws IOException {
        var data=new Properties();
        next.forEach((id,g)->data.setProperty(id.toString(),g.encode()));
        Path tmp=Files.createTempFile(file.getParent(),"shares-",".tmp");
        try {
            try (var out=Files.newOutputStream(tmp)) { data.store(out,"MineDisk grants"); }
            try { Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING); }
            catch (AtomicMoveNotSupportedException e) { Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING); }
            grants=next;
        } finally { Files.deleteIfExists(tmp); }
    }

    private Drive.Entry source(UUID owner,int id) throws IOException {
        // Read the last committed cloud file even when its owner is offline. Never write this view.
        Drive cloud=Drive.cloud(file.getParent().getParent(),owner,CloudPlan.Premium);
        cloud.load();
        if (cloud.failed()) throw new IOException("Cannot read MineCloud");
        var entry=cloud.get(id);
        return entry==null || entry.folder() || cloud.trashed(id)?null:entry;
    }

    String share(UUID owner,UUID recipient,int id,String digest) throws IOException {
        if (recipient==null) return "unknownUser";
        if (owner.equals(recipient)) return "ownFile";
        load();
        var entry=source(owner,id);
        if (entry==null || !fingerprint(entry).equals(digest)) return "outdated";
        var next=new HashMap<>(grants);
        next.values().removeIf(g->g.owner.equals(owner) && g.recipient.equals(recipient) && g.entry==id);
        if (next.values().stream().filter(g->g.owner.equals(owner)).count()>=LIMIT
                || next.values().stream().filter(g->g.recipient.equals(recipient)).count()>=LIMIT) return "shareFull";
        next.put(UUID.randomUUID(),new Grant(owner,recipient,id,digest,entry.name()));
        save(next);
        return "sent";
    }

    String list(UUID account,boolean outgoing,Function<UUID,String> name) throws IOException {
        load();
        var lines=new ArrayList<String>();
        grants.forEach((key,g)->{
            if (account.equals(outgoing?g.owner:g.recipient))
                lines.add(name.apply(outgoing?g.recipient:g.owner)+" "+key+" "+g.name);
        });
        lines.sort(String.CASE_INSENSITIVE_ORDER);
        return "list\n"+String.join("\n",lines);
    }

    String access(UUID account,UUID key,boolean revoke) throws IOException {
        load();
        Grant g=grants.get(key);
        if (g==null) return "denied";
        if (revoke) {
            if (!g.owner.equals(account) && !g.recipient.equals(account)) return "denied";
            var next=new HashMap<>(grants);
            next.remove(key);
            save(next);
            return "revoked";
        }
        if (!g.recipient.equals(account)) return "denied";
        var e=source(g.owner,g.entry);
        if (e==null || !fingerprint(e).equals(g.digest)) return "outdated";
        return "file\n"+e.name()+"\n"+e.body();
    }
}
