package pixelpc;

import java.util.*;

// A bounded, per-account feed. Only server-defined templates cross the wire.
public final class MailNews {
    public enum Sender { MineMail, BiMine, BlockPost }
    public enum Topic {
        tips(Sender.MineMail), market(Sender.BiMine), offer(Sender.BlockPost),
        updated(Sender.MineMail), joined(Sender.BiMine);
        public final Sender sender;
        Topic(Sender sender) { this.sender=sender; }
        public boolean spam() { return sender==Sender.BlockPost; }
    }
    public record Letter(long id,long time,Topic topic,boolean read) {}
    private final EnumSet<Sender> muted=EnumSet.noneOf(Sender.class);
    private final List<Letter> letters=new ArrayList<>();
    private long start,sequence;

    public boolean muted(Sender sender) { return muted.contains(sender); }
    public List<Letter> folder(boolean spam) {
        return letters.stream().filter(l->l.topic.spam()==spam).toList();
    }
    void deliver(Topic topic,long now) {
        if (muted(topic.sender)) return;
        long interval=switch(topic) {
            case offer -> 3*86400;
            case tips,market -> 86400;
            default -> 3600;
        };
        if (topic.spam() && now-start<interval) return;
        for (var l:letters) if (l.topic==topic && now-l.time<interval) return;
        letters.addFirst(new Letter(++sequence,now,topic,false));
        // Retain a separate history for each template so one source cannot evict another.
        int count=0;
        for (var it=letters.iterator();it.hasNext();)
            if (it.next().topic==topic && ++count>8) it.remove();
    }
    void apply(String op,String value,long now) {
        switch(op) {
            case "list" -> {
                deliver(Topic.tips,now);
                deliver(Topic.market,now);
                deliver(Topic.offer,now);
            }
            case "mute" -> muted.add(Sender.valueOf(value));
            case "resume" -> muted.remove(Sender.valueOf(value));
            case "read" -> {
                long id=Long.parseLong(value);
                letters.replaceAll(l->l.id==id?new Letter(id,l.time,l.topic,true):l);
            }
            default -> throw new IllegalArgumentException("Invalid mailbox command");
        }
    }
    public String encode() {
        var out=new StringBuilder().append(start).append(' ').append(sequence);
        for (var sender:muted) out.append(' ').append(sender);
        for (var l:letters) out.append('\n').append(l.id).append(' ').append(l.time).append(' ')
                .append(l.topic).append(' ').append(l.read);
        return out.toString();
    }
    public static MailNews decode(String data,long now) {
        var feed=new MailNews();
        feed.start=now;
        if (data.isEmpty()) return feed;
        String[] lines=data.split("\n");
        var header=lines[0].split(" ");
        feed.start=Long.parseLong(header[0]);
        feed.sequence=Long.parseLong(header[1]);
        for (int i=2;i<header.length;i++) feed.muted.add(Sender.valueOf(header[i]));
        for (int i=1;i<lines.length;i++) {
            var fields=lines[i].split(" ");
            if (fields.length!=4) throw new IllegalArgumentException("Invalid letter");
            feed.letters.add(new Letter(Long.parseLong(fields[0]),Long.parseLong(fields[1]),
                    Topic.valueOf(fields[2]),Boolean.parseBoolean(fields[3])));
        }
        return feed;
    }
}
