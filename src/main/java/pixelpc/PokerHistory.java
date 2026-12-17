package pixelpc;

import java.util.*;

/** Per-account summaries and the most recent hands, independent for chips and Emer cents. */
public final class PokerHistory {
    public static final int KEEP=50, PAGE=4;
    public enum Metric {
        HANDS, WINS, LOSSES, DRAWS, WAGERED, PAID, FOLDS, CHECKS, CALLS, RAISES,
        ALL_INS, SHOWDOWNS, SHOWDOWN_WINS, VPIP, PFR, STREAK, BEST_STREAK, BEST_PROFIT,
        BIGGEST_LOSS, BIGGEST_BET, BIGGEST_PAYOUT, BIGGEST_POT, BEST_RANK
    }
    public record Action(int street,int seat,int kind,int amount) {
        public static Action parse(String text) {
            String[] fields=text.split(",");
            return new Action(Integer.parseInt(fields[0]),Integer.parseInt(fields[1]),
                    Integer.parseInt(fields[2]),Integer.parseInt(fields[3]));
        }
    }
    private final long[] values=new long[Metric.values().length];
    public long get(Metric key) { return values[key.ordinal()]; }
    private void add(Metric key,long value) { values[key.ordinal()]+=value; }
    private void best(Metric key,long value) { values[key.ordinal()]=Math.max(value,get(key)); }
    private String encode() {
        var line=new StringJoiner(",");
        for (long n:values) line.add(""+n);
        return line.toString();
    }
    public static PokerHistory decode(String data) {
        var stats=new PokerHistory();
        if (data==null) return stats;
        String[] fields=data.split(",");
        if (fields.length!=stats.values.length) throw new IllegalArgumentException("Poker totals");
        for (int i=0;i<fields.length;i++) stats.values[i]=Long.parseLong(fields[i]);
        return stats;
    }
    private void update(Holdem game,int seat,int scale) {
        long paid=(long)game.paid[seat]*scale,won=(long)game.award[seat]*scale;
        add(Metric.HANDS,1);
        add(won>paid?Metric.WINS:won<paid?Metric.LOSSES:Metric.DRAWS,1);
        add(Metric.WAGERED,paid);
        add(Metric.PAID,won);
        if (won>paid) add(Metric.STREAK,1); else values[Metric.STREAK.ordinal()]=0;
        best(Metric.BEST_STREAK,get(Metric.STREAK));
        best(Metric.BEST_PROFIT,won-paid);
        best(Metric.BIGGEST_LOSS,paid-won);
        best(Metric.BIGGEST_BET,paid);
        best(Metric.BIGGEST_PAYOUT,won);
        best(Metric.BIGGEST_POT,(long)game.pot*scale);
        if (game.showdown && !game.folded[seat]) {
            add(Metric.SHOWDOWNS,1);
            if (won>0) add(Metric.SHOWDOWN_WINS,1);
            best(Metric.BEST_RANK,game.category(seat)+1);
        }
        boolean voluntary=false,raised=false,allIn=false;
        for (Action a:game.actions) if (a.seat==seat) {
            boolean raise=a.kind==4 || a.kind==9;
            if (a.kind==1) add(Metric.FOLDS,1);
            if (a.kind==2) add(Metric.CHECKS,1);
            if (a.kind==3 || a.kind==5) add(Metric.CALLS,1);
            if (raise) add(Metric.RAISES,1);
            if (a.kind==5 || a.kind==9) allIn=true;
            if (a.street==0 && (raise || a.kind==3 || a.kind==5)) {
                voluntary=true;
                raised|=raise;
            }
        }
        if (allIn) add(Metric.ALL_INS,1);
        if (voluntary) add(Metric.VPIP,1);
        if (raised) add(Metric.PFR,1);
    }
    private static String key(UUID id,boolean online) { return "pokerHistory."+id+(online?".money":".chips"); }

    static void record(Properties data,UUID id,Holdem game,int seat,int unit,long now,String labels) {
        if (!game.done || !game.seated[seat]) throw new IllegalArgumentException("Incomplete hand");
        String key=key(id,unit>0);
        var stats=decode(data.getProperty(key));
        stats.update(game,seat,Math.max(1,unit));
        data.setProperty(key,stats.encode());
        var actions=new StringJoiner(";");
        for (Action a:game.actions)
            actions.add(a.street+","+Math.floorMod(a.seat-seat,4)+","+a.kind+","+a.amount);
        // Reuse the exact visibility rules and relative seat order of the live table.
        String row=stats.get(Metric.HANDS)+"|"+now+"|"+unit+"|"+labels+"|"+game.snapshot(seat)+"|"+actions;
        data.setProperty(key+"."+((stats.get(Metric.HANDS)-1)%KEEP),row);
    }
    static String page(Properties data,UUID id,String request) {
        String[] args=request.split(" ");
        if (args.length!=3 || !args[1].matches("[01]") || !args[2].matches("[0-9]{1,2}")) return "h error";
        String key=key(id,args[1].equals("1"));
        var stats=decode(data.getProperty(key));
        long total=stats.get(Metric.HANDS);
        int kept=(int)Math.min(total,KEEP);
        int page=Math.min(Integer.parseInt(args[2]),Math.max(0,(kept-1)/PAGE));
        StringBuilder out=new StringBuilder("h "+args[1]+" "+page+" "+stats.encode());
        for (int i=page*PAGE;i<Math.min(kept,(page+1)*PAGE);i++)
            out.append((char)10).append(data.getProperty(key+"."+((total-1-i)%KEEP)));
        return out.toString();
    }
}
