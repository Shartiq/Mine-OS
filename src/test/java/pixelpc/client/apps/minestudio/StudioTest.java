package pixelpc.client.apps.minestudio;

import java.nio.file.Files;
import java.util.Arrays;

public final class StudioTest {
    private static void library() throws Exception {
        var dir=Files.createTempDirectory("studio-library");
        try {
            var old=dir.resolve("one.mstudio");
            var draft=new Project();
            draft.demo();
            draft.bpm=137;
            byte[] raw=WaveExport.render(draft.pack()), release=WaveExport.release(draft.pack());
            assert release.length%1600==0 && release.length-raw.length<1600;
            assert Arrays.equals(raw,Arrays.copyOf(release,raw.length));
            for (int i=raw.length;i<release.length;i++) assert release[i]==0;
            draft.save(old);
            var lib=StudioLibrary.load(old,"Draft","Demo");
            assert lib.size()==1 && lib.active().project().bpm==137;
            lib.add("Вечер",lib.active().project());
            var copy=lib.active().project();
            copy.bpm=90;
            copy.clear(4,0);
            lib.save(copy);
            assert lib.get(0).project().bpm==137 && lib.get(0).project().start(4,0,12)==0;
            lib.rename(1,"Night");
            assert lib.taken("NIGHT",-1) && lib.suggest("Night").equals("Night 2");
            var reopened=StudioLibrary.load(old,"Draft","Demo");
            assert reopened.active().name().equals("Night") && reopened.active().project().bpm==90;
            assert Arrays.equals(Files.readAllBytes(old),draft.pack());
            var other=StudioLibrary.load(dir.resolve("other.mstudio"),"Draft","Demo");
            assert other.size()==1 && other.active().project().bpm==120;
            String code=StudioLibrary.share(copy);
            other.add("Import",StudioLibrary.parse(code));
            assert Arrays.equals(other.active().project().pack(),copy.pack());
            for (String invalid:new String[]{"oops",code.substring(0,code.length()-8),"MS1:"+"A".repeat(26001)}) {
                try { StudioLibrary.parse(invalid); throw new AssertionError("Invalid code accepted"); }
                catch (java.io.IOException expected) { }
            }
            reopened.select(0);
            reopened.remove(1);
            assert reopened.active().name().equals("Draft");
            try { reopened.remove(0); throw new AssertionError("Removed last song"); }
            catch (java.io.IOException expected) { }
            var wav=WaveExport.write(lib.exports(),"../Song",draft.pack());
            var second=WaveExport.write(lib.exports(),"../Song",draft.pack());
            assert wav.getParent().equals(lib.exports()) && !second.equals(wav);
            try (var stream=javax.sound.sampled.AudioSystem.getAudioInputStream(wav.toFile())) {
                assert stream.getFormat().getSampleRate()==16000 && stream.getFormat().getChannels()==1;
                assert stream.getFrameLength()==16*Synth.stepSamples(draft);
                var samples=stream.readAllBytes();
                assert !Arrays.equals(samples,new byte[samples.length]);
            }
        } finally {
            try (var files=Files.walk(dir)) {
                for (var path:files.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
    }

    public static void main(String[] args) throws Exception {
        library();
        Project p=new Project();
        Synth synth=new Synth();
        synth.start(0);
        assert Arrays.equals(synth.frame(p),new byte[1600]);
        p.demo();
        p.put(4,0,16,6);
        assert p.start(4,5,16)==0 && p.start(4,6,16)<0 && p.start(4,0,12)==0;
        p.copy(0,1);
        p.clear(4,0);
        assert p.start(4,16,16)==16 && p.start(4,0,16)<0;
        p.put(4,15,12,5);
        assert p.notes[4][15][12]==1;
        var folder=Files.createTempDirectory("studio");
        var file=folder.resolve("test.mstudio");
        p.save(file);
        p.save(file);
        var restored=Project.unpack(Files.readAllBytes(file));
        assert Arrays.equals(restored.pack(),p.pack());
        Files.delete(file);
        Files.delete(folder);
        for (int s=0;s<Project.SOUNDS.length;s++) {
            int lane=s<4?0:4;
            p.sound[lane]=s;
            p.solo=lane;
            synth.stop();
            synth.note(p,lane,12,4000);
            assert !Arrays.equals(synth.frame(p),new byte[1600]);
            p.mute[lane]=true;
            assert Arrays.equals(synth.frame(p),new byte[1600]);
            p.mute[lane]=false;
        }
        synth.start(0);
        for (int i=0;i<80;i++) synth.frame(p);
        assert synth.step==31;
        synth.frame(p);
        assert synth.step==0;
        System.out.println("MineStudio: 12 instruments, chords, duration, mute, loop, copy and autosave OK");
    }
}
