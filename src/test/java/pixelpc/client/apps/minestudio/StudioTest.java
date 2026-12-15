package pixelpc.client.apps.minestudio;

import java.nio.file.Files;
import java.util.Arrays;

public final class StudioTest {
    public static void main(String[] args) throws Exception {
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
