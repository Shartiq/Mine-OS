package pixelpc.client;

import java.util.Arrays;
import java.util.UUID;

public final class VoiceLevelsTest {
    public static void main(String[] args) {
        UUID a=UUID.randomUUID(), b=UUID.randomUUID();
        var local=new VoiceLevels();
        var other=new VoiceLevels();
        byte[] pcm={0,-128,-2,127};
        assert local.get(a)==100 && local.get(b)==100;
        local.set(a,-1);
        assert local.get(a)==0;
        assert Arrays.equals(local.mix(a,pcm),new byte[4]);
        assert local.mix(b,pcm)==pcm && other.mix(a,pcm)==pcm;
        assert DesktopAudio.mix(pcm)==pcm;
        local.set(a,50);
        assert Arrays.equals(local.mix(a,pcm),new byte[]{0,-64,-1,63});
        DesktopAudio.set(50);
        assert Arrays.equals(local.mix(a,pcm),new byte[]{0,-32,-1,31});
        assert Arrays.equals(local.mix(b,pcm),DesktopAudio.mix(pcm));
        DesktopAudio.set(100);
        local.set(a,101);
        assert local.get(a)==100 && local.mix(a,pcm)==pcm;
        local.step(a,1);
        assert local.get(a)==100;
        local.step(a,-1);
        assert local.get(a)==95;
        local.set(b,32);
        local.toggle(a);
        local.toggle(b);
        local.step(a,-1);
        assert local.get(a)==0 && local.get(b)==0 && other.get(a)==100;
        local.toggle(a);
        assert local.get(a)==95 && local.get(b)==0;
        local.toggle(b);
        assert local.get(b)==32;
        local.toggle(b);
        local.step(b,1);
        assert local.get(b)==5;
        local.set(a,100);
        local.toggle(a);
        local.toggle(a);
        assert local.get(a)==100;
        assert Arrays.equals(pcm,new byte[]{0,-128,-2,127});
        System.out.println("VoiceLevelsTest OK");
    }
}
