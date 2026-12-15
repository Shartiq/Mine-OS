package pixelpc;

import java.util.*;

/** World exchange. Quantities are thousandths of a coin. Money is stored in hundredths of an EMR. */
public final class Bimine {
    private Bimine() {}
    public enum Coin {
        MTC("MineCoin",45862,10000), ETR("EtherOre",1398,180000),
        BMB("BiMine Block",436,350000), SOL("SolOre",56,1800000), DOG("DogeBlock",1,50000000);
        public final String title;
        public final long initial,depth;
        Coin(String title,long price,long lots) { this.title=title; initial=lots; depth=price*lots/1000; }

        // The bank is the counterparty. Round the reserve UP at both endpoints:
        // splitting an order or immediately reversing it cannot create EMR.
        // Old points carry only the reserve. New quote keys include the market multiplier.
        private static final long STRIDE=100_000_000;
        public long stock(long key) { return key%STRIDE; }
        private long factor(long key) { return key<STRIDE?10000:key/STRIDE; }
        private long reserve(long free,long bp) { return Math.ceilDiv(depth*initial*bp,free*10000); }
        public long quote(long key,long lots) {
            long free=stock(key),bp=factor(key);
            if (free<initial/10 || free>initial || lots>free-initial/10 || lots<free-initial) return 0;
            return reserve(free-lots,bp)-reserve(free,bp);
        }
        public double price(long key) { return 1000.0*depth*initial/stock(key)/stock(key)*factor(key)/10000; }
        // Minimum thousandths needed to credit a requested store amount.
        public long debit(long key,long held,long amount) {
            if (amount<=0 || held<=0 || -quote(key,-held)<amount) return 0;
            long lo=1,hi=held;
            while (lo<hi) {
                long mid=(lo+hi)/2;
                if (-quote(key,-mid)>=amount) hi=mid; else lo=mid+1;
            }
            return lo;
        }
    }

    private static long get(Properties data,String key,long fallback) {
        return Long.parseLong(data.getProperty(key,Long.toString(fallback)));
    }
    private static void put(Properties data,String key,long value) { data.setProperty(key,Long.toString(value)); }

    private static long key(Properties data,Coin c) {
        long bp=get(data,"bi.bp."+c,10000);
        return (bp==10000?0:bp*Coin.STRIDE)+get(data,"bi.free."+c,c.initial);
    }
    private static void append(Properties data,String field,String value,int limit,String fallback) {
        String past=data.getProperty(field,fallback);
        if (past.isEmpty()) { data.setProperty(field,value); return; }
        if (past.split(",").length>=limit) past=past.substring(past.indexOf(',')+1);
        data.setProperty(field,past+","+value);
    }
    private static void point(Properties data,Coin c,long now,long flow) {
        append(data,"bi.chart."+c,now+":"+key(data,c)+":"+flow,96,"0:"+c.initial+":0");
    }
    // A single shared timeline and sparse private position deltas. No per-player tick.
    private static void sample(Properties data,long now) {
        long seq=get(data,"bi.step",0)+1;
        put(data,"bi.step",seq);
        StringBuilder row=new StringBuilder(seq+":"+now);
        for (Coin c:Coin.values()) row.append(':').append(key(data,c));
        append(data,"bi.timeline",row.toString(),64,"");
    }

    // One world step per minute of running server time. Regimes last 6–18 steps.
    static void advance(Properties data,long now,java.util.random.RandomGenerator rng) {
        for (Coin c:Coin.values()) {
            int volatility=switch(c) { case MTC->12; case ETR->19; case BMB->15; case SOL->28; case DOG->44; };
            long bp=get(data,"bi.bp."+c,10000);
            long remaining=get(data,"bi.left."+c,0);
            long trend=get(data,"bi.trend."+c,0);
            if (remaining<=0) {
                remaining=rng.nextInt(6,19);
                trend=rng.nextInt(-1,2);
                put(data,"bi.trend."+c,trend);
            }
            put(data,"bi.left."+c,remaining-1);
            double noise=volatility*(rng.nextDouble()+rng.nextDouble()-1);
            long velocity=Math.round(.58*get(data,"bi.velocity."+c,0)+.42*trend*volatility+noise);
            put(data,"bi.velocity."+c,velocity);
            long shock=get(data,"bi.shock."+c,0);
            int jump=0;
            if (shock<=0) {
                if (data.containsKey("bi.shock."+c)) jump=(rng.nextBoolean()?1:-1)*volatility*rng.nextInt(8,15);
                shock=rng.nextInt(35,111);
            }
            put(data,"bi.shock."+c,shock-1);
            long move=Math.round(velocity+jump+(10000-bp)*.012);
            if (move==0) move=rng.nextBoolean()?1:-1;
            put(data,"bi.bp."+c,Math.clamp(bp+move,6000,15000));
            point(data,c,now,0);
        }
        sample(data,now);
    }

    public record Funding(String status,long revision,long balance,long[] keys,long[] quantities) {}

    static final class Account {
        private final Properties data;
        private final String who,store;
        private final long now;
        long bank;
        private long cash,revision;
        private boolean registered;
        Account(Properties data,UUID id,long bank,long now) {
            this.data=data;
            this.bank=bank;
            this.now=now;
            who="bi."+id+".";
            store="steamine."+id;
            registered=data.containsKey(who+"cash");
            cash=get(data,who+"cash",0);
            revision=get(data,who+"seq",0);
        }
        private long free(Coin coin) { return key(data,coin); }
        private long held(Coin coin) { return get(data,who+coin,0); }

        // action, account revision, coin index, expected free units, positive amount
        String apply(String request) { return apply(request,false); }
        private String apply(String request,boolean viaStore) {
            String[] a=request.split(" ",-1);
            if (a.length!=5) return "invalid";
            try {
                if (Long.parseLong(a[1])!=revision) return "stale";
                int index=Integer.parseInt(a[2]);
                if (index<0 || index>=Coin.values().length) return "invalid";
                Coin coin=Coin.values()[index];
                long amount=Long.parseLong(a[4]);
                if (amount<=0 || amount>MineBank.MAX) return "invalid";
                String op=a[0];
                if (!registered && !op.equals("open")) return "join";
                long delta=0;
                switch (op) {
                    case "open" -> {
                        if (registered) return "stale";
                        registered=true;
                        put(data,who+"start",get(data,"bi.step",0)+1);
                    }
                    case "in" -> {
                        if (amount>bank || cash+amount>MineBank.MAX) return "funds";
                        bank-=amount;
                        delta=amount;
                    }
                    case "privacy" -> {
                        if (amount>2) return "invalid";
                        put(data,who+"public",amount==2?1:0);
                    }
                    case "out" -> {
                        if (amount>cash) return "funds";
                        if (bank+amount>MineBank.MAX) return "limit";
                        bank+=amount;
                        delta=-amount;
                    }
                    case "buy","sell","redeem" -> {
                        if (op.equals("redeem") && !viaStore) return "invalid";
                        long f=free(coin);
                        if (Long.parseLong(a[3])!=f) return "stale";
                        long lots=op.equals("buy")?amount:-amount;
                        if (viaStore) {
                            lots=-coin.debit(f,held(coin),amount);
                            if (lots==0) return "coins";
                            if (get(data,store,0)+amount>MineBank.MAX) return "limit";
                        }
                        if (held(coin)+lots<0) return "coins";
                        delta=-coin.quote(f,lots);
                        if (delta==0) return "size";
                        if (cash+delta<0 || cash+delta-(viaStore?amount:0)>MineBank.MAX) return "funds";
                        put(data,who+coin,held(coin)+lots);
                        put(data,"bi.free."+coin,coin.stock(f)-lots);
                        put(data,who+"trades",get(data,who+"trades",0)+1);
                        put(data,who+"net",get(data,who+"net",0)+delta);
                        point(data,coin,now,-delta);
                        sample(data,now);
                        append(data,who+"positions",get(data,"bi.step",0)+":"+index+":"+lots,64,"");
                        if (viaStore) {
                            put(data,store,get(data,store,0)+amount);
                            delta-=amount; // fractional-lot excess stays in Bimine
                            op="redeem:"+amount;
                            amount=-lots;
                        }
                    }
                    default -> { return "invalid"; }
                }
                cash+=delta;
                put(data,who+"cash",cash);
                put(data,who+"seq",++revision);
                String log=data.getProperty(who+"log","");
                String entry=now+" "+op+" "+coin+" "+amount+" "+delta;
                data.setProperty(who+"log",entry+log.lines().limit(29).map(s->"\n"+s)
                    .collect(java.util.stream.Collectors.joining()));
                return "ok";
            } catch (NumberFormatException ignored) { return "invalid"; }
        }

        Funding funding(String status) {
            var coins=Coin.values();
            long[] keys=new long[coins.length],amounts=new long[coins.length];
            for (Coin c:coins) {
                keys[c.ordinal()]=free(c);
                amounts[c.ordinal()]=held(c);
            }
            return new Funding(registered?status:"join",revision,get(data,store,0),keys,amounts);
        }
        String store(int index,long amount,long seq,long expected) {
            return apply("redeem "+seq+" "+index+" "+expected+" "+amount,true);
        }
        String profile(String name,boolean own) {
            boolean visible=get(data,who+"public",0)==1;
            if (!registered || (!own && !visible)) return "hidden";
            long[] holdings=new long[Coin.values().length];
            var out=new StringBuilder("profile "+name+" "+own+" "+visible+" "+get(data,who+"net",0));
            for (Coin c:Coin.values()) {
                holdings[c.ordinal()]=held(c);
                out.append(" ").append(held(c)).append(":").append(-c.quote(free(c),-held(c)));
            }
            var moves=new HashMap<Long,String[]>();
            for (String line:data.getProperty(who+"positions","").split(",")) if (!line.isEmpty()) {
                String[] parts=line.split(":");
                moves.put(Long.parseLong(parts[0]),parts);
            }
            String[] history=data.getProperty("bi.timeline","").split(",");
            var points=new ArrayDeque<String>();
            for (int i=history.length-1;i>=0 && !history[i].isEmpty();i--) {
                String[] row=history[i].split(":");
                long step=Long.parseLong(row[0]);
                if (step<get(data,who+"start",0)) break;
                long value=0;
                for (Coin c:Coin.values()) value-=c.quote(Long.parseLong(row[2+c.ordinal()]),-holdings[c.ordinal()]);
                points.addFirst(row[1]+":"+value);
                var move=moves.get(step);
                if (move!=null) holdings[Integer.parseInt(move[1])]-=Long.parseLong(move[2]);
            }
            return out+"\n"+String.join(",",points);
        }

        String snapshot(String name,String status) {
            var out=new StringBuilder(status+" "+name+" "+bank+" "+cash+" "+revision+" "+registered
                +" "+get(data,who+"trades",0)+" "+get(data,who+"net",0)+" "+get(data,who+"public",0));
            for (Coin c:Coin.values()) out.append("\n").append(held(c)).append(" ")
                .append(data.getProperty("bi.chart."+c,"0:"+c.initial+":0"));
            return out+"\n"+data.getProperty(who+"log","");
        }
    }
}
