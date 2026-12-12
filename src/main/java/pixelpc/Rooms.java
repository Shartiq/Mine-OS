package pixelpc;

import java.util.*;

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
}
