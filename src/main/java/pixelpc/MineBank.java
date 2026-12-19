package pixelpc;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Function;
import java.util.zip.CRC32;

// Confined to the MineID worker. A single replacement commits both sides of a transfer.
final class MineBank implements PokerRooms.Ledger {
    static final long DAILY=1000, MAX=9_999_999_999L;
    private final Path dir,file;
    private Properties saved;
    private final Map<UUID,Integer> tasks=new HashMap<>();

    record User(UUID id,String name) {}
    record Result(String message,GameLibrary wallet,UUID recipient,GameLibrary credited,CloudPlan plan) {}

    private final java.util.function.DoubleSupplier crashRoll;

    MineBank(Path dir) { this(dir,new java.security.SecureRandom()::nextDouble); }

    MineBank(Path dir,java.util.function.DoubleSupplier crashRoll) {
        this.crashRoll=crashRoll;
        this.dir=dir;
        file=dir.resolve("bank.dat");
    }

    private Properties read() throws IOException {
        if (saved!=null) return saved;
        var data=new Properties();
        if (!Files.notExists(file)) {
            try (var in=new DataInputStream(Files.newInputStream(file))) {
                long checksum=in.readLong();
                byte[] bytes=in.readAllBytes();
                var crc=new CRC32();
                crc.update(bytes);
                if (checksum!=crc.getValue()) throw new IOException("Invalid MineBank checksum");
                data.load(new ByteArrayInputStream(bytes));
                if (!"1".equals(data.getProperty("version"))) throw new IOException("Unknown MineBank version");
            }
        }
        // Tables live only in the world worker. Any reservation on cold load
        // belonged to an interrupted hand. Restore every seat in one commit.
        boolean recovered=false;
        for (String key:data.stringPropertyNames()) if (key.startsWith("pokerHold.")) {
            UUID id=UUID.fromString(key.substring("pokerHold.".length()));
            long amount=number(data,key);
            if (amount<=0) throw new IOException("Invalid poker reservation");
            pokerBalance(data,id,Math.addExact(number(data,"dime."+id),amount));
            data.remove(key);
            recovered=true;
        }
        if (recovered) commit(data);
        else saved=data;
        return data;
    }

    private void commit(Properties data) throws IOException {
        data.setProperty("version","1");
        String record=null;
        Path archive=dir.resolve("bimine-prices.csv");
        long offset=0;
        if (saved!=null && number(data,"bi.step")>number(saved,"bi.step")) {
            String timeline=data.getProperty("bi.timeline");
            record=timeline.substring(timeline.lastIndexOf(',')+1).replace(':',',')+"\n";
            if (Files.exists(archive)) offset=Math.min(Files.size(archive),number(saved,"bi.archiveBytes"));
            data.setProperty("bi.archiveBytes",Long.toString(offset+record.length()));
        }
        var buffer=new ByteArrayOutputStream();
        data.store(buffer,"MineBank");
        byte[] bytes=buffer.toByteArray();
        var crc=new CRC32();
        crc.update(bytes);
        Files.createDirectories(dir);
        var tmp=Files.createTempFile(dir,"bank-",".tmp");
        try {
            try (var out=new DataOutputStream(Files.newOutputStream(tmp))) {
                out.writeLong(crc.getValue());
                out.write(bytes);
            }
            // The committed offset makes any interrupted append disposable on retry.
            if (record!=null) {
                try (var journal=new RandomAccessFile(archive.toFile(),"rw")) {
                    journal.setLength(offset);
                    journal.seek(offset);
                    journal.writeBytes(record);
                    journal.getFD().sync();
                }
            }
            Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            saved=data;
        } finally { Files.deleteIfExists(tmp); }
    }

    private static long number(Properties data,String key) {
        return Long.parseLong(data.getProperty(key,"0"));
    }

    private GameLibrary wallet(Properties data,UUID id) throws IOException {
        String value=data.getProperty("wallet."+id);
        return value==null?GameLibrary.legacy(dir.resolve("libraries"),id):GameLibrary.decode(value);
    }

    synchronized GameLibrary library(UUID id,boolean claim) throws IOException {
        var data=read();
        var before=wallet(data,id);
        var after=claim?before.purchase(GameLibrary.MINE_PRICE):before;
        if (!before.equals(after)) {
            var next=(Properties)data.clone();
            next.setProperty("wallet."+id,after.encode());
            if (after.balance()!=before.balance())
                record(next,id,System.currentTimeMillis()/1000,"game","Steamine",after.balance()-before.balance());
            commit(next);
        }
        return after;
    }

    // Store credit is separate from the main wallet, but shares its atomic file commit.
    synchronized long steamine(UUID id,long delta) throws IOException {
        var data=read();
        String key="steamine."+id;
        long before=number(data,key);
        if (delta==0) return before;
        if (delta< -before || delta>MAX-before) return -1;
        var next=(Properties)data.clone();
        next.setProperty(key,Long.toString(before+delta));
        commit(next);
        return before+delta;
    }

    record Funding(GameLibrary bank,long credit,long revision,String status) {}
    synchronized Funding fund(UUID id,long amount,long revision) throws IOException {
        var data=read();
        var before=wallet(data,id);
        long credit=number(data,"steamine."+id), rev=number(data,"rev."+id);
        if (amount==0 && revision==-1) return new Funding(before,credit,rev,"");
        if (revision!=rev) return new Funding(before,credit,rev,"changed");
        if (amount<=0 || amount>MAX-credit) return new Funding(before,credit,rev,"invalidSum");
        if (amount>before.balance()) return new Funding(before,credit,rev,"bankLow");
        var after=new GameLibrary(before.balance()-amount,before.mine());
        var next=(Properties)data.clone();
        next.setProperty("wallet."+id,after.encode());
        next.setProperty("steamine."+id,Long.toString(credit+amount));
        record(next,id,System.currentTimeMillis()/1000,"topup","Steamine",-amount);
        commit(next);
        return new Funding(after,credit+amount,rev+1,"funded");
    }

    // Inventory exchanges run on the server thread. Serialize them with worker updates.
    static long grantAmount(String input) {
        if (!input.matches("[0-9]{1,8}(\\.[0-9]{1,2})?")) return 0;
        return new java.math.BigDecimal(input).movePointRight(2).longValueExact();
    }

    synchronized GameLibrary grant(UUID id,long amount) throws IOException {
        if (amount<=0 || amount>MAX) return null;
        var data=read();
        var before=wallet(data,id);
        if (amount>MAX-before.balance()) return null;
        var after=new GameLibrary(before.balance()+amount,before.mine());
        var next=(Properties)data.clone();
        next.setProperty("wallet."+id,after.encode());
        record(next,id,System.currentTimeMillis()/1000,"adminGrant","-",amount);
        commit(next);
        return after;
    }

    synchronized long exchange(UUID id,String item,int count) throws IOException {
        return resourceExchange(id,item,count,false);
    }
    synchronized long resourceExchange(UUID id,String item,int count,boolean buying) throws IOException {
        long amount=buying?-AtmPrices.cost(item,count):AtmPrices.total(item,count);
        var data=read();
        var before=wallet(data,id);
        if (amount>MAX-before.balance() || amount < -before.balance()) return -1;
        var after=new GameLibrary(before.balance()+amount,before.mine());
        var next=(Properties)data.clone();
        next.setProperty("wallet."+id,after.encode());
        record(next,id,System.currentTimeMillis()/1000,"atm",item+":"+count,amount);
        commit(next);
        return after.balance();
    }

    private static void pokerBalance(Properties data,UUID id,long value) {
        data.setProperty("dime."+id,Long.toString(value));
        data.setProperty("rev."+id,Long.toString(number(data,"rev."+id)+1));
    }
    public synchronized long available(UUID id) throws IOException {
        return number(read(),"dime."+id);
    }
    public synchronized boolean reserve(List<UUID> ids,int unit) throws IOException {
        if (ids.size()<2 || ids.size()>4 || new HashSet<>(ids).size()!=ids.size()
                || unit!=1 && unit!=10 && unit!=100) return false;
        var next=(Properties)read().clone();
        long entry=1000L*unit;
        for (UUID id:ids) {
            long balance=number(next,"dime."+id);
            if (balance<entry || balance>Long.MAX_VALUE-entry*(ids.size()-1)
                    || next.containsKey("pokerHold."+id) || next.containsKey("bj."+id)
                    || next.containsKey("crash."+id)) return false;
            pokerBalance(next,id,balance-entry);
            next.setProperty("pokerHold."+id,""+entry);
        }
        commit(next);
        return true;
    }
    synchronized String pokerHistory(UUID id,String request) throws IOException {
        return PokerHistory.page(read(),id,request);
    }
    synchronized void practiceHand(UUID id,Holdem game) throws IOException {
        var next=(Properties)read().clone();
        PokerHistory.record(next,id,game,0,0,System.currentTimeMillis(),"You,Nova,Atlas,Jade");
        commit(next);
    }
    public synchronized void settle(List<UUID> ids,int unit,Holdem game,long now,List<String> labels) throws IOException {
        if (!game.done || Arrays.stream(game.stack).sum()!=1000*ids.size())
            throw new IOException("Unbalanced poker hand");
        var next=(Properties)read().clone();
        for (int i=0;i<ids.size();i++) {
            UUID id=ids.get(i);
            String key="pokerHold."+id;
            if (number(next,key)!=1000L*unit || game.stack[i]<0 || game.stack[i]!=1000-game.paid[i]+game.award[i])
                throw new IOException("Invalid poker settlement");
            next.remove(key);
            long delta=(game.stack[i]-1000L)*unit;
            long balance=Math.addExact(number(next,"dime."+id),game.stack[i]*(long)unit);
            pokerBalance(next,id,balance);
            PokerHistory.record(next,id,game,i,unit,now,labels.get(i));
            appendDime(next,"dimeHistory."+id,now/1000+" "+delta+" "+balance+" "+(game.paid[i]*unit)+" poker "+game.hand);
        }
        commit(next);
    }

    record DimeResult(String message,GameLibrary debit) {}

    // One atomic replacement covers both wallets, both journals and the replay guard.
    DimeResult dime(UUID id,String request,long now) throws IOException {
        return dimeAt(id,request,now*1000);
    }

    synchronized DimeResult dimeAt(UUID id,String request,long millis) throws IOException {
        if (request.equals("profile")) {
            // Settle an expired Crash first. Return a consistent wallet and profile snapshot.
            var sync=dimeAt(id,"sync",millis);
            var stats=DimeStats.read(read(),"dimeHistory."+id);
            return new DimeResult("profile\n"+stats.encode()+"\n--\n"+sync.message(),null);
        }
        long now=millis/1000;
        Properties data=read();
        String key="dime."+id, journal="dimeHistory."+id;
        GameLibrary main=wallet(data,id), debit=null;
        long balance=number(data,key), rev=number(data,"rev."+id);
        if (data.containsKey("pokerHold."+id))
            return new DimeResult("pLocked "+rev+" "+main.balance()+" "+balance+"\n"+data.getProperty(journal,""),null);
        String status="ok", active="crash."+id;
        if (data.containsKey(active)) {
            Crash.Round round=Crash.Round.decode(data.getProperty(active));
            int outcome=round.finish(millis,request.equals("take "+round.id()));
            if (outcome==0) {
                String flight=round.id()+" "+round.elapsed(millis)+" "+round.stake();
                if (request.equals("watch "+round.id())) return new DimeResult("flight "+flight,null);
                return new DimeResult("active "+rev+" "+main.balance()+" "+balance+" "+flight+"\n"+data.getProperty(journal,""),null);
            }
            // Resolve the old round only, even if this request tried to open a new one.
            long paid=Crash.payout(round.stake(),Math.max(outcome,0));
            balance+=paid;
            var next=(Properties)data.clone();
            next.remove(active);
            next.setProperty(key,Long.toString(balance));
            next.setProperty("rev."+id,Long.toString(++rev));
            String row=now+" "+(paid-round.stake())+" "+balance+" "+round.stake()+" crash "+outcome+" "+Math.min(round.stop(),round.cap());
            appendDime(next,journal,row);
            commit(next);
            data=next;
            status=outcome<0?"bust":"cashed";
        } else if (data.containsKey("bj."+id) || request.startsWith("deal ") || request.startsWith("hit ")
                || request.startsWith("double ") || request.startsWith("stand ")) {
            return blackjack(id,request,now,data,main.balance(),balance,rev);
        } else if (request.startsWith("wheel ")) {
            String[] args=request.split(" ",3);
            if (args.length!=3) status="invalid";
            else if (!args[1].equals(Long.toString(rev))) status="stale";
            else {
                Roulette.Result spin=null;
                try { spin=Roulette.settle(args[2],balance); }
                catch (ArithmeticException tooLarge) { status="limit"; }
                catch (IllegalArgumentException rejected) { status=rejected.getMessage(); }
                if (spin!=null) {
                    long delta=spin.paid()-spin.stake();
                    balance+=delta;
                    var next=(Properties)data.clone();
                    appendDime(next,journal,now+" "+delta+" "+balance+" "+spin.stake()+" wheel "+spin.number());
                    next.setProperty(key,Long.toString(balance));
                    next.setProperty("rev."+id,Long.toString(++rev));
                    commit(next);
                    data=next;
                    status="rolled";
                }
            }
        } else if (!request.equals("sync") && !request.startsWith("watch ")) {
            String[] parts=request.split(" ",-1);
            boolean variant=parts.length==4 && parts[0].equals("spin") && parts[3].matches("[345]");
            boolean spin=variant || parts.length==3 && parts[0].equals("spin");
            int width=variant?Integer.parseInt(parts[3]):3;
            boolean launch=parts.length==3 && parts[0].equals("launch");
            boolean drop=parts.length==5 && parts[0].equals("drop")
                && parts[3].matches("8|10|12") && parts[4].matches("[012]");
            boolean game=launch || spin || drop;
            boolean withdraw=parts.length==3 && parts[0].equals("withdraw");
            int start=game || withdraw?1:0;
            if (parts.length!=(drop?5:variant?4:start+2) || !parts[start+1].matches(game?"[1-9][0-9]{0,17}":"[1-9][0-9]{0,9}")) status="invalid";
            else if (!parts[start].equals(Long.toString(rev))) status="stale";
            else {
                long amount=Long.parseLong(parts[start+1]);
                Plinko board=drop?new Plinko(Integer.parseInt(parts[3]),Integer.parseInt(parts[4]),0):null;
                int gain=drop?board.factor(0)/10-1:launch?Crash.MAX/100-1:spin?Slots.payouts(width).getLast()-1:1;
                if (withdraw && amount>balance) status="shortfall";
                else if (withdraw && amount>MAX-main.balance()) status="bankLimit";
                else if (game && amount>balance) status="low";
                else if (!game && !withdraw && amount>main.balance()) status="funds";
                // Check the largest possible payout before drawing, so no outcome is discarded.
                else if (!withdraw && amount>(Long.MAX_VALUE-balance)/gain) status="limit";
                else {
                    Properties next=(Properties)data.clone();
                    if (launch) {
                        var round=new Crash.Round(++rev,millis,amount,Crash.stop(crashRoll.getAsDouble()));
                        balance-=amount;
                        next.setProperty(active,round.encode());
                        next.setProperty(key,Long.toString(balance));
                        next.setProperty("rev."+id,Long.toString(rev));
                        commit(next);
                        return new DimeResult("active "+rev+" "+main.balance()+" "+balance+" "+round.id()+" 0 "+amount+"\n"+data.getProperty(journal,""),null);
                    }
                    String row;
                    if (drop) {
                        Plinko result=board.drop();
                        long delta=result.payout(amount)-amount;
                        balance+=delta;
                        row=now+" "+delta+" "+balance+" "+amount+" plinko "+result.rows()+" "+result.risk()+" "+result.path();
                        next.setProperty("rev."+id,Long.toString(rev+1));
                        status="dropped";
                    } else if (spin) {
                        Slots result=Slots.spin(width);
                        long delta=amount*(result.multiplier()-1);
                        balance+=delta;
                        row=now+" "+delta+" "+balance+" "+amount+" "+result.code();
                        next.setProperty("rev."+id,Long.toString(rev+1));
                        status="spun";
                    } else {
                        long delta=withdraw?-amount:amount;
                        balance+=delta;
                        debit=main=new GameLibrary(main.balance()-delta,main.mine());
                        next.setProperty("wallet."+id,main.encode());
                        record(next,id,now,"dime","Dime",-delta);
                        row=now+" "+delta+" "+balance;
                        status=withdraw?"withdrawn":"done";
                    }
                    next.setProperty(key,Long.toString(balance));
                    appendDime(next,journal,row);
                    commit(next);
                    data=next;
                    rev++;
                }
            }
        }
        return new DimeResult(status+" "+rev+" "+main.balance()+" "+balance+"\n"+data.getProperty(journal,""),debit);
    }

    private DimeResult blackjack(UUID id,String request,long now,Properties data,long bank,long balance,long rev) throws IOException {
        String key="bj."+id, journal="dimeHistory."+id;
        String[] args=request.split(" ",-1);
        String action=args[0],status="ok";
        Blackjack.Hand hand=data.containsKey(key)?Blackjack.Hand.load(data.getProperty(key)):null;
        boolean changed=false;
        if (request.equals("sync") || request.startsWith("watch ")) {
            // Reopening a table never draws a new card.
        } else if (args.length<2 || !args[1].equals(Long.toString(rev))) status="stale";
        else if (hand==null) {
            if (!action.equals("deal") || args.length!=3 || !args[2].matches("[1-9][0-9]{0,17}")) status="invalid";
            else {
                long stake=Long.parseLong(args[2]);
                if (stake>balance) status="low";
                else if (stake+stake/2>Long.MAX_VALUE-balance) status="limit";
                else {
                    hand=Blackjack.Hand.deal(stake,Blackjack.shuffle());
                    balance-=stake;
                    changed=true;
                }
            }
        } else if (args.length!=2 || !(action.equals("hit") || action.equals("stand") || action.equals("double"))) status="bjActive";
        else if (action.equals("double") && hand.player().length()!=2) status="invalid";
        else if (action.equals("double") && hand.stake()>balance) status="low";
        else if (action.equals("double") && hand.stake()*3>Long.MAX_VALUE-balance) status="limit";
        else {
            if (action.equals("double")) balance-=hand.stake();
            hand=hand.play(action);
            changed=true;
        }
        if (changed) {
            var next=(Properties)data.clone();
            if (hand.outcome().equals("turn")) {
                next.setProperty(key,hand.save());
                status="dealt";
            } else {
                next.remove(key);
                long paid=hand.payout();
                balance+=paid;
                appendDime(next,journal,now+" "+(paid-hand.stake())+" "+balance+" "+hand.stake()
                    +" bj "+hand.player()+" "+hand.dealer()+" "+hand.outcome());
                status="settled";
            }
            next.setProperty("dime."+id,Long.toString(balance));
            next.setProperty("rev."+id,Long.toString(++rev));
            commit(next);
            data=next;
        }
        // Never send the dealer hole card or the remaining deck during a hand.
        String open=data.containsKey(key)?" bj "+hand.stake()+" "+hand.player()+" "+hand.dealer().charAt(0):"";
        return new DimeResult(status+" "+rev+" "+bank+" "+balance+open+"\n"+data.getProperty(journal,""),null);
    }

    private static void appendDime(Properties data,String journal,String row) {
        DimeStats.record(data,journal,row);
        String previous=data.getProperty(journal,"").lines().limit(49)
            .collect(java.util.stream.Collectors.joining("\n"));
        data.setProperty(journal,row+(previous.isEmpty()?"":"\n"+previous));
    }

    private static void record(Properties data,UUID id,long now,String type,String peer,long delta) {
        String key="history."+id;
        String row=now+" "+type+" "+peer+" "+delta;
        String history=data.getProperty(key,"");
        data.setProperty(key,row+history.lines().limit(49).map(s->"\n"+s).collect(java.util.stream.Collectors.joining()));
        data.setProperty("rev."+id,Long.toString(number(data,"rev."+id)+1));
    }

    synchronized void market(long now,java.util.random.RandomGenerator rng) throws IOException {
        var next=(Properties)read().clone();
        Bimine.advance(next,now,rng);
        commit(next);
    }

    synchronized String profile(UUID requester,User target) throws IOException {
        if (target==null) return "hidden";
        return new Bimine.Account(read(),target.id(),0,0).profile(target.name(),requester.equals(target.id()));
    }

    synchronized Bimine.Funding coinFund(UUID id,int coin,long amount,long seq,long key) throws IOException {
        var next=amount==0?read():(Properties)read().clone();
        var account=new Bimine.Account(next,id,0,System.currentTimeMillis()/1000);
        String status=amount==0?"sync":account.store(coin,amount,seq,key);
        if (status.equals("ok")) commit(next);
        return account.funding(status);
    }

    synchronized Result bimine(User user,String request,long now) throws IOException {
        var data=read();
        UUID id=user.id();
        var wallet=wallet(data,id);
        boolean sync=request.equals("sync");
        var next=sync?data:(Properties)data.clone();
        var account=new Bimine.Account(next,id,wallet.balance(),now);
        String status=sync?"sync":account.apply(request);
        if (status.equals("ok")) {
            long delta=account.bank-wallet.balance();
            if (delta!=0) {
                wallet=new GameLibrary(account.bank,wallet.mine());
                next.setProperty("wallet."+id,wallet.encode());
                record(next,id,now,delta>0?"receive":"topup","Bimine",delta);
            }
            commit(next);
        }
        return new Result(account.snapshot(user.name(),status),wallet,null,null,null);
    }

    synchronized Result execute(UUID owner,User user,String request,Function<String,User> lookup,long now) throws IOException {
        UUID id=user.id();
        var data=read();
        var current=wallet(data,id);
        String daily="daily."+owner, work="work."+owner;
        int task=tasks.computeIfAbsent(id,k->ThreadLocalRandom.current().nextInt(1000,10000));
        int a=task/100,b=task%100;
        String[] args=request.split(" ",-1);
        var next=request.equals("sync")?data:(Properties)data.clone();
        var services=new BankServices(next,id,now);
        String history=args[0];
        String status="ok";
        long delta=0;
        User peer=null;
        GameLibrary credit=null;
        if (!request.equals("sync")) {
            if (args.length<2 || !args[1].equals(data.getProperty("rev."+id,"0"))) status="stale";
            else if (args[0].equals("daily") && args.length==2) {
                if (now<number(data,daily)) status="wait";
                else delta=DAILY;
            } else if (args[0].equals("job") && (args.length==3 || args.length==4)) {
                var role=Arrays.stream(BankRules.Career.values())
                    .filter(r->r.name().equals(args.length==3?"accountant":args[2])).findFirst().orElse(null);
                if (role==null) status="invalid";
                else if (now<number(data,work)) status="wait";
                else if (role.interactive()
                        ? !new WorkShift(role,a,b,services.count(role)).verify(args[3])
                        : !role.answer(a,b,services.count(role)).equals(args[args.length-1])) status="wrong";
                else {
                    delta=role.pay(services.count(role));
                    history=role.name();
                    services.promote(role);
                }
            } else if (args[0].equals("send") && args.length==4 && args[2].matches("[A-Za-z0-9_]{3,16}")
                    && args[3].matches("[1-9][0-9]{0,9}")) {
                long amount=Long.parseLong(args[3]);
                peer=lookup.apply(args[2]);
                if (peer==null) status="unknown";
                else if (peer.id().equals(id)) status="self";
                else if (amount>current.balance()) status="funds";
                else {
                    var target=wallet(data,peer.id());
                    if (target.balance()>MAX-amount) status="limit";
                    else {
                        credit=new GameLibrary(target.balance()+amount,target.mine());
                        delta=-amount;
                    }
                }
            } else {
                status=services.apply(args,current.balance());
                delta=services.delta;
                history=services.history;
            }
        }
        if (delta>0 && current.balance()>MAX-delta) status="limit";
        else if (delta!=0 || services.changed) {
            current=new GameLibrary(current.balance()+delta,current.mine());
            next.setProperty("wallet."+id,current.encode());
            if (delta!=0) record(next,id,now,history,peer==null?"-":peer.name(),delta);
            else next.setProperty("rev."+id,Long.toString(number(data,"rev."+id)+1));
            if (credit!=null) {
                next.setProperty("wallet."+peer.id(),credit.encode());
                record(next,peer.id(),now,"receive",user.name(),-delta);
            } else if (args[0].equals("daily")) next.setProperty(daily,Long.toString(now+86400));
            else if (args[0].equals("job")) next.setProperty(work,Long.toString(now+60));
            commit(next);
            data=next;
            status="done";
            if (args[0].equals("job")) {
                int fresh=ThreadLocalRandom.current().nextInt(1000,10000);
                tasks.put(id,fresh);
                a=fresh/100; b=fresh%100;
            }
        }
        String header=status+" "+user.name()+" "+current.balance()+" "+number(data,"rev."+id)
            +" "+Math.max(0,number(data,daily)-now)+" "+Math.max(0,number(data,work)-now)+" "+a+" "+b+" "+new BankServices(data,id,now).snapshot();
        return new Result(header+"\n"+data.getProperty("history."+id,""),current,credit==null?null:peer.id(),credit,new BankServices(data,id,now).plan());
    }
}
