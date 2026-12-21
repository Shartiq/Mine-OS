package pixelpc.client;

import java.util.ArrayList;
import java.util.List;

public final class PowerChimeTest implements PowerChime.Output {
    private final PowerChime chime=new PowerChime();
    private final List<String> notes=new ArrayList<>();
    private final List<Long> stopped=new ArrayList<>();
    private float expected=.85f;

    public Runnable play(long position,String clip,float volume) {
        assert volume==expected;
        notes.add(clip);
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
        expected=.425f;
        ticks(160);
        assert notes.equals(List.of("power_on","post"));
        notes.clear();
        chime.start(1,false);
        ticks(160);
        assert notes.equals(List.of("power_off"));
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
        assert notes.equals(List.of("power_on","power_on","power_off"));
        DesktopAudio.set(0);
        ticks(1);
        assert stopped.size()==3;
        DesktopAudio.set(50);
        ticks(30);
        assert notes.size()==3;

        chime.start(1,true);
        ticks(1);
        chime.clear();
        ticks(20);
        assert notes.size()==4 && stopped.size()==4;
    }

    public static void main(String[] args) {
        try { new PowerChimeTest().check(); }
        finally { DesktopAudio.set(100); }
        System.out.println("PowerChimeTest OK");
    }
}
