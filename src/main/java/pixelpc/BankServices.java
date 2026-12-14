package pixelpc;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import pixelpc.BankRules.*;

// Changes are staged on a private copy and committed with the wallet and history.
final class BankServices {
    private final UUID id;
    private final long now;
    private final Properties data;
    long delta;
    String history;
    boolean changed;

    BankServices(Properties data,UUID id,long now) {
        this.data=data;
        this.id=id;
        this.now=now;
    }
    private long get(String key) { return Long.parseLong(data.getProperty(key+"."+id,"0")); }
    private void put(String key,long n) {
        data.setProperty(key+"."+id,Long.toString(n));
        changed=true;
    }
    long count(Career role) { return get("skill."+role); }
    void promote(Career role) { put("skill."+role,count(role)+1); }

    CloudPlan plan() { return CloudPlan.of(Math.toIntExact(get("cloud"))); }

    String snapshot() {
        var out=new StringJoiner(" ");
        for (String key:List.of("savings","term")) out.add(""+get(key));
        out.add(""+Math.max(0,get("maturity")-now));
        for (int i=0;i<2;i++) {
            out.add(""+get("card"+i)).add(""+get("frozen"+i)).add(""+get("limit"+i));
        }
        for (var product:Product.values()) out.add(""+get("owned."+product));
        for (var role:Career.values()) out.add(""+count(role));
        return out.toString();
    }

    String apply(String[] args,long balance) {
        String action=args[0];
        history=action;
        if (action.equals("cloud") && args.length==3 && args[2].matches("[1-3]")) {
            var target=CloudPlan.of(Integer.parseInt(args[2]));
            int price=target.price-plan().price;
            if (price<=0) return "owned";
            if (price>balance) return "funds";
            put("cloud",target.ordinal());
            history="cloud"+target.ordinal();
            delta=-price;
        } else if (action.equals("card") && args.length==4 && args[2].matches("[01]")) {
            String slot=args[2];
            String card="card"+slot,lock="frozen"+slot,limit="limit"+slot;
            if (get(card)==0) {
                if (!args[3].equals("issue")) return "noCard";
                int suffix=ThreadLocalRandom.current().nextInt(1000,10000);
                if (suffix==get("card"+(1-Integer.parseInt(slot)))) suffix=suffix==9999?1000:suffix+1;
                put(card,suffix);
                put(limit,2000);
            } else if (args[3].equals("freeze")) put(lock,1-get(lock));
            else if (args[3].equals("limit")) put(limit,BankRules.nextLimit(get(limit)));
            else return "invalid";
        } else if (action.equals("pay") && args.length==4 && args[2].matches("[01]")) {
            String slot=args[2];
            Product item;
            try { item=Product.valueOf(args[3]); }
            catch (IllegalArgumentException bad) { return "invalid"; }
            if (get("owned."+item)!=0) return "owned";
            if (get("card"+slot)==0) return "noCard";
            if (get("frozen"+slot)!=0) return "locked";
            if (item.price>get("limit"+slot)) return "cardLimit";
            if (item.price>balance) return "funds";
            put("owned."+item,1);
            history=item.name();
            delta=-item.price;
        } else if (action.equals("redeem") && args.length==2) {
            long principal=get("term");
            if (principal==0 || now<get("maturity")) return "wait";
            delta=principal+BankRules.interest(principal);
            put("term",0);
            put("maturity",0);
        } else if (args.length==3 && args[2].matches("[1-9][0-9]{0,9}")) {
            long amount=Long.parseLong(args[2]);
            if (action.equals("withdraw")) {
                if (amount>get("savings")) return "funds";
                delta=amount;
                put("savings",get("savings")-amount);
            } else if (action.equals("deposit")) {
                if (amount>balance) return "funds";
                if (amount>MineBank.MAX-get("savings")) return "limit";
                delta=-amount;
                put("savings",get("savings")+amount);
            } else if (action.equals("term")) {
                if (get("term")!=0) return "wait";
                if (amount<100) return "minimum";
                if (amount>balance) return "funds";
                if (amount+BankRules.interest(amount)>MineBank.MAX) return "limit";
                delta=-amount;
                put("term",amount);
                put("maturity",now+86400);
            } else return "invalid";
        } else return "invalid";
        return "done";
    }
}
