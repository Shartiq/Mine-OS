package pixelpc.client.apps.minetify;

import java.io.*;
import java.net.URI;
import java.nio.file.*;
import java.security.*;
import java.util.HexFormat;
import java.util.concurrent.*;
import java.util.zip.ZipInputStream;

final class AudioCodecs {
    private static final String URL="https://files.pythonhosted.org/packages/d9/07/73b19acba7237928a8199c5526d9370b842bf51db457c4cbe835d7d2b9cd/imageio_ffmpeg-0.8.2-py3-none-win_amd64.whl";
    private static final String FILE="ffmpeg-win-x86_64-v9.0.2.exe";
    private static final String HASH="3256173f3f8bffd7df12227c68adf68025edb1832273a9530688a7bb1ed8edec";
    static final boolean WINDOWS=System.getProperty("os.name").startsWith("Windows");
    static volatile String status="Get FFmpeg • 39 MB";

    static Path binary(Path library) {
        return library.resolve(".codecs").resolve(FILE);
    }

    private static void verify(Path file) throws IOException, NoSuchAlgorithmException {
        var sha=MessageDigest.getInstance("SHA-256");
        try (var in=new DigestInputStream(Files.newInputStream(file,LinkOption.NOFOLLOW_LINKS),sha)) {
            in.transferTo(OutputStream.nullOutputStream());
        }
        if (!HASH.equals(HexFormat.of().formatHex(sha.digest()))) throw new IOException("Invalid FFmpeg");
    }

    // Download only on an explicit click. Never execute the Python package or extract arbitrary paths.
    static CompletableFuture<Void> install(Path library) {
        status="Downloading...";
        return CompletableFuture.runAsync(()->{
            Path file=binary(library);
            try {
                Files.createDirectories(file.getParent());
                Path tmp=Files.createTempFile(file.getParent(),"codec-", ".part");
                try {
                    var connection=URI.create(URL).toURL().openConnection();
                    connection.setConnectTimeout(10000);
                    connection.setReadTimeout(30000);
                    try (var zip=new ZipInputStream(new BufferedInputStream(connection.getInputStream()))) {
                        for (var entry=zip.getNextEntry();entry!=null;entry=zip.getNextEntry()) {
                            if (!entry.getName().equals("imageio_ffmpeg/binaries/"+FILE)) continue;
                            try (var out=Files.newOutputStream(tmp)) {
                                byte[] buf=new byte[65536];
                                int total=0;
                                for (int n;(n=zip.read(buf))!=-1;) {
                                    if ((total+=n)>200_000_000) throw new IOException("Oversized binary");
                                    out.write(buf,0,n);
                                }
                            }
                            break;
                        }
                    }
                    verify(tmp);
                    Files.move(tmp,file);
                    status="FFmpeg ready";
                } finally { Files.deleteIfExists(tmp); }
            } catch (Exception e) {
                status="Retry FFmpeg • 39 MB";
                throw new CompletionException(e);
            }
        });
    }

    static void decode(Path path,AudioTrack.DecoderTask target) throws Exception {
        Path exe=WINDOWS?binary(path.getParent()):Path.of("/usr/bin/ffmpeg");
        if (WINDOWS) verify(exe);
        if (Thread.interrupted()) throw new InterruptedException();
        var process=new ProcessBuilder(exe.toAbsolutePath().toString(),"-nostdin","-v","error",
            "-protocol_whitelist","file,pipe","-format_whitelist","flac,ogg,mov,aac",
            "-i",path.toAbsolutePath().toString(),"-map","0:a:0","-vn","-ac","2","-ar","32000",
            "-f","s16le","pipe:1").redirectError(ProcessBuilder.Redirect.DISCARD).start();
        target.process=process;
        try (var in=process.getInputStream()) {
            if (Thread.interrupted()) throw new InterruptedException();
            AudioTrack.readFrames(in,target);
            if (!process.waitFor(5,TimeUnit.SECONDS) || process.exitValue()!=0)
                throw new IOException("Unsupported audio");
        } finally {
            process.destroyForcibly();
            target.process=null;
        }
    }
}
