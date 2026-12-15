package pixelpc.client.apps.minetify;

import pixelpc.MusicRange;
import pixelpc.TrackStore;
import java.nio.file.Files;
import java.util.UUID;

public final class MusicTest {
    static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    public static void main(String[] args) throws Exception {
        check(MusicRange.gain(6,false)==.25 && MusicRange.gain(6,true)==.07);
        check(MusicRange.gain(10,true)==0 && MusicRange.gain(2,false)==1);
        byte[] pcm={100,0,-100,-1};
        check(java.util.Arrays.equals(MusicRange.stereo(pcm,1,2,0,0),new byte[]{100,0,20,0,-100,-1,-20,-1}));
        check(java.util.Arrays.equals(MusicRange.stereo(pcm,1,2,0,180),new byte[]{20,0,100,0,-20,-1,-100,-1}));
        check(java.util.Arrays.equals(MusicRange.stereo(pcm,.5,0,3,0),new byte[]{50,0,50,0,-50,-1,-50,-1}));
        var dir=Files.createTempDirectory("minetify-test");
        var store=new TrackStore(dir);
        UUID owner=UUID.randomUUID(), id=UUID.randomUUID();
        byte[] data=new byte[32000];
        data[30000]=123;
        var song=new TrackStore.Song(id,owner,"test","demo",data.length);
        check(!store.allowed(new TrackStore.Song(id,owner,"test","bad|name",data.length)));
        check(!store.allowed(new TrackStore.Song(id,owner,"test","long",TrackStore.MAX+1600)));
        store.publish(song,data);
        check(!store.allowed(song));
        store=new TrackStore(dir);
        check(store.list().equals(java.util.List.of(song)));
        check(java.util.Arrays.equals(store.load(id),data));
        try { store.remove(id,UUID.randomUUID()); throw new AssertionError(); }
        catch (java.io.IOException expected) {}
        store.remove(id,owner);
        check(new TrackStore(dir).list().isEmpty());
        Files.delete(dir);
        var eq=new Equalizer();
        byte[] tone=new byte[6400];
        for (int i=0;i<1600;i++) {
            int n=(int)(3000*Math.sin(i*2*Math.PI*1000/32000));
            tone[i*4]=(byte)n;
            tone[i*4+1]=(byte)(n>>8);
        }
        check(eq.apply(tone)==tone);
        eq.set(2,18);
        check(eq.db[2]==12);
        byte[] boosted=eq.apply(tone);
        check(boosted[6002]==0 && boosted[6003]==0);
        check(pixelpc.client.VoiceAudio.rms(boosted)>3*pixelpc.client.VoiceAudio.rms(tone));
        eq.set(2,-12);
        check(pixelpc.client.VoiceAudio.rms(eq.apply(tone))<pixelpc.client.VoiceAudio.rms(tone)/2);
        eq.preset(0);
        check(eq.apply(tone)==tone);
        System.out.println("Minetify checks passed");
    }
}
