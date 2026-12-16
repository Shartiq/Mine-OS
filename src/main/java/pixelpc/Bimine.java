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

    // One step per 1,200 running ticks. Persist the regime and decaying corrections.
    static void advance(Properties data,long now,java.util.random.RandomGenerator rng) {
        long left=get(data,"bi.regimeLeft",0);
        String regime=data.getProperty("bi.regime","mixed");
        if (regime.equals("crash")) {
            regime="recovery";
            left=rng.nextInt(4,10);
        } else if (rng.nextDouble()<.011) {
            regime="crash";
            left=1;
        } else if (left<=0) {
            regime=switch(rng.nextInt(6)) {
                case 0 -> "bull";
                case 1 -> "bear";
                case 2 -> "sideways";
                default -> "mixed";
            };
            left=rng.nextInt(4,13);
        }
        data.setProperty("bi.regime",regime);
        put(data,"bi.regimeLeft",left-1);
        double crash=regime.equals("crash")?rng.nextDouble(.17,.33):0;
        for (Coin c:Coin.values()) {
            double risk=switch(c) { case MTC->.55; case BMB->.72; case ETR->.85; case SOL->1.12; case DOG->1.4; };
            long bp=get(data,"bi.bp."+c,10000);
            long remaining=get(data,"bi.left."+c,0),trend=get(data,"bi.trend."+c,0);
            if (remaining<=0) {
                remaining=rng.nextInt(4,13);
                trend=rng.nextInt(-1,2);
                put(data,"bi.trend."+c,trend);
            }
            put(data,"bi.left."+c,remaining-1);
            double bias=switch(regime) {
                case "bull","recovery" -> .72;
                case "bear" -> -.72;
                case "sideways" -> 0;
                default -> trend*.39;
            };
            double sign=rng.nextDouble()<(1+bias)/2?1:-1;
            double drift=get(data,"bi.revert."+c,0)/1e6;
            double move=sign*rng.nextDouble(.002,.014)*risk;
            boolean flat=regime.equals("sideways");
            double roll=rng.nextDouble()/(risk*(flat?.32:1));
            if (crash>0) move=-crash*(.65+.36*risk);
            else if (roll<.004) move=sign*rng.nextDouble(.35,.60);
            else if (roll<.026) move=sign*rng.nextDouble(.15,.35);
            else if (roll<.106) move=sign*rng.nextDouble(.05,.15);
            else if (roll<.29) move=sign*rng.nextDouble(.02,.05);
            else if (flat) move*=.45;
            // Relative returns with a soft pull towards the reference level.
            double pull=Math.clamp(Math.log(10000.0/bp)*.024,-.024,.024);
            double change=Math.clamp(move+drift+pull,-.60,.60);
            long next=Math.clamp(Math.round(bp*(1+change)),1800,42000);
            if (next==bp) next+=bp>10000?-1:1;
            double actual=(double)next/bp-1;
            double correction=drift*.7-(Math.abs(actual)>=.05?.122*actual:0);
            put(data,"bi.revert."+c,Math.round(1e6*Math.clamp(correction,-.07,.07)));
            put(data,"bi.bp."+c,next);
            data.setProperty("bi.event."+c,actual>=.15?"pump":actual<=-.15?"dump":regime);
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

        // Cost in millionths of a cent. A partial exit leaves the same average entry price.
        private static final long SCALE=1_000_000;
        private static long remainingCost(long cost,long old,long lots,long paid) {
            if (old+lots==0) return 0;
            if (cost<0) return -1;
            if (lots>0) return cost+paid*SCALE;
            return java.math.BigDecimal.valueOf(cost).multiply(java.math.BigDecimal.valueOf(old+lots))
                .divide(java.math.BigDecimal.valueOf(old),0,java.math.RoundingMode.HALF_UP).longValueExact();
        }
        private long basis(Coin c) {
            if (held(c)==0) return 0;
            String field=who+"basis."+c;
            if (data.containsKey(field)) return get(data,field,-1);
            // Walk backwards to the most recent flat position. Older entries may have expired.
            var entries=new ArrayDeque<String[]>();
            long balance=held(c);
            for (String line:data.getProperty(who+"log","").lines().toList()) {
                String[] row=line.split(" ");
                if (!row[2].equals(c.name())) continue;
                if (!(row[1].equals("buy") || row[1].equals("sell") || row[1].startsWith("redeem:"))) continue;
                entries.addFirst(row);
                balance-=Long.parseLong(row[3])*(row[1].equals("buy")?1:-1);
                if (balance==0) break;
            }
            if (balance!=0) return -1;
            long cost=0;
            for (String[] row:entries) {
                long lots=Long.parseLong(row[3])*(row[1].equals("buy")?1:-1);
                cost=remainingCost(cost,balance,lots,-Long.parseLong(row[4]));
                balance+=lots;
            }
            return cost;
        }

        private long affordable(Coin coin,long budget) {
            long key=free(coin),lo=0,hi=coin.stock(key)-coin.initial/10;
            while (lo<hi) {
                long mid=(lo+hi+1)/2;
                if (coin.quote(key,mid)<=budget) lo=mid;
                else hi=mid-1;
            }
            return coin.quote(key,lo)>0?lo:0;
        }

        // Private snapshot only. Public profiles never receive cash or order limits.
        private String analytics() {
            long invested=0,value=0;
            boolean known=true;
            var rows=new StringBuilder();
            for (Coin c:Coin.values()) {
                long lots=held(c),key=free(c),scaled=basis(c);
                long cost=scaled<0?-1:Math.round((double)scaled/SCALE);
                long worth=-c.quote(key,-lots);
                known&=cost>=0;
                invested+=cost;
                value+=worth;
                rows.append(" ").append(cost).append(':').append(worth).append(':')
                    .append(scaled<=0?0:Math.round((double)scaled*1000/lots)).append(':')
                    .append(Math.round(c.price(key)*SCALE)).append(':').append(worth-cost).append(':')
                    .append(scaled<=0?0:Math.round((worth*(double)SCALE/scaled-1)*10000)).append(':')
                    .append(data.getProperty("bi.event."+c,"mixed"));
                for (int divisor:new int[]{4,2,1}) rows.append(':').append(affordable(c,cash/divisor));
                for (int divisor:new int[]{4,2,1}) {
                    long part=lots/divisor;
                    rows.append(':').append(c.quote(key,-part)<0?part:0);
                }
            }
            long total=get(data,who+"net",0)+value;
            return " "+(known?invested:-1)+":"+value+":"+total+":"+(total-value+invested)+":"+(value-invested)
                +":"+(cash+value)+":"+data.getProperty("bi.regime","mixed")+rows;
        }

        // action, account revision, coin index, expected free units, positive amount
        String apply(String request) {
            if (request.equals("mail")) {
                if (registered) return "sync";
                request="open 0 0 0 1";
            }
            return apply(request,false);
        }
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
                        put(data,who+"basis."+coin,remainingCost(basis(coin),held(coin),lots,-delta));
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
                for (Coin c:Coin.values()) if (held(c)>0 && !data.containsKey(who+"basis."+c))
                    put(data,who+"basis."+c,basis(c));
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
                +" "+get(data,who+"trades",0)+" "+get(data,who+"net",0)+" "+get(data,who+"public",0)+analytics());
            for (Coin c:Coin.values()) out.append("\n").append(held(c)).append(" ")
                .append(data.getProperty("bi.chart."+c,"0:"+c.initial+":0"));
            return out+"\n"+data.getProperty(who+"log","");
        }
    }
}
