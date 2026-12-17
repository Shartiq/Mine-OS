package pixelpc;

import java.io.IOException;
import java.security.SecureRandom;
import java.util.*;

/** Confined to the MineID worker. A code invites players, never authorizes a move. */
final class PokerRooms {
    interface Ledger {
        long available(UUID id) throws IOException;
        boolean reserve(List<UUID> ids,int unit) throws IOException;
        void settle(List<UUID> ids,int unit,Holdem game,long now,List<String> labels) throws IOException;
    }
    private final Ledger ledger;
    private final SecureRandom random=new SecureRandom();
    private final Map<String,Room> rooms=new HashMap<>();
    private final Map<UUID,Room> memberships=new HashMap<>();
    private long sequence=random.nextLong()>>>2;

    PokerRooms(Ledger ledger) { this.ledger=ledger; }

    private static final class Room {
        final String code;
        final int unit;
        final List<UUID> seats=new ArrayList<>();
        final Map<UUID,String> names=new HashMap<>(), results=new HashMap<>();
        final Map<UUID,Long> seen=new HashMap<>();
        final Set<UUID> ready=new HashSet<>();
        long revision,deadline;
        int hands;
        String error="ok";
        Holdem game;
        Room(String code,int unit) { this.code=code; this.unit=unit; }
        String labels(int viewer) {
            var labels=new StringJoiner(",");
            for (int k=0;k<4;k++) {
                int i=(viewer+k)%4;
                labels.add(i<seats.size()?names.get(seats.get(i)):"-");
            }
            return labels.toString();
        }
    }

    private void changed(Room r) {
        r.ready.clear();
        r.revision=++sequence;
        r.error="ok";
    }
    private void leave(Room r,UUID id) {
        r.seats.remove(id);
        r.names.remove(id);
        r.results.remove(id);
        r.seen.remove(id);
        memberships.remove(id);
        changed(r);
        if (r.seats.isEmpty()) rooms.remove(r.code);
    }
    private void begin(Room r,long now) throws IOException {
        var game=new Holdem(random);
        Arrays.fill(game.stack,0);
        Arrays.fill(game.stack,0,r.seats.size(),1000);
        game.hand=r.hands;
        game.dealer=r.hands%r.seats.size()-1;
        game.start();
        changed(r);
        if (!ledger.reserve(r.seats,r.unit)) { r.error="pFunds"; return; }
        r.game=game;
        r.hands++;
        r.deadline=now+30000;
    }
    private void update(Room r,long now) throws IOException {
        Holdem g=r.game;
        if (g==null) return;
        if (!g.done && now>=r.deadline) {
            if (g.actor<0) g.advance();
            else g.act(g.bet[g.actor]<g.price?-1:0);
            moved(r,now);
        }
        if (!g.done) return;
        // Retain the exact finished game on I/O failure. The next tick retries the same settlement.
        ledger.settle(r.seats,r.unit,g,now,java.util.stream.IntStream.range(0,r.seats.size()).mapToObj(r::labels).toList());
        for (int i=0;i<r.seats.size();i++) {
            UUID id=r.seats.get(i);
            r.results.put(id,r.labels(i)+" "+g.snapshot(i));
            r.seen.put(id,now);
        }
        r.game=null;
        changed(r);
    }
    private void moved(Room r,long now) {
        r.revision=++sequence;
        r.game.revision=r.revision;
        r.deadline=now+(r.game.actor<0?1100:30000);
    }
    void tick(long now) throws IOException {
        IOException failure=null;
        for (Room r:List.copyOf(rooms.values())) {
            try { update(r,now); } catch (IOException e) { failure=e; }
            if (r.game==null) for (UUID id:List.copyOf(r.seats)) {
                long idle=now-r.seen.get(id);
                if (idle>=120000) leave(r,id);
                else if (idle>=10000 && r.ready.remove(id)) r.revision=++sequence;
            }
        }
        if (failure!=null) throw failure;
    }
    private Room create(String amount) {
        int unit=switch(amount) { case "10" -> 1; case "100" -> 10; case "1000" -> 100; default -> 0; };
        if (unit==0 || rooms.size()>=256) return null;
        String code;
        do { code=HexFormat.of().withUpperCase().toHexDigits(random.nextLong()).substring(0,10); }
        while (rooms.containsKey(code));
        Room room=new Room(code,unit);
        rooms.put(code,room);
        return room;
    }
    String play(UUID id,String name,String command,long now) throws IOException {
        var r=memberships.get(id);
        String[] parts=command.split(" ");
        String error="ok";
        if (r!=null) {
            update(r,now);
            r.seen.put(id,now);
        }
        if (parts.length==3) {
            if (r==null && (parts[1].equals("new") || parts[1].equals("join"))) {
                Room target=parts[1].equals("new")?create(parts[2]):rooms.get(parts[2]);
                if (target==null || target.game!=null || target.seats.size()>=4) error="pMissing";
                else {
                    r=target;
                    memberships.put(id,r);
                    r.seats.add(id);
                    r.names.put(id,name);
                    r.seen.put(id,now);
                    changed(r);
                }
            } else if (r!=null && parts[1].equals(""+r.revision)) {
                String op=parts[2];
                if (r.game!=null) {
                    Holdem game=r.game;
                    if (game.actor==r.seats.indexOf(id)) {
                        try {
                            if (game.act(Integer.parseInt(op))) { moved(r,now); update(r,now); }
                        } catch (NumberFormatException ignored) {}
                    }
                } else if (op.equals("leave")) { leave(r,id); r=null; }
                else if (op.equals("back")) r.results.remove(id);
                else if (op.equals("cancel")) { r.ready.remove(id); r.revision=++sequence; }
                else if (op.equals("ready") && !r.results.containsKey(id) && r.seats.size()>=2) {
                    // Multiple players can accept the same roster revision concurrently.
                    r.ready.add(id);
                    if (r.ready.size()==r.seats.size()) {
                        if (r.seen.values().stream().anyMatch(time->now-time>=10000)) changed(r);
                        else begin(r,now);
                    }
                }
            }
        }
        long wallet=ledger.available(id);
        if (r==null) return "m home 0 - 0 "+wallet+" 0 "+error+" 0 -";
        int viewer=r.seats.indexOf(id),mask=0;
        for (int i=0;i<r.seats.size();i++) if (r.ready.contains(r.seats.get(i)))
            mask|=1<<Math.floorMod(i-viewer,4);
        String state=r.game!=null?"play":r.results.containsKey(id)?"end":"wait";
        long seconds=Math.max(0,Math.ceilDiv(r.deadline-now,1000L));
        String body=r.results.getOrDefault(id,r.labels(viewer));
        if (r.game!=null) body+=" "+r.game.snapshot(viewer);
        return "m "+state+" "+r.revision+" "+r.code+" "+r.unit+" "+wallet+" "+seconds+" "+r.error+" "+mask+" "+body;
    }
}
