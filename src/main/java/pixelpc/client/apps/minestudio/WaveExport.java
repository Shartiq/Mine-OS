package pixelpc.client.apps.minestudio;

import java.io.*;
import java.nio.file.*;
import javax.sound.sampled.*;

final class WaveExport {
    // Render one loop using exactly the same integer step timing as live playback.
    static byte[] render(byte[] snapshot) throws IOException {
        var p=Project.unpack(snapshot);
        var synth=new Synth();
        synth.start(0);
        int samples=16*p.bars*Synth.stepSamples(p);
        byte[] pcm=new byte[samples*2];
        for (int offset=0;offset<pcm.length;) {
            byte[] frame=synth.frame(p);
            int count=Math.min(frame.length,pcm.length-offset);
            System.arraycopy(frame,0,pcm,offset,count);
            offset+=count;
        }
        return pcm;
    }
    static byte[] release(byte[] snapshot) throws IOException {
        byte[] pcm=render(snapshot);
        return java.util.Arrays.copyOf(pcm,(pcm.length+1599)/1600*1600);
    }
    static Path write(Path folder,String name,byte[] snapshot) throws IOException {
        byte[] pcm=render(snapshot);
        int samples=pcm.length/2;
        Files.createDirectories(folder);
        String safe=name.replaceAll("[^\\p{L}\\p{N} _-]","_");
        Path tmp=Files.createTempFile(folder,"studio-",".tmp");
        try {
            var format=new AudioFormat(Synth.RATE,16,1,true,false);
            try (var stream=new AudioInputStream(new ByteArrayInputStream(pcm),format,samples)) {
                AudioSystem.write(stream,AudioFileFormat.Type.WAVE,tmp.toFile());
            }
            for (int i=1;;i++) {
                Path target=folder.resolve("MS-"+safe+(i==1?"":"-"+i)+".wav");
                try { return Files.move(tmp,target); }
                catch (FileAlreadyExistsException ignored) { }
            }
        } finally { Files.deleteIfExists(tmp); }
    }
}
