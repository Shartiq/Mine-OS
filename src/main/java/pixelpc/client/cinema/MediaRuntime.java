package pixelpc.client.cinema;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipFile;

// The native part of FFmpeg (LGPL build by Bytedeco). It is downloaded once from Maven Central for
// this platform only, checked against a fixed SHA-256 and unpacked next to the game. The mod itself
// carries just the small Java bindings.
final class MediaRuntime {
    enum State { IDLE, WORKING, READY, FAILED }
    private static final String FFMPEG="8.0.1-1.5.13", JAVACPP="1.5.13";
    private record Source(String file,String url,String sha256,long size) {}
    private record Hashes(String ffmpeg,long ffmpegSize,String javacpp,long javacppSize) {}
    private static final Map<String,Hashes> PLATFORMS=Map.of(
        "windows-x86_64",new Hashes("cb570de36a555156e22cac3ddb21be9051e6b3df05142a29445773ea0e7fedb9",29995608,"fb507face6be4ad342d57ca1cf7b23487f5bfb90e2854314663b8f726b7d3e4e",2033424),
        "linux-x86_64",new Hashes("01da6cce8fb8686abd4a0be940edafcc199255cc97b37b28c49d4f696c1d9ef3",26861724,"b7ebf6240c4025681b5fe868cc2d4cb166cf297824e55f25396f8465d48d8244",47471),
        "linux-arm64",new Hashes("2810546c9c82154ba9a389cdbdb1135db138604b04735806caa8b3cd5211aa50",26218275,"cf3c02fd8628dad009206068c4d26fd0d957ae87df0ecf2a4923b4598579ba84",42559),
        "macosx-arm64",new Hashes("57b4cb109b60e246e0d55734bf83c9883bf9424df42816fa06af945549dba094",20513032,"4a0a92313a942969b20ac602c1fe1ddcea29b52414c99c06218ae4f0ad4b6edd",38632),
        "macosx-x86_64",new Hashes("87ada23333d9bbb392e47ae52f5fbf41a4a6fd10817b18dd081a2f3f7dc9e956",23866016,"95029ae4b5bf78be3c2cd1c68e4ec1261995e8016d73c88e875f8ba6197659ae",39875));

    private static volatile State state=State.IDLE;
    private static volatile float progress;
    private static volatile String problem="";
    private static long retryAt;

    private MediaRuntime() {}
    static State state() { return state; }
    static boolean ready() { return state==State.READY; }
    static float progress() { return progress; }
    static String problem() { return problem; }

    // Starts the preparation in the background. A failed download is repeated after a minute.
    static synchronized void prepare(Path folder) {
        if (state==State.WORKING || state==State.READY || state==State.FAILED && System.nanoTime()<retryAt) return;
        state=State.WORKING;
        progress=0;
        Thread.ofPlatform().daemon().name("Cinema setup").start(()->install(folder));
    }
    static synchronized void retry() { retryAt=0; if (state==State.FAILED) state=State.IDLE; }

    static void install(Path folder) {
        try {
            String platform=platform();
            var hashes=PLATFORMS.get(platform);
            if (hashes==null) throw new IOException("unsupported "+platform);
            var target=folder.resolve("ffmpeg-"+FFMPEG+"-"+platform);
            if (!intact(target)) {
                String base="https://repo.maven.apache.org/maven2/org/bytedeco/";
                var sources=List.of(
                    new Source("javacpp-"+JAVACPP+"-"+platform+".jar",base+"javacpp/"+JAVACPP+"/",hashes.javacpp,hashes.javacppSize),
                    new Source("ffmpeg-"+FFMPEG+"-"+platform+".jar",base+"ffmpeg/"+FFMPEG+"/",hashes.ffmpeg,hashes.ffmpegSize));
                unpack(folder,target,sources,platform);
            }
            load(target);
            state=State.READY;
        } catch (IOException | InterruptedException | RuntimeException | LinkageError failed) {
            problem=String.valueOf(failed.getMessage());
            System.getLogger("MineOS Cinema").log(System.Logger.Level.WARNING,"Video module is not available",failed);
            retryAt=System.nanoTime()+60_000_000_000L;
            state=State.FAILED;
        }
    }

    static String platform() {
        String os=System.getProperty("os.name","").toLowerCase(java.util.Locale.ROOT),arch=System.getProperty("os.arch","").toLowerCase(java.util.Locale.ROOT);
        String cpu=arch.equals("amd64") || arch.equals("x86_64")?"x86_64":arch.equals("aarch64") || arch.equals("arm64")?"arm64":arch;
        return (os.contains("win")?"windows":os.contains("mac")?"macosx":"linux")+"-"+cpu;
    }

    // The list of unpacked files with their hashes is written last, so a broken unpack is redone.
    private static boolean intact(Path target) throws IOException {
        var list=target.resolve("files.txt");
        if (!Files.isRegularFile(list)) return false;
        for (var line:Files.readAllLines(list)) {
            var fields=line.split(" ",2);
            var file=target.resolve(fields[1]);
            if (!Files.isRegularFile(file) || !hash(file).equals(fields[0])) return false;
        }
        return true;
    }

    private static void unpack(Path folder,Path target,List<Source> sources,String platform) throws IOException, InterruptedException {
        Files.createDirectories(folder);
        long total=sources.stream().mapToLong(Source::size).sum(),done=0;
        for (var s:sources) {
            var jar=folder.resolve(s.file);
            if (!Files.isRegularFile(jar) || !hash(jar).equals(s.sha256)) download(s,jar,done,total);
            done+=s.size;
        }
        var temp=Files.createTempDirectory(folder,"unpack-");
        try {
            var lines=new ArrayList<String>();
            for (var s:sources) try (var zip=new ZipFile(folder.resolve(s.file).toFile())) {
                for (var entry:zip.stream().toList()) {
                    String name=entry.getName();
                    int cut=name.lastIndexOf('/');
                    if (entry.isDirectory() || !name.substring(0,Math.max(0,cut)).endsWith("bytedeco/"+(s.file.startsWith("ffmpeg")?"ffmpeg":"javacpp")+"/"+platform)) continue;
                    name=name.substring(cut+1);
                    if (!needed(name)) continue;
                    var file=temp.resolve(name);
                    try (InputStream in=zip.getInputStream(entry)) { Files.copy(in,file); }
                    lines.add(hash(file)+" "+name);
                }
            }
            Files.write(temp.resolve("files.txt"),lines);
            // Another game with the same folder may have finished in the meantime.
            if (!intact(target)) {
                if (Files.isDirectory(target)) remove(target);
                Files.move(temp,target);
            }
        } finally { if (Files.isDirectory(temp)) remove(temp); }
        // The archives are not needed any more.
        for (var s:sources) Files.deleteIfExists(folder.resolve(s.file));
    }
    // Only the codec, scaling and utility libraries. No programs, file formats, devices or filters.
    private static boolean needed(String name) {
        if (name.equals("LICENSE") || name.endsWith(".txt")) return true;
        if (!name.contains(".dll") && !name.contains(".so") && !name.contains(".dylib")) return false;
        return !name.contains("avformat") && !name.contains("avdevice") && !name.contains("avfilter");
    }
    private static void remove(Path dir) throws IOException {
        try (var files=Files.walk(dir)) { for (var f:files.sorted(java.util.Comparator.reverseOrder()).toList()) Files.deleteIfExists(f); }
    }

    private static void download(Source s,Path jar,long done,long total) throws IOException, InterruptedException {
        // Two games may share a folder, so each writes a file of its own.
        var part=jar.resolveSibling(s.file+"."+ProcessHandle.current().pid()+".part");
        try (var http=HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(Duration.ofSeconds(15)).build()) {
            var request=HttpRequest.newBuilder(URI.create(s.url+s.file)).timeout(Duration.ofMinutes(10)).build();
            var response=http.send(request,HttpResponse.BodyHandlers.ofInputStream());
            // A stalled transfer ends as a failure and is tried again later.
            long[] seen={System.nanoTime()};
            var watch=Thread.ofVirtual().start(()->{
                try {
                    while (System.nanoTime()-seen[0]<30_000_000_000L) Thread.sleep(1000);
                    response.body().close();
                } catch (InterruptedException done1) { /* Finished. */ }
                catch (IOException ignored) { /* Closed anyway. */ }
            });
            if (response.statusCode()!=200) throw new IOException("HTTP "+response.statusCode());
            try (var in=response.body(); var out=Files.newOutputStream(part)) {
                var buffer=new byte[65536];
                long read=0;
                for (int n;(n=in.read(buffer))>0;) {
                    read+=n;
                    seen[0]=System.nanoTime();
                    if (read>s.size) throw new IOException("Unexpected size");
                    out.write(buffer,0,n);
                    progress=(float)(done+read)/total;
                }
            } finally { watch.interrupt(); }
        }
        if (!hash(part).equals(s.sha256)) { Files.deleteIfExists(part); throw new IOException("Checksum mismatch"); }
        Files.move(part,jar,StandardCopyOption.REPLACE_EXISTING);
    }

    private static String hash(Path file) throws IOException {
        try (var in=Files.newInputStream(file)) {
            var digest=MessageDigest.getInstance("SHA-256");
            var buffer=new byte[65536];
            for (int n;(n=in.read(buffer))>0;) digest.update(buffer,0,n);
            return HexFormat.of().formatHex(digest.digest());
        } catch (NoSuchAlgorithmException impossible) { throw new IOException(impossible); }
    }

    private static void load(Path target) {
        // JavaCPP reads these before it looks for libraries inside jars.
        String path=target.toAbsolutePath().toString();
        System.setProperty("org.bytedeco.javacpp.platform.preloadpath",path);
        System.setProperty("org.bytedeco.javacpp.platform.linkpath",path);
        System.setProperty("org.bytedeco.javacpp.pathsFirst","true");
        // The garbage collector must not decide about native memory: everything here is closed by hand.
        System.setProperty("org.bytedeco.javacpp.maxPhysicalBytes","0");
        Natives.load();
    }
    // Separate class: the bindings are resolved only after the paths are set.
    private static final class Natives {
        static void load() {
            org.bytedeco.javacpp.Loader.load(org.bytedeco.ffmpeg.global.avutil.class);
            org.bytedeco.javacpp.Loader.load(org.bytedeco.ffmpeg.global.swresample.class);
            org.bytedeco.javacpp.Loader.load(org.bytedeco.ffmpeg.global.avcodec.class);
            org.bytedeco.javacpp.Loader.load(org.bytedeco.ffmpeg.global.swscale.class);
            org.bytedeco.ffmpeg.global.avutil.av_log_set_level(org.bytedeco.ffmpeg.global.avutil.AV_LOG_FATAL);
        }
    }
}
