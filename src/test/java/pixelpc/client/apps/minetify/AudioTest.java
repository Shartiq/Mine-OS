package pixelpc.client.apps.minetify;

import java.nio.file.Path;
import java.util.Arrays;

public class AudioTest {
    // Optional argument: directory with one-second samples in all supported formats.
    public static void main(String[] args) throws Exception {
        var tracks=AudioTrack.library(args.length==0?java.nio.file.Files.createTempDirectory("audio"):Path.of(args[0]));
        if (args.length>0 && tracks.size()!=12) throw new AssertionError(tracks);
        for (var song:tracks) try (var d=new AudioTrack.DecoderTask(song)) {
            for (int i=0;i<500 && !d.done;i++) Thread.sleep(10);
            if (!d.done || d.failed || d.length<20 || (song.demo()<0 && d.length>22))
                throw new AssertionError(song+" frames="+d.length);
            d.cursor=5;
            var frame=d.poll();
            byte[] mono=AudioTrack.mix(frame,0.75,true);
            if (mono.length!=1600 || Arrays.equals(mono,new byte[1600])
                    || !Arrays.equals(AudioTrack.mix(frame,0,false),new byte[6400])) throw new AssertionError(song);
            System.out.println(song.title()+" passed: "+d.length+" frames");
        }
    }
}
