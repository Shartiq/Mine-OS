package pixelpc.client;

public final class CallTest {
    private static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    public static void main(String[] args) {
        var pads=new Soundboard();
        check(pads.tick()==null);
        pads.cycle(0,-1);
        check(pads.pad(0)==7 && pads.pad(1)==1);
        pads.trigger(0);
        for (int i=0;i<6;i++) {
            pads.trigger(1);
            byte[] frame=pads.tick();
            check(frame.length==1600 && !java.util.Arrays.equals(frame,new byte[1600]));
        }
        check(pads.tick()==null);
        check(VoiceAudio.rms(new byte[1600])==0);
        check(VoiceAudio.rms(new byte[]{0,-128,0,-128})==32768);
        var control=new CallControls();
        control.mute();
        check(control.blocked() && !control.deaf());
        control.deafen();
        control.mute();
        control.deafen();
        check(control.muted() && !control.deaf());
        control.mute();
        control.deafen();
        check(!control.muted() && control.blocked());
        control.deafen();
        check(!control.blocked());
        var gate=new VoiceAudio.Gate();
        byte[] quiet={0,0};
        check(!gate.pass(quiet,900));
        check(gate.pass(new byte[]{0,4},900));
        for (int i=0;i<6;i++) check(gate.pass(quiet,900));
        check(!gate.pass(quiet,900));
        check(!gate.pass(new byte[]{0,4},1200));
        var audio=new VoiceAudio();
        audio.adjust(-100);
        check(audio.threshold()==100 && !audio.talking());
        audio.adjust(100);
        check(audio.threshold()==5000 && audio.poll()==null);
        System.out.println("Minecord call checks passed");
    }
}
