package pixelpc;

import java.util.*;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

public final class Rooms {
    public record Channel(String id, String name, boolean voice) {}
    public record Guild(String id, String name, UUID owner, List<Channel> channels) {}
    private final Map<String,Guild> guilds = new LinkedHashMap<>();
    private int serial;

    public Rooms() {
        create(null,"Mine-OS");
    }

    public Collection<Guild> all() { return guilds.values(); }

    public Guild create(UUID owner, String name) {
        if (guilds.size()>=16 || !valid(name) || guilds.values().stream().anyMatch(g ->
                g.name.equalsIgnoreCase(name) || owner!=null && owner.equals(g.owner))) return null;
        var guild=new Guild("s"+(++serial),name,owner,new ArrayList<>());
        guilds.put(guild.id,guild);
        add(owner,guild.id,"general",false);
        add(owner,guild.id,"builds",false);
        add(owner,guild.id,"Lobby",true);
        return guild;
    }

    private boolean valid(String name) {
        return name.matches("[\\p{L}\\p{N} _-]{1,16}") && !name.isBlank();
    }

    public Channel add(UUID owner,String guildId,String name,boolean voice) {
        Guild guild=guilds.get(guildId);
        if (guild==null || !Objects.equals(guild.owner,owner) || !valid(name)
            || guild.channels.size()>=12 || guild.channels.stream().anyMatch(c -> c.name.equalsIgnoreCase(name))) return null;
        var channel=new Channel("c"+(++serial),name,voice);
        guild.channels.add(channel);
        return channel;
    }

    public Channel find(String id) {
        for (Guild g:guilds.values()) for (Channel c:g.channels) if (c.id.equals(id)) return c;
        return null;
    }

    public static String direct(UUID a,UUID b) {
        return a.compareTo(b)<0 ? a+":"+b : b+":"+a;
    }

    // Names cannot contain pipes or line breaks. Only structure and ownership persist.
    public void save(Path path) throws IOException {
        List<String> data=new ArrayList<>();
        for (var guild:guilds.values()) {
            if (guild.owner==null) continue;
            data.add("guild|"+guild.owner+"|"+guild.name);
            for (var channel:guild.channels.subList(3,guild.channels.size()))
                data.add((channel.voice?"voice":"text")+"|"+channel.name);
        }
        Path tmp=Files.createTempFile(path.getParent(),"minecord",".tmp");
        try {
            Files.write(tmp,data);
            Files.move(tmp,path,StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    public static Rooms load(Path path) throws IOException {
        Rooms result=new Rooms();
        if (Files.notExists(path)) return result;
        Guild current=null;
        for (String line:Files.readAllLines(path)) {
            String[] fields=line.split("[|]",-1);
            if (fields.length==3 && fields[0].equals("guild")) {
                current=result.create(UUID.fromString(fields[1]),fields[2]);
                if (current!=null) continue;
            } else if (current!=null && fields.length==2 && Set.of("voice","text").contains(fields[0])
                    && result.add(current.owner,current.id,fields[1],fields[0].equals("voice"))!=null) continue;
            throw new IOException("Invalid Minecord channel data");
        }
        return result;
    }
}
