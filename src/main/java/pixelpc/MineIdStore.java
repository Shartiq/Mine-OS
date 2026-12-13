package pixelpc;

import java.io.IOException;
import java.nio.file.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

// One store per world. Only the worker accesses files, attempt counters and PIN hashes.
final class MineIdStore implements AutoCloseable {
    record Result(String status,UUID account,String name) {
        static Result error(String status) { return new Result(status,null,""); }
    }
    private record Attempts(int failures,long until) {}
    private final Map<UUID,Attempts> attempts=new HashMap<>();
    private final Map<UUID,Long> nextRegistration=new HashMap<>();
    private final java.util.function.LongSupplier clock;
    private final Path dir;
    private final SecureRandom random=new SecureRandom();
    private final ThreadPoolExecutor worker=new ThreadPoolExecutor(1,1,0,TimeUnit.SECONDS,
        new ArrayBlockingQueue<>(16),Thread.ofPlatform().daemon().name("MineID").factory());

    MineIdStore(Path dir) { this(dir,System::nanoTime); }
    MineIdStore(Path dir,java.util.function.LongSupplier clock) {
        this.dir=dir;
        this.clock=clock;
    }

    CompletableFuture<Result> submit(UUID owner,boolean register,String name,String pin) {
        try {
            return CompletableFuture.supplyAsync(()->authenticate(owner,register,name,pin),worker);
        } catch (RejectedExecutionException full) {
            return CompletableFuture.completedFuture(Result.error("busy"));
        }
    }

    private Result authenticate(UUID owner,boolean register,String name,String pin) {
        if (!name.matches("[a-zA-Z0-9_]{3,16}")) return Result.error("name");
        if (!pin.matches("[0-9]{4,8}")) return Result.error("pin");
        long now=clock.getAsLong();
        Attempts previous=attempts.get(owner);
        if (previous!=null && previous.until()-now>0) return Result.error("wait");
        int failures=previous==null?0:previous.failures();
        try {
            Files.createDirectories(dir);
            Path file=dir.resolve("id-"+name.toLowerCase(Locale.ROOT)+".txt");
            if (register) {
                if (Files.exists(file)) return Result.error("taken");
                if (nextRegistration.getOrDefault(owner,now)-now>0) return Result.error("wait");
                UUID id=UUID.randomUUID();
                byte[] salt=new byte[16];
                random.nextBytes(salt);
                HexFormat hex=HexFormat.of();
                String data=String.join("\n","v1",name,owner.toString(),id.toString(),
                    hex.formatHex(salt),hex.formatHex(derive(pin,salt)));
                Path tmp=Files.createTempFile(dir,"register-", ".tmp");
                try {
                    Files.writeString(tmp,data);
                    Files.move(tmp,file);
                } finally { Files.deleteIfExists(tmp); }
                nextRegistration.put(owner,clock.getAsLong()+TimeUnit.SECONDS.toNanos(2));
                return new Result("ok",id,name);
            }
            if (Files.exists(file)) {
                var data=Files.readAllLines(file);
                if (data.size()!=6 || !data.getFirst().equals("v1") || !data.get(1).equalsIgnoreCase(name))
                    return Result.error("storage");
                byte[] key=derive(pin,HexFormat.of().parseHex(data.get(4)));
                if (MessageDigest.isEqual(key,HexFormat.of().parseHex(data.get(5))) && owner.toString().equals(data.get(2))) {
                    attempts.remove(owner);
                    return new Result("ok",UUID.fromString(data.get(3)),data.get(1));
                }
            }
            boolean block=failures>=4;
            attempts.put(owner,new Attempts(block?0:failures+1,
                clock.getAsLong()+TimeUnit.MILLISECONDS.toNanos(block?30000:800)));
            return Result.error(block?"wait":"invalid");
        } catch (IOException | GeneralSecurityException | IllegalArgumentException e) {
            return Result.error("storage");
        }
    }

    private static byte[] derive(String pin,byte[] salt) throws GeneralSecurityException {
        var spec=new PBEKeySpec(pin.toCharArray(),salt,600_000,256);
        try { return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded(); }
        finally { spec.clearPassword(); }
    }

    public void close() { worker.shutdownNow(); }
}
