package pixelpc.client;

import java.util.ArrayList;
import java.util.List;

public final class PowerChimeTest implements PowerChime.Output {
    private final PowerChime chime=new PowerChime();
    private final List<Float> notes=new ArrayList<>();
    private final List<Long> stopped=new ArrayList<>();
    private float expected=.32f;

    public Runnable play(long position,float pitch,float volume) {
        assert volume==expected;
        notes.add(pitch);
        return ()->stopped.add(position);
    }

    private void ticks(int count) {
        for (int i=0;i<count;i++) chime.tick(this);
    }

    private void check() {
        chime.start(1,true);
        ticks(2);
        chime.start(1,true);
        DesktopAudio.set(50);
        expected=.16f;
        ticks(60);
        assert notes.equals(List.of(.75f,1f,1.25f,1.5f));
        notes.clear();
        chime.start(1,false);
        ticks(60);
        assert notes.equals(List.of(1.25f,1f,.75f));
        notes.clear();

        DesktopAudio.set(0);
        chime.start(1,true);
        DesktopAudio.set(50);
        ticks(10);
        assert notes.isEmpty();

        chime.start(1,true);
        chime.start(2,true);
        ticks(1);
        chime.start(1,false);
        assert stopped.equals(List.of(1L));
        ticks(4);
        assert notes.size()==5 && notes.contains(1.25f);
        DesktopAudio.set(0);
        ticks(1);
        assert stopped.size()==5;
        DesktopAudio.set(50);
        ticks(30);
        assert notes.size()==5;

        chime.start(1,true);
        ticks(1);
        chime.clear();
        ticks(20);
        assert notes.size()==6 && stopped.size()==6;
    }

    public static void main(String[] args) {
        try { new PowerChimeTest().check(); }
        finally { DesktopAudio.set(100); }
        System.out.println("PowerChimeTest OK");
    }
}
