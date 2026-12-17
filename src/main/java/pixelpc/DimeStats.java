package pixelpc;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.StringJoiner;

/** Completed rounds only. Amounts are hundredths of an Emer. */
public final class DimeStats {
    static final int GAP=1800, KEEP=50;
    public static final int ALL=6;
    public static final class Totals {
        public long wins,losses,draws,bestPaid,bestProfit,largestBet,streak,bestStreak;
        public BigInteger net=BigInteger.ZERO,wagered=BigInteger.ZERO;
        public long rounds() { return wins+losses+draws; }
        public BigInteger paid() { return wagered.add(net); }
        private void add(long stake,long delta) {
            if (delta>0) { wins++; streak++; }
            else {
                streak=0;
                if (delta<0) losses++; else draws++;
            }
            net=net.add(BigInteger.valueOf(delta));
            wagered=wagered.add(BigInteger.valueOf(stake));
            bestPaid=Math.max(bestPaid,Math.addExact(stake,delta));
            largestBet=Math.max(largestBet,stake);
            bestProfit=Math.max(bestProfit,delta);
            bestStreak=Math.max(bestStreak,streak);
        }
        String encode() {
            return wins+" "+losses+" "+draws+" "+net+" "+wagered+" "+bestPaid+" "+bestProfit+" "+largestBet+" "+streak+" "+bestStreak;
        }
        void load(String line) {
            String[] v=line.split(" ");
            wins=Long.parseLong(v[0]); losses=Long.parseLong(v[1]); draws=Long.parseLong(v[2]);
            net=new BigInteger(v[3]); wagered=new BigInteger(v[4]);
            bestPaid=Long.parseLong(v[5]); bestProfit=Long.parseLong(v[6]); largestBet=Long.parseLong(v[7]);
            streak=Long.parseLong(v[8]); bestStreak=Long.parseLong(v[9]);
        }
    }

    public static final class Session {
        public final long start;
        public long end;
        public final Totals totals=new Totals();
        public final long[] games=new long[ALL];
        Session(long start) { this.start=end=start; }
        String encode() {
            var out=new StringJoiner(":").add(""+start).add(""+end).add(totals.encode());
            for (long count:games) out.add(""+count);
            return out.toString();
        }
        static Session decode(String line) {
            String[] fields=line.split(":");
            var s=new Session(Long.parseLong(fields[0]));
            s.end=Long.parseLong(fields[1]);
            s.totals.load(fields[2]);
            for (int i=0;i<Math.min(ALL,fields.length-3);i++) s.games[i]=Long.parseLong(fields[i+3]);
            return s;
        }
    }

    public final Totals[] games=new Totals[ALL+1];
    public final List<Session> sessions=new ArrayList<>();
    public boolean partial;
    public long sessionCount;

    private DimeStats() {
        for (int i=0;i<games.length;i++) games[i]=new Totals();
    }
    private void add(String line) {
        String[] v=line.split(" ");
        if (v.length==3) return; // MineBank transfer in either direction
        int game=v.length==5?0:switch(v[4]) {
            case "crash" -> 1;
            case "plinko" -> 2;
            case "bj" -> 3;
            case "wheel" -> 4;
            case "poker" -> 5;
            default -> throw new IllegalArgumentException("Unknown Dime round");
        };
        long now=Long.parseLong(v[0]),delta=Long.parseLong(v[1]),stake=Long.parseLong(v[3]);
        games[game].add(stake,delta);
        games[ALL].add(stake,delta);
        if (sessions.isEmpty() || now-sessions.getFirst().end>=GAP) {
            sessions.addFirst(new Session(now));
            if (sessions.size()>KEEP) sessions.removeLast();
            sessionCount++;
        }
        var s=sessions.getFirst();
        s.end=Math.max(s.end,now);
        s.games[game]++;
        s.totals.add(stake,delta);
    }

    // Import before the first new journal entry can evict a legacy row.
    static DimeStats read(Properties data,String journal) {
        String stored=data.getProperty("stats."+journal);
        if (stored!=null) return decode(stored);
        var stats=new DimeStats();
        List<String> old=data.getProperty(journal,"").lines().toList();
        stats.partial=old.size()>=50;
        for (String row:old.reversed()) stats.add(row);
        return stats;
    }
    static void record(Properties data,String journal,String row) {
        var stats=read(data,journal);
        stats.add(row);
        data.setProperty("stats."+journal,stats.encode());
    }
    String encode() {
        var out=new StringJoiner("\n").add("v2 "+partial+" "+sessionCount);
        for (Totals t:games) out.add(t.encode());
        for (Session s:sessions) out.add(s.encode());
        return out.toString();
    }
    public static DimeStats decode(String wire) {
        String[] lines=wire.split("\n");
        String[] header=lines[0].split(" ");
        int count=switch(header[0]) { case "v1" -> 5; case "v2" -> ALL; default -> -1; };
        if (count<0 || lines.length<count+2 || lines.length>count+2+KEEP) throw new IllegalArgumentException("Dime profile");
        var stats=new DimeStats();
        stats.partial=Boolean.parseBoolean(header[1]);
        stats.sessionCount=Long.parseLong(header[2]);
        for (int i=0;i<count;i++) stats.games[i].load(lines[i+1]);
        stats.games[ALL].load(lines[count+1]);
        for (int i=count+2;i<lines.length;i++) stats.sessions.add(Session.decode(lines[i]));
        return stats;
    }
}
