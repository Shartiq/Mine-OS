package pixelpc.client;

import java.lang.reflect.Proxy;
import java.util.Arrays;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import javax.sound.sampled.TargetDataLine;
import pixelpc.Voice;

public final class PrivacyTest {
    // First frame is queued. A second read blocks until the driver is explicitly closed.
    private static void stop(boolean auto,Consumer<VoiceAudio> action) throws Exception {
        var blocked=new CountDownLatch(1);
        var closed=new CountDownLatch(1);
        var finished=new CountDownLatch(1);
        var reads=new java.util.concurrent.atomic.AtomicInteger();
        var line=(TargetDataLine)Proxy.newProxyInstance(PrivacyTest.class.getClassLoader(),
            new Class<?>[]{TargetDataLine.class},(proxy,method,args)->{
                switch (method.getName()) {
                    case "open","start" -> { return null; }
                    case "read" -> {
                        Arrays.fill((byte[])args[0],(byte)12);
                        if (reads.incrementAndGet()==2) {
                            blocked.countDown();
                            if (!closed.await(5,TimeUnit.SECONDS)) throw new AssertionError("Driver stuck");
                        }
                        return Voice.SIZE;
                    }
                    case "close" -> {
                        if (closed.getCount()==0) finished.countDown();
                        closed.countDown();
                        return null;
                    }
                    default -> throw new AssertionError(method.getName());
                }
            });
        var audio=new VoiceAudio(null,()->line);
        if (auto) audio.activate(); else audio.press();
        assert blocked.await(3,TimeUnit.SECONDS) && audio.transmitting();
        action.accept(audio);
        assert !audio.talking() && !audio.transmitting() && audio.poll()==null;
        assert finished.await(3,TimeUnit.SECONDS) && audio.poll()==null && !audio.failed();
    }

    public static void main(String[] args) throws Exception {
        UUID a=UUID.randomUUID(),b=UUID.randomUUID();
        for (String action:new String[]{"mail","mailNews","mailProfile"}) {
            assert MailDelivery.accept(action,a.toString(),a,false);
            assert !MailDelivery.accept(action,a.toString(),b,false);
            assert !MailDelivery.accept(action,a.toString(),a,true);
        }
        assert MailDelivery.accept("temperature","device",b,false);
        for (boolean auto:new boolean[]{false,true}) {
            stop(auto,VoiceAudio::release);
            stop(auto,VoiceAudio::close);
            stop(auto,audio->VoiceAudio.disconnect());
        }
        System.out.println("PASS: delayed mail, guest, manual and automatic mic release, close and disconnect");
    }
}
