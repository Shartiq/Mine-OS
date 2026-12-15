package pixelpc.client.apps.minetify;

import java.io.*;
import java.net.URI;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import javax.sound.sampled.*;
import javazoom.jl.decoder.*;

record AudioTrack(String title, Path path, URI radio, int demo) {
    static final AudioFormat FORMAT=new AudioFormat(32000,16,2,true,false);
    static final int SIZE=6400; // 50 ms stereo
    private static final int[][] NOTES={
        {7,10,14,-1,12,10,7,-1,5,7,10,12,14,-1,10,5},
        {3,7,12,15,10,-1,7,5,3,-1,8,12,15,12,7,-1},
        {12,16,19,-1,14,12,9,7,9,-1,12,14,16,14,-1,7}
    };

    static List<AudioTrack> library(Path dir) throws IOException {
        Files.createDirectories(dir);
        var tracks=new ArrayList<AudioTrack>();
        try (var paths=Files.list(dir)) {
            paths.filter(p->Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS))
                .filter(p->p.toString().matches("(?i).+\\.(mp3|wav|flac|ogg|oga|m4a|aac|opus)")).sorted().limit(500)
                .forEach(p->tracks.add(new AudioTrack(p.getFileName().toString(),p,null,-1)));
        }
        Path stations=dir.resolve("radio.txt");
        if (Files.notExists(stations))
            Files.writeString(stations,"# Station name | https://example.org/live.mp3\n",StandardOpenOption.CREATE_NEW);
        try (var lines=Files.lines(stations)) {
            lines.limit(100).forEach(line->{
                String[] pair=line.split("\\|",2);
                if (pair.length!=2 || line.strip().startsWith("#")) return;
                try {
                    URI url=URI.create(pair[1].strip());
                    if ("https".equalsIgnoreCase(url.getScheme()) && url.getHost()!=null && url.getUserInfo()==null)
                        tracks.add(new AudioTrack(pair[0].strip(),null,url,-1));
                } catch (IllegalArgumentException ignored) {}
            });
        }
        String[] names={"After the Rain","Quartz Station","Lantern Grove"};
        for (int i=0;i<names.length;i++)
            tracks.add(new AudioTrack(names[i],null,null,i));
        return tracks;
    }

    static final class DecoderTask implements AutoCloseable {
        private final ArrayList<byte[]> local=new ArrayList<>();
        private final BlockingQueue<byte[]> live=new ArrayBlockingQueue<>(30);
        private final Thread worker;
        private final boolean stream;
        volatile boolean done, failed;
        volatile Process process;
        volatile int length;
        int cursor;

        DecoderTask(byte[] mono) {
            stream=false;
            worker=Thread.ofPlatform().daemon().name("Minetify world track").start(()->{
                try {
                    for (int off=0;off<mono.length;off+=1600) {
                        byte[] pcm=new byte[SIZE];
                        for (int i=0;i<SIZE;i+=2) {
                            int index=off+(i/8)*2;
                            pcm[i]=mono[index];
                            pcm[i+1]=mono[index+1];
                        }
                        append(pcm);
                    }
                } catch (Exception e) { failed=true; }
                finally { done=true; }
            });
        }
        byte[] chunk(int offset) {
            int size=Math.min(pixelpc.TrackStore.CHUNK,length*1600-offset);
            byte[] result=new byte[size];
            for (int i=0;i<size;i+=1600)
                System.arraycopy(mix(local.get((offset+i)/1600),1,true),0,result,i,1600);
            return result;
        }

        DecoderTask(AudioTrack song) {
            stream=song.radio!=null;
            worker=Thread.ofPlatform().daemon().name("Minetify decoder").start(()->{
                try {
                    song.decode(this);
                    failed=length==0;
                } catch (Exception e) { failed=true; }
                finally { done=true; }
            });
        }
        void append(byte[] pcm) throws InterruptedException, IOException {
            if (Thread.interrupted()) throw new InterruptedException();
            if (stream) live.put(pcm);
            else {
                if (length>=20*60*15) throw new IOException("Track exceeds 15 min");
                synchronized(local) { local.add(pcm); }
            }
            length++;
        }
        byte[] poll() {
            if (stream) return live.poll();
            synchronized(local) { return cursor<local.size()?local.get(cursor++):null; }
        }
        public void close() {
            worker.interrupt();
            Process current=process;
            if (current!=null) current.destroyForcibly();
        }
    }

    static void readFrames(InputStream in,DecoderTask target) throws Exception {
        byte[] frame;
        while ((frame=in.readNBytes(SIZE)).length>0)
            target.append(frame.length==SIZE?frame:Arrays.copyOf(frame,SIZE));
    }

    boolean needsCodec() {
        String lower=title.toLowerCase(Locale.ROOT);
        return path!=null && !lower.endsWith(".mp3") && !lower.endsWith(".wav");
    }

    private InputStream open() throws IOException {
        if (radio==null) return Files.newInputStream(path);
        var connection=(javax.net.ssl.HttpsURLConnection)radio.toURL().openConnection();
        connection.setConnectTimeout(7000);
        connection.setReadTimeout(8000);
        connection.setInstanceFollowRedirects(false);
        return connection.getInputStream();
    }

    private void decode(DecoderTask target) throws Exception {
        if (demo>=0) {
            int speed=new int[]{5,4,7}[demo];
            for (int i=0;i<64*speed;i++) {
                int step=i/speed;
                int note=NOTES[demo][step%16];
                int offset=switch(step/16) { case 1 -> 3; case 2 -> -2; default -> 0; };
                byte[] frame=new byte[SIZE];
                for (int j=0;j<1600;j++) {
                    double t=(i%speed*1600+j)/32000.0;
                    double f=220*Math.pow(2,(note+offset)/12.0);
                    double wave=note<0?0:Math.sin(2*Math.PI*f*t)*Math.exp(-18*t);
                    double bass=step%4==0?Math.sin(2*Math.PI*f/4*t)*Math.exp(-12*t):0;
                    int v=(int)((wave+bass)*6800*Math.min(1,t*200));
                    sample(frame,j*4,v,v);
                }
                target.append(frame);
            }
        } else if (path!=null && title.toLowerCase(Locale.ROOT).endsWith(".wav")) {
            try (var source=AudioSystem.getAudioInputStream(path.toFile());
                 var pcm=AudioSystem.getAudioInputStream(FORMAT,source)) {
                readFrames(pcm,target);
            }
        } else if (needsCodec()) {
            AudioCodecs.decode(path,target);
        } else try (var input=new BufferedInputStream(open())) {
            // Reject oversized ID3 tags before the decoder allocates a tag buffer.
            input.mark(10);
            byte[] tag=input.readNBytes(10);
            input.reset();
            if (tag.length==10 && tag[0]=='I' && tag[1]=='D' && tag[2]=='3'
                    && (tag[6]<0 || tag[6]>4 || tag[7]<0 || tag[8]<0 || tag[9]<0))
                throw new IOException("Invalid or oversized ID3 tag");
            var bits=new Bitstream(input);
            var decoder=new Decoder();
            Header h;
            byte[] frame=new byte[SIZE];
            int pos=0, phase=0;
            while ((h=bits.readFrame())!=null) {
                var pcm=(SampleBuffer)decoder.decodeFrame(h,bits);
                short[] data=pcm.getBuffer();
                int channels=pcm.getChannelCount(), rate=pcm.getSampleFrequency();
                for (int i=0;i<pcm.getBufferLength();i+=channels) {
                    phase+=32000;
                    while (phase>=rate) {
                        phase-=rate;
                        sample(frame,pos,data[i],data[i+channels-1]);
                        pos+=4;
                        if (pos==SIZE) {
                            target.append(frame);
                            pos=0;
                            frame=new byte[SIZE];
                        }
                    }
                }
                bits.closeFrame();
            }
            if (pos>0) target.append(frame);
        }
    }

    private static void sample(byte[] buf,int i,int l,int r) {
        buf[i]=(byte)l; buf[i+1]=(byte)(l>>8);
        buf[i+2]=(byte)r; buf[i+3]=(byte)(r>>8);
    }

    static byte[] mix(byte[] data, double gain, boolean mono) {
        int step=mono?8:2;
        byte[] output=new byte[data.length*2/step];
        for (int i=0,j=0;i<data.length;i+=step,j+=2) {
            int sum=0;
            for (int k=i;k<i+step;k+=2) sum+=(data[k]&255)+(data[k+1]<<8);
            int level=(int)(sum*gain*2/step);
            output[j]=(byte)level;
            output[j+1]=(byte)(level>>8);
        }
        return output;
    }
}
