package pixelpc;

import java.io.IOException;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Supplier;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

// One serialized worker per world. A rename changes the name index, never the account UUID.
final class MineIdStore implements AutoCloseable {
    record Result(String status,UUID account,String name,String avatar,Map<UUID,String> devices) {
        static Result error(String status) { return new Result(status,null,"","",Map.of()); }
    }
    record Saved(String name,String avatar,long time,boolean remembered) {}
    private record Device(String label,long time) {}
    private record Attempts(int failures,long until) {}
    private final Map<UUID,Attempts> attempts=new HashMap<>();
    private final Map<UUID,Long> nextRegistration=new HashMap<>();
    private final java.util.function.LongSupplier clock;
    private final Path dir;
    private final MineBank bank;
    private final PokerRooms rooms;
    private final MineMail mail;
    private final MineDisk disk;
    private final SecureRandom random=new SecureRandom();
    private final ThreadPoolExecutor worker=new ThreadPoolExecutor(1,1,0,TimeUnit.SECONDS,
        new ArrayBlockingQueue<>(16),Thread.ofPlatform().daemon().name("MineID").factory());
    private Map<String,Account> index;

    private record Account(Path file,String name,UUID owner,UUID id,String salt,String hash,String avatar,
                           LinkedHashMap<UUID,Device> devices) {
        Result result() {
            Map<UUID,String> labels=new LinkedHashMap<>();
            devices.forEach((key,d)->labels.put(key,d.label()));
            return new Result("ok",id,name,avatar,labels);
        }
        void save() throws IOException {
            var lines=new ArrayList<>(List.of("v2",name,owner.toString(),id.toString(),salt,hash,avatar));
            devices.forEach((key,d)->lines.add(key+" "+d.time()+" "+d.label()));
            Path tmp=Files.createTempFile(file.getParent(),"account-", ".tmp");
            try {
                Files.write(tmp,lines);
                try { Files.move(tmp,file,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING); }
                catch (AtomicMoveNotSupportedException e) { Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING); }
            } finally { Files.deleteIfExists(tmp); }
        }
    }

    MineIdStore(Path dir) { this(dir,System::nanoTime); }
    MineIdStore(Path dir,java.util.function.LongSupplier clock) { this.dir=dir; bank=new MineBank(dir); rooms=new PokerRooms(bank); mail=new MineMail(dir); disk=new MineDisk(dir); this.clock=clock; }

    private static boolean validAvatar(String value) {
        return value.isEmpty() || value.length()==6144 && Base64.getDecoder().decode(value).length==4608;
    }

    private void load() throws IOException {
        if (index!=null) return;
        Files.createDirectories(dir);
        var accounts=new TreeMap<String,Account>(String.CASE_INSENSITIVE_ORDER);
        try (var files=Files.newDirectoryStream(dir,"id-*.txt")) {
            for (var file:files) {
                var data=Files.readAllLines(file);
                boolean legacy=data.size()==6 && data.getFirst().equals("v1");
                if (!legacy && (data.size()<7 || !data.getFirst().equals("v2"))) throw new IOException("Invalid MineID");
                String avatar=legacy?"":data.get(6);
                if (!validAvatar(avatar) || !data.get(1).matches("[a-zA-Z0-9_]{3,16}")) throw new IOException("Invalid profile");
                var devices=new LinkedHashMap<UUID,Device>();
                for (int i=7;i<data.size();i++) {
                    var row=data.get(i).split(" ",3);
                    if (row.length!=3) throw new IOException("Invalid device");
                    devices.put(UUID.fromString(row[0]),new Device(row[2],Long.parseLong(row[1])));
                }
                var a=new Account(file,data.get(1),UUID.fromString(data.get(2)),UUID.fromString(data.get(3)),
                    data.get(4),data.get(5),avatar,devices);
                if (accounts.put(a.name,a)!=null) throw new IOException("Duplicate MineID");
            }
        }
        index=accounts;
    }

    private <T> CompletableFuture<T> run(Supplier<T> job) {
        try { return CompletableFuture.supplyAsync(job,worker); }
        catch (RejectedExecutionException full) { return CompletableFuture.failedFuture(full); }
    }

    CompletableFuture<String> mineDisk(UUID owner,UUID account,String request) {
        return run(()->{
            try {
                load();
                if (request.length()>128 || index.values().stream().noneMatch(a->a.id.equals(account) && a.owner.equals(owner)))
                    return "denied";
                if (request.equals("in") || request.equals("out")) {
                    var names=new HashMap<UUID,String>();
                    index.values().forEach(a->names.put(a.id,a.name));
                    return disk.list(account,request.equals("out"),id->names.getOrDefault(id,"?"));
                }
                String[] args=request.split(" ",-1);
                if (args.length==4 && args[0].equals("share") && args[2].matches("[0-9a-f]{64}")) {
                    UUID to=args[3].contains("@")?mail.resolveAddress(args[3]):
                        index.containsKey(args[3])?index.get(args[3]).id:null;
                    if (to==null || index.values().stream().noneMatch(a->a.id.equals(to))) return "unknownUser";
                    return disk.share(account,to,Integer.parseInt(args[1]),args[2]);
                }
                if (args.length==2 && (args[0].equals("copy") || args[0].equals("revoke")))
                    return disk.access(account,UUID.fromString(args[1]),args[0].equals("revoke"));
                return "denied";
            } catch (IllegalArgumentException bad) { return "denied"; }
            catch (IOException error) { return "error"; }
        });
    }

    CompletableFuture<Void> pokerTick() {
        return run(()->{
            try { rooms.tick(System.currentTimeMillis()); return null; }
            catch (IOException e) { throw new CompletionException(e); }
        });
    }

    private final Holdem.Tables poker=new Holdem.Tables();

    CompletableFuture<MineBank.DimeResult> dime(UUID id,String request) {
        return run(()->{
            try {
                if (!mail.registered(id)) return new MineBank.DimeResult("login",null);
                if (request.startsWith("m ")) {
                    load();
                    var user=index.values().stream().filter(a->a.id.equals(id)).findFirst().orElseThrow();
                    return new MineBank.DimeResult(rooms.play(id,user.name,request,System.currentTimeMillis()),null);
                }
                if (request.startsWith("h ")) return new MineBank.DimeResult(bank.pokerHistory(id,request),null);
                if (request.startsWith("p ")) return new MineBank.DimeResult(poker.play(id,request,bank),null);
                return bank.dimeAt(id,request,System.currentTimeMillis());
            } catch (IOException e) { throw new CompletionException(e); }
        });
    }

    CompletableFuture<MineProfile> mailAppearance(UUID id,MineProfile initial,String update) {
        return run(()->{
            try { return mail.appearance(id,initial,update); }
            catch (IOException e) { throw new CompletionException(e); }
        });
    }

    CompletableFuture<String> mailNews(UUID id,String op,String value) {
        return run(()->{
            try { return mail.news(id,op,value,System.currentTimeMillis()/1000); }
            catch (IOException e) { throw new CompletionException(e); }
        });
    }

    CompletableFuture<String> mail(UUID id,String op,String value) {
        return run(()->{
            try { return mail.request(id,op,value,System.nanoTime()/1_000_000_000L); }
            catch (IOException e) { throw new CompletionException(e); }
        });
    }

    long purchaseResource(UUID account,String item,int count) throws IOException {
        return bank.resourceExchange(account,item,count,true);
    }
    long exchange(UUID authenticatedAccount,String item,int count) throws IOException {
        return bank.exchange(authenticatedAccount,item,count);
    }

    CompletableFuture<GameLibrary> library(UUID account,boolean claim) {
        return run(()->{
            try { return bank.library(account,claim); }
            catch (IOException e) { throw new CompletionException(e); }
        });
    }

    // MineBank wallet of a MineID for Steamine; delta 0 only reads it.
    CompletableFuture<MineBank.Funding> fund(UUID account,long amount,long revision) {
        return run(()->{
            try { return bank.fund(account,amount,revision); }
            catch (IOException e) { throw new CompletionException(e); }
        });
    }

    CompletableFuture<Long> steamine(UUID account,long delta) {
        return run(()->{
            try { return bank.steamine(account,delta); }
            catch (IOException e) { throw new CompletionException(e); }
        });
    }

    CompletableFuture<Void> advanceMarket() {
        return run(()->{
            try { bank.market(System.currentTimeMillis()/1000,ThreadLocalRandom.current()); return null; }
            catch (IOException e) { throw new CompletionException(e); }
        });
    }

    CompletableFuture<Bimine.Funding> coinFund(UUID id,int coin,long amount,long seq,long key) {
        return run(()->{
            try { return bank.coinFund(id,coin,amount,seq,key); }
            catch (IOException e) { throw new CompletionException(e); }
        });
    }

    // Only invoked by the operator command, never by the bank packet dispatcher.
    record Grant(UUID id,String name,GameLibrary wallet) {}
    CompletableFuture<Grant> grantEmers(String name,long amount) {
        return run(()->{
            try {
                load();
                var target=index.get(name);
                if (target==null) return null;
                return new Grant(target.id,target.name,bank.grant(target.id,amount));
            } catch (IOException e) { throw new CompletionException(e); }
        });
    }

    CompletableFuture<MineBank.Result> banking(UUID owner,UUID account,String request) {
        return run(()->{
            try {
                load();
                var sender=index.values().stream().filter(x->x.id.equals(account) && x.owner.equals(owner))
                    .findFirst().orElseThrow();
                if (request.startsWith("bi:profile ")) {
                    String name=request.substring(11);
                    var target=name.matches("[A-Za-z0-9_]{3,16}")?index.get(name):null;
                    String response=bank.profile(account,target==null?null:new MineBank.User(target.id,target.name));
                    return new MineBank.Result(response,null,null,null,null);
                }
                // Never accept a browser-supplied address or a different account ID.
                if (request.equals("bi:mail") && !mail.hasAddress(account))
                    return new MineBank.Result("no-mail",null,null,null,null);
                if (request.startsWith("bi:")) {
                    var result=bank.bimine(new MineBank.User(account,sender.name),request.substring(3),System.currentTimeMillis()/1000);
                    if ((request.equals("bi:mail") || request.startsWith("bi:open ")) && result.message().startsWith("ok "))
                        mail.notifySite(account,MailNews.Topic.joined);
                    return result;
                }
                return bank.execute(owner,new MineBank.User(account,sender.name),request,name->{
                    var target=index.get(name);
                    return target==null?null:new MineBank.User(target.id,target.name);
                },System.currentTimeMillis()/1000);
            } catch (IOException e) { throw new CompletionException(e); }
        });
    }

    CompletableFuture<List<Saved>> saved(UUID owner,UUID device,UUID locked) {
        return run(()->{
            try { load(); } catch (IOException e) { throw new CompletionException(e); }
            return index.values().stream().filter(a->a.owner.equals(owner) && (a.id.equals(locked) || a.devices.containsKey(device)))
                .map(a->new Saved(a.name,a.avatar,a.id.equals(locked)?Long.MAX_VALUE:a.devices.get(device).time(),a.devices.containsKey(device)))
                .sorted(Comparator.comparingLong(Saved::time).reversed()).limit(16).toList();
        });
    }

    CompletableFuture<Result> submit(UUID owner,boolean register,String name,String pin) {
        return request(owner,null,null,"",register?"register":"login",name,pin,"");
    }

    CompletableFuture<Result> request(UUID owner,UUID active,UUID device,String label,String action,String name,String pin,String value) {
        return run(()->{
            try {
                load();
                return process(owner,active,device,label,action,name,pin,value);
            } catch (IOException | GeneralSecurityException | IllegalArgumentException e) {
                return Result.error("storage");
            }
        }).exceptionally(e->Result.error("busy"));
    }

    private Result process(UUID owner,UUID active,UUID device,String label,String action,String name,String pin,String value)
            throws IOException,GeneralSecurityException {
        boolean register=action.equals("register"), login=action.equals("login");
        if ((active==null)!=(register || login)) return Result.error("invalid");
        if ((login || register || action.equals("rename")) && !name.matches("[a-zA-Z0-9_]{3,16}")) return Result.error("name");
        boolean check=login || register || action.equals("rename") || action.equals("pin");
        if (check && !pin.matches("[0-9]{4,8}")) return Result.error("pin");
        long now=clock.getAsLong();
        var previous=attempts.get(owner);
        if (check && previous!=null && previous.until()>now) return Result.error("wait");
        Account a;
        if (register) {
            if (index.containsKey(name)) return Result.error("taken");
            if (nextRegistration.getOrDefault(owner,now)>now) return Result.error("wait");
            UUID id=UUID.randomUUID();
            Path file=dir.resolve("id-"+name.toLowerCase(Locale.ROOT)+".txt");
            if (Files.exists(file)) file=dir.resolve("id-"+id+".txt");
            a=new Account(file,name,owner,id,"","","",new LinkedHashMap<>());
        } else {
            a=login?index.get(name):index.values().stream().filter(x->x.id.equals(active) && x.owner.equals(owner)).findFirst().orElse(null);
            if (check) {
                if (a==null || !a.owner.equals(owner) || !MessageDigest.isEqual(derive(pin,HexFormat.of().parseHex(a.salt)),HexFormat.of().parseHex(a.hash))) {
                    int n=previous==null?1:previous.failures()+1;
                    attempts.put(owner,new Attempts(n>=5?0:n,clock.getAsLong()+TimeUnit.MILLISECONDS.toNanos(n>=5?30000:800)));
                    return Result.error(n>=5?"wait":"invalid");
                }
                attempts.remove(owner);
            }
            if (a==null) return Result.error("invalid");
        }
        String username=a.name, avatar=a.avatar, salt=a.salt, hash=a.hash;
        var devices=new LinkedHashMap<>(a.devices);
        switch (action) {
            case "login","register" -> {
                if (device!=null) {
                    devices.remove(device);
                    if (value.equals("remember")) {
                        devices.put(device,new Device(label,System.currentTimeMillis()));
                        if (devices.size()>32) devices.pollFirstEntry();
                    }
                }
            }
            case "rename" -> {
                if (index.containsKey(name) && index.get(name)!=a) return Result.error("taken");
                username=name;
            }
            case "pin" -> {
                if (!value.matches("[0-9]{4,8}")) return Result.error("pin");
            }
            case "avatar" -> {
                if (!validAvatar(value)) return Result.error("storage");
                avatar=value;
            }
            case "revoke" -> devices.remove(UUID.fromString(value));
            default -> { return Result.error("invalid"); }
        }
        if (register || action.equals("pin")) {
            byte[] bytes=new byte[16];
            random.nextBytes(bytes);
            salt=HexFormat.of().formatHex(bytes);
            hash=HexFormat.of().formatHex(derive(register?pin:value,bytes));
        }
        var updated=new Account(a.file,username,owner,a.id,salt,hash,avatar,devices);
        if (!updated.equals(a)) {
            updated.save();
            index.remove(a.name);
            index.put(username,updated);
        }
        if (register) nextRegistration.put(owner,clock.getAsLong()+TimeUnit.SECONDS.toNanos(2));
        return updated.result();
    }

    private static byte[] derive(String pin,byte[] salt) throws GeneralSecurityException {
        var spec=new PBEKeySpec(pin.toCharArray(),salt,600_000,256);
        try { return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded(); }
        finally { spec.clearPassword(); }
    }
    public void close() { worker.shutdownNow(); }
}
