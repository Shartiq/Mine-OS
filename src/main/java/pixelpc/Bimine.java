package pixelpc;

import java.util.*;

/** World exchange. Quantities are thousandths of a coin. Transfers are whole EMR. */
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
        private long reserve(long free) { return Math.ceilDiv(depth*initial,free); }
        public long quote(long free,long lots) {
            if (free<initial/10 || free>initial || lots>free-initial/10 || lots<free-initial) return 0;
            return reserve(free-lots)-reserve(free);
        }
        public double price(long free) { return 1000.0*depth*initial/free/free; }
    }

    private static long get(Properties data,String key,long fallback) {
        return Long.parseLong(data.getProperty(key,Long.toString(fallback)));
    }
    private static void put(Properties data,String key,long value) { data.setProperty(key,Long.toString(value)); }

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
        private long free(Coin coin) { return get(data,"bi.free."+coin,coin.initial); }
        private long held(Coin coin) { return get(data,who+coin,0); }

        // action, account revision, coin index, expected free units, positive amount
        String apply(String request) {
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
                    }
                    case "in" -> {
                        if (amount>bank || cash+amount>MineBank.MAX) return "funds";
                        bank-=amount;
                        delta=amount;
                    }
                    case "out","store" -> {
                        if (amount>cash) return "funds";
                        if (op.equals("store")) {
                            String key=store;
                            long credit=get(data,key,0);
                            if (credit+amount>MineBank.MAX) return "limit";
                            put(data,key,credit+amount);
                        } else {
                            if (bank+amount>MineBank.MAX) return "limit";
                            bank+=amount;
                        }
                        delta=-amount;
                    }
                    case "buy","sell" -> {
                        long f=free(coin);
                        if (Long.parseLong(a[3])!=f) return "stale";
                        long lots=op.equals("buy")?amount:-amount;
                        if (held(coin)+lots<0) return "coins";
                        delta=-coin.quote(f,lots);
                        if (delta==0) return "size";
                        if (cash+delta<0 || cash+delta>MineBank.MAX) return "funds";
                        put(data,who+coin,held(coin)+lots);
                        put(data,"bi.free."+coin,f-lots);
                        put(data,who+"trades",get(data,who+"trades",0)+1);
                        put(data,who+"net",get(data,who+"net",0)+delta);
                        String key="bi.chart."+coin;
                        String past=data.getProperty(key,"0:"+coin.initial+":0");
                        String[] points=past.split(",");
                        if (points.length>=96) past=past.substring(past.indexOf(',')+1);
                        data.setProperty(key,past+","+now+":"+(f-lots)+":"+(-delta));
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

        String snapshot(String name,String status) {
            var out=new StringBuilder(status+" "+name+" "+bank+" "+cash+" "+revision+" "+registered
                +" "+get(data,who+"trades",0)+" "+get(data,who+"net",0));
            for (Coin c:Coin.values()) out.append("\n").append(held(c)).append(" ")
                .append(data.getProperty("bi.chart."+c,"0:"+c.initial+":0"));
            return out+"\n"+data.getProperty(who+"log","");
        }
    }
}
