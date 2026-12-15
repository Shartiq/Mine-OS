package pixelpc.client.apps.mine;

import java.io.IOException;
import java.nio.file.*;
import java.util.Arrays;
import java.util.Properties;

final class Mine {
    static final int MAX_LEVEL=40, MAX_SHAFT=12;
    static final long CAP=999_999_999_999_999L;
    static final long[] LAYERS={0,100,1000,10000,50000};
    private static final int[] PRICE={10,25,180,1500};
    private static final int[] YIELD={1,1,9,90};
    private final int[] levels=new int[4];
    private long last, balance, total;
    private int streak, shaft;
    private long strikes, mined, upgrades;

    MineStats stats() { return new MineStats(strikes,mined,upgrades,shaft); }

    Mine(long now) { last=now; }

    long balance() { return balance; }
    long total() { return total; }
    int level(int i) { return levels[i]; }
    int streak() { return streak; }
    int shaft() { return shaft; }
    long goal() { return 100_000L*(long)Math.pow(3,shaft); }
    int layer() {
        int i=0;
        while (i+1<LAYERS.length && total>=LAYERS[i+1]*(1L<<shaft)) i++;
        return i;
    }
    long multiplier() { return 1L<<(shaft+layer()); }
    long price(int i) { return (long)Math.ceil(PRICE[i]*Math.pow(1.48,levels[i])); }

    private long yieldAt(int i,int level) {
        return (long)YIELD[i]*level*(1L<<(level/5))*multiplier();
    }
    long gain(int i) { return yieldAt(i,levels[i]+1)-yieldAt(i,levels[i]); }
    long perClick() { return multiplier()+yieldAt(0,levels[0]); }
    long perSecond() {
        return yieldAt(1,levels[1])+yieldAt(2,levels[2])+yieldAt(3,levels[3]);
    }

    private void earn(long amount) {
        balance=Math.min(CAP,balance+amount);
        long previous=total;
        total=Math.min(CAP,total+amount);
        mined=Math.min(CAP,mined+total-previous);
    }

    long strike() {
        strikes=Math.min(CAP,strikes+1);
        streak=(streak+1)%10;
        long amount=perClick()*(streak==0?5:1);
        earn(amount);
        return amount;
    }

    boolean buy(int i) {
        if (levels[i]>=MAX_LEVEL || balance<price(i)) return false;
        balance-=price(i);
        levels[i]++;
        upgrades=Math.min(CAP,upgrades+1);
        return true;
    }

    boolean descend() {
        if (shaft>=MAX_SHAFT || total<goal()) return false;
        shaft++;
        balance=total=streak=0;
        Arrays.fill(levels,0);
        return true;
    }

    // Advance to the next layer boundary in one step, even after a long absence.
    long advance(long now) {
        long elapsed=Math.max(0,now-last);
        last=now-elapsed%1000;
        long seconds=Math.min(8*3600,elapsed/1000);
        long before=balance;
        while (seconds>0 && perSecond()>0 && balance<CAP) {
            long rate=perSecond();
            long target=layer()+1<LAYERS.length ? LAYERS[layer()+1]*(1L<<shaft) : CAP;
            long span=Math.min(seconds,Math.max(1,(target-total+rate-1)/rate));
            if (total==CAP) span=seconds;
            earn(rate*span);
            seconds-=span;
        }
        return balance-before;
    }

    private static final class InvalidSave extends IOException {
        InvalidSave(String message) { super(message); }
        InvalidSave(Throwable cause) { super("Invalid mine save",cause); }
    }

    private boolean recovered;
    boolean recovered() { return recovered; }

    static Path backup(Path file) {
        return file.resolveSibling(file.getFileName()+".bak");
    }

    private Properties properties() {
        var data=new Properties();
        data.setProperty("strikes",Long.toString(strikes));
        data.setProperty("mined",Long.toString(mined));
        data.setProperty("upgrades",Long.toString(upgrades));
        data.setProperty("last",Long.toString(last));
        data.setProperty("balance",Long.toString(balance));
        data.setProperty("total",Long.toString(total));
        data.setProperty("streak",Integer.toString(streak));
        data.setProperty("shaft",Integer.toString(shaft));
        for(int i=0;i<levels.length;i++) data.setProperty("level"+i,Integer.toString(levels[i]));
        data.setProperty("statsVersion","1");
        return data;
    }

    String exportSave() throws IOException {
        var out=new java.io.StringWriter();
        properties().store(out,"MineCloud");
        return out.toString();
    }

    static Mine importSave(String text,long now) throws IOException {
        if (!text.startsWith("#MineCloud\n") && !text.startsWith("#MineCloud\r\n"))
            throw new InvalidSave("Not a MineCloud save");
        var data=new Properties();
        try { data.load(new java.io.StringReader(text)); }
        catch (IllegalArgumentException bad) { throw new InvalidSave(bad); }
        if (!"1".equals(data.getProperty("statsVersion"))) throw new InvalidSave("Missing stats");
        return decode(data,now);
    }

    void save(Path file) throws IOException {
        var data=properties();
        // Commit the primary first. A failed write must never damage both copies.
        write(file,data);
        write(backup(file),data);
    }

    private static void write(Path file,Properties data) throws IOException {
        Path temp=Files.createTempFile(file.getParent(),"mine-os-",".tmp");
        try {
            try(var out=Files.newOutputStream(temp)) { data.store(out,"Mine-OS"); }
            try {
                Files.move(temp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException | FileAlreadyExistsException e) {
                Files.move(temp,file,StandardCopyOption.REPLACE_EXISTING);
            }
        } finally { Files.deleteIfExists(temp); }
    }

    private static long read(Properties data,String key,long max) throws IOException {
        long n=Long.parseLong(data.getProperty(key));
        if (n<0 || n>max) throw new InvalidSave("Invalid mine progress");
        return n;
    }

    private static long counter(Properties data,String key,long minimum) {
        try { return Math.clamp(Long.parseLong(data.getProperty(key)),minimum,CAP); }
        catch (NumberFormatException ignored) { return minimum; }
    }

    static Mine load(Path file,long now) throws IOException {
        Path copy=backup(file);
        if (Files.notExists(file) && Files.notExists(copy)) return new Mine(now);
        try {
            return readSave(file,now);
        } catch (NoSuchFileException | InvalidSave primary) {
            try {
                Mine restored=readSave(copy,now);
                restored.recovered=true;
                return restored;
            } catch (IOException secondary) {
                primary.addSuppressed(secondary);
                throw primary;
            }
        }
    }

    private static Mine readSave(Path file,long now) throws IOException {
        var data=new Properties();
        try (var in=Files.newInputStream(file)) {
            data.load(in);
        } catch (IllegalArgumentException e) { throw new InvalidSave(e); }
        return decode(data,now);
    }

    private static Mine decode(Properties data,long now) throws IOException {
        try {
            if (data.containsKey("statsVersion") && !"1".equals(data.getProperty("statsVersion")))
                throw new IOException("Unsupported mine statistics version");
            Mine m=new Mine(read(data,"last",now+86400000));
            m.total=read(data,"total",CAP);
            m.balance=read(data,"balance",m.total);
            m.streak=(int)read(data,"streak",9);
            m.shaft=(int)read(data,"shaft",MAX_SHAFT);
            for(int i=0;i<m.levels.length;i++) m.levels[i]=(int)read(data,"level"+i,MAX_LEVEL);
            // Old saves only record the current shaft. Never guess past clicks.
            if ("1".equals(data.getProperty("statsVersion"))) {
                m.strikes=read(data,"strikes",CAP);
                m.mined=read(data,"mined",CAP);
                m.upgrades=read(data,"upgrades",CAP);
                if (m.mined<m.total || m.upgrades<Arrays.stream(m.levels).sum())
                    throw new InvalidSave("Inconsistent mine totals");
                return m;
            }
            m.strikes=counter(data,"strikes",0);
            m.mined=counter(data,"mined",m.total);
            m.upgrades=counter(data,"upgrades",Arrays.stream(m.levels).sum());
            return m;
        } catch (IllegalArgumentException e) { throw new InvalidSave(e); }
    }
}
