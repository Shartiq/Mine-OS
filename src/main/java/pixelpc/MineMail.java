package pixelpc;

import java.io.*;
import java.nio.file.*;
import java.security.SecureRandom;
import java.util.*;

// One registry per world. Access serialized on the existing MineID worker.
final class MineMail {
    private final Path file;
    private final SecureRandom random=new SecureRandom();
    private final Map<UUID,Challenge> pending=new HashMap<>();
    private Properties accounts;
    private record Challenge(String code,long issued,int attempts) {}
    MineMail(Path dir) { file=dir.resolve("minemail.properties"); }

    UUID resolveAddress(String address) throws IOException {
        load();
        for (String key:accounts.stringPropertyNames())
            if (key.startsWith("address.") && address.equalsIgnoreCase(accounts.getProperty(key)))
                return UUID.fromString(key.substring(8));
        return null;
    }

    boolean hasAddress(UUID id) throws IOException {
        load();
        return !accounts.getProperty("address."+id,"").isEmpty();
    }

    String news(UUID id,String op,String value,long now) throws IOException {
        return updateNews(id,now,feed->feed.apply(op,value,now));
    }
    private String updateNews(UUID id,long now,java.util.function.Consumer<MailNews> change) throws IOException {
        if (!hasAddress(id)) throw new IllegalArgumentException("Mailbox required");
        String key="news."+id;
        String before=accounts.getProperty(key,"");
        var feed=MailNews.decode(before,now);
        change.accept(feed);
        String after=feed.encode();
        if (!after.equals(before)) save(key,after);
        return after;
    }
    // Delivery failure must not undo an already saved site action.
    void notifySite(UUID id,MailNews.Topic topic) {
        long now=System.currentTimeMillis()/1000;
        try {
            if (hasAddress(id)) updateNews(id,now,feed->feed.deliver(topic,now));
        } catch (IOException | RuntimeException e) {
            System.getLogger("MineMail").log(System.Logger.Level.WARNING,"Mail delivery failed",e);
        }
    }

    // Only the three public appearance fields belong in the mailbox.
    MineProfile appearance(UUID id,MineProfile initial,String update) throws IOException {
        if (!hasAddress(id)) throw new IllegalArgumentException("Mailbox required");
        String key="appearance."+id;
        if (update==null && accounts.containsKey(key)) return MineProfile.decode(accounts.getProperty(key));
        MineProfile source=update==null?initial:MineProfile.decode(update);
        String fallback=accounts.getProperty("address."+id).split("@")[0];
        String name=source.display(fallback.substring(0,Math.min(fallback.length(),MineProfile.NAME)));
        var result=new MineProfile(name,"",source.color(),MineProfile.ONLINE,"",source.avatar(),"");
        if (update!=null && !result.encode().equals(accounts.getProperty(key))) {
            save(key,result.encode());
            notifySite(id,MailNews.Topic.updated);
        }
        return result;
    }

    boolean registered(UUID id) throws IOException {
        load();
        return "yes".equals(accounts.getProperty("dime."+id));
    }
    private void load() throws IOException {
        if (accounts!=null) return;
        Properties data=new Properties();
        if (Files.exists(file)) try (InputStream in=Files.newInputStream(file)) { data.load(in); }
        accounts=data;
    }
    private void save(String key,String value) throws IOException {
        var next=(Properties)accounts.clone();
        next.setProperty(key,value);
        Files.createDirectories(file.getParent());
        Path tmp=Files.createTempFile(file.getParent(),"minemail-",".tmp");
        try {
            try (OutputStream out=Files.newOutputStream(tmp)) { next.store(out,"MineMail"); }
            Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            accounts=next;
        } finally { Files.deleteIfExists(tmp); }
    }
    // Only inbox reads include the actual code. The browser cannot choose a recipient.
    String request(UUID id,String op,String value,long now) throws IOException {
        load();
        String key="address."+id, link="dime."+id;
        String address=accounts.getProperty(key,"");
        boolean linked=accounts.containsKey(link);
        String status="",code="";
        Challenge challenge=pending.get(id);
        if (challenge!=null && now-challenge.issued>=300) {
            pending.remove(id);
            challenge=null;
        }
        if (op.equals("create")) {
            String name=value.strip().toLowerCase(Locale.ROOT);
            if (!address.isEmpty()) status="exists";
            else if (!name.matches("[a-z0-9][a-z0-9._-]{1,18}[a-z0-9]") || name.contains("..")
                    || Set.of("admin","dime","minemail","support","system").contains(name)) status="invalid";
            else if (accounts.containsValue(name+"@minemail")) status="taken";
            else {
                address=name+"@minemail";
                save(key,address);
                status="created";
            }
        } else if (!address.isEmpty() && !linked) {
            switch (op) {
                case "send" -> {
                    if (challenge!=null && now-challenge.issued<30) status="cooldown";
                    else {
                        String digits=String.format(Locale.ROOT,"%06d",random.nextInt(1_000_000));
                        pending.put(id,new Challenge(digits,now,0));
                        status="sent";
                    }
                }
                case "inbox" -> {
                    if (challenge!=null && challenge.attempts<5) code=challenge.code;
                }
                case "verify" -> {
                    if (challenge==null) status="expired";
                    else if (challenge.attempts>=5) status="locked";
                    else if (!challenge.code.equals(value)) {
                        pending.put(id,new Challenge(challenge.code,challenge.issued,challenge.attempts+1));
                        status=challenge.attempts==4?"locked":"wrong";
                    } else {
                        save(link,"yes");
                        pending.remove(id);
                        linked=true;
                        status="verified";
                    }
                }
            }
        }
        return address+"|"+(linked?"1":"0")+"|"+status+"|"+code;
    }
}
