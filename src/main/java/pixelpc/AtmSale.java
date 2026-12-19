package pixelpc;

import java.io.IOException;
import java.util.UUID;
import java.util.function.IntSupplier;

record AtmSale(int slot,String item,int count,long amount) {
    static AtmSale parse(String[] args,long sequence) {
        if (args.length==5 && args[0].equals(Long.toString(sequence)) && args[1].equals("buy")
                && args[3].matches("[1-9][0-9]?")) {
            int count=Integer.parseInt(args[3]);
            try {
                long price=AtmPrices.cost(args[2],count);
                return Long.toString(price).equals(args[4])?new AtmSale(-1,args[2],count,price):null;
            } catch (IllegalArgumentException bad) { return null; }
        }
        if (args.length!=5 || !args[0].equals(Long.toString(sequence))
                || !args[1].matches("[0-9]{1,2}") || !args[3].matches("[1-9][0-9]?")
                || !AtmPrices.ITEMS.containsKey(args[2])) return null;
        int slot=Integer.parseInt(args[1]),count=Integer.parseInt(args[3]);
        if (slot>=36 || count>64) return null;
        long amount=AtmPrices.total(args[2],count);
        return Long.toString(amount).equals(args[4])?new AtmSale(slot,args[2],count,amount):null;
    }

    boolean buying() { return slot==-1; }

    long settle(MineIdStore store,UUID account,IntSupplier move,Runnable restore) throws IOException {
        long balance=-1;
        try {
            if (move.getAsInt()!=count) throw new IOException("Incomplete inventory exchange");
            balance=buying()?store.purchaseResource(account,item,count):store.exchange(account,item,count);
            return balance;
        } finally {
            if (balance<0) restore.run();
        }
    }
}
