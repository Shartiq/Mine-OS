package pixelpc.client.apps.minecord;

import pixelpc.VideoFrame;
import java.util.Arrays;

public final class TvSignalTest {
    public static void main(String[] args) {
        var signal=new TvSignal();
        assert signal.lost() && !signal.expired();
        byte[] first=signal.noise().clone();
        assert first.length==VideoFrame.SIZE && !Arrays.equals(first,signal.noise());
        signal.received();
        for (int i=0;i<14;i++) signal.tick();
        assert !signal.lost();
        signal.tick();
        assert signal.lost() && !signal.expired();
        signal.received();
        assert !signal.lost();
        for (int i=0;i<59;i++) signal.tick();
        assert signal.lost() && !signal.expired();
        signal.tick();
        assert signal.expired();
        System.out.println("TV static, signal recovery and timeout passed");
    }
}
