package pixelpc.client.cinema;

import java.nio.file.Path;
import java.util.ArrayList;
import org.lwjgl.system.MemoryUtil;

// Encodes and decodes a moving test picture and a tone with the real FFmpeg libraries.
// Arguments: folder for the libraries (downloaded on first use).
public final class CodecTest {
    private static int px(int x,int y,int t,int c) {
        // Moving gradient with hard edged text-like blocks.
        int v=(x*2+t*6+y*(c+1))&255;
        if (((x+t*4)/40+(y/30))%5==0) v=(x/6+y/6)%2==0?235:20;
        return v;
    }
    private static long paint(long p,int w,int h,int t) {
        for (int y=0;y<h;y++) for (int x=0;x<w;x++) MemoryUtil.memPutInt(p+(y*(long)w+x)*4,px(x,y,t,0)|px(x,y,t,1)<<8|px(x,y,t,2)<<16|0xff000000);
        return p;
    }
    // Error of the luma plane against the painted BGRA picture.
    private static double psnr(Picture p,long source,int w,int h) {
        double sum=0;
        int n=0;
        for (int y=0;y<h;y+=3) for (int x=0;x<w;x+=3) {
            int c=MemoryUtil.memGetInt(source+(y*(long)w+x)*4),b=c&255,g=c>>8&255,r=c>>16&255;
            double kr=(p.color&1)==Picture.BT709?.2126:.299,kb=(p.color&1)==Picture.BT709?.0722:.114;
            double luma=kr*r+(1-kr-kb)*g+kb*b,got=p.y.get(y*w+x)&255;
            if ((p.color&Picture.FULL_RANGE)==0) got=(got-16)*255/219;
            sum+=(luma-got)*(luma-got);
            n++;
        }
        return 10*Math.log10(255*255/(sum/n));
    }

    static void video(boolean hardware,boolean hardwareDecode,int w,int h) {
        var pool=new Picture.Pool();
        try (var encoder=VideoEncoder.open(w,h,30,h>=1000?6000:3000,hardware)) {
            assert encoder!=null && (hardware || !encoder.hardware());
            try (var decoder=VideoDecoder.open(encoder.wire(),hardwareDecode,pool)) {
                assert decoder!=null;
                int n=30;
                long source=MemoryUtil.nmemAllocChecked((long)w*h*4);
                long load=0,encode=0,decode=0,bytes=0;
                int keys=0,shown=0;
                double worst=99;
                for (int i=0;i<n;i++) {
                    paint(source,w,h,i);
                    long t=System.nanoTime();
                    encoder.load(source,w*4);
                    load+=System.nanoTime()-t;
                    var packets=new ArrayList<VideoEncoder.Packet>();
                    t=System.nanoTime();
                    assert encoder.encode(1000+i*33L,i==0 || i==15,packets::add);
                    encode+=System.nanoTime()-t;
                    assert packets.size()==1 : encoder.name()+" delays frames";
                    var packet=packets.getFirst();
                    bytes+=packet.data().length;
                    if (packet.key()) keys++;
                    var pictures=new ArrayList<Picture>();
                    t=System.nanoTime();
                    assert decoder.decode(packet.data(),0,packet.time(),pictures::add);
                    decode+=System.nanoTime()-t;
                    for (var p:pictures) {
                        assert p.width==w && p.height==h && p.time==1000+i*33L;
                        shown++;
                        if (i>3) worst=Math.min(worst,psnr(p,source,w,h));
                        p.release();
                    }
                }
                assert keys>=2 : "key frames "+keys;
                assert shown>=n-1 : "decoded "+shown;
                assert worst>(encoder.hardware()?26:18) : "quality "+worst;
                System.out.printf(java.util.Locale.ROOT,"%-12s %4dp decode=%s: load %.2f ms, encode %.2f ms, decode %.2f ms, %.0f kbit/s, PSNR %.1f dB%n",
                    encoder.name(),h,decoder.hardware()?"gpu":"cpu",load/1e6/n,encode/1e6/n,decode/1e6/n,bytes*8.0*30/n/1000,worst);
                MemoryUtil.nmemFree(source);
            }
        }
        pool.close();
        assert pool.alive.get()==0 : "leaked pictures "+pool.alive.get();
    }

    static void lateJoin() {
        int w=640,h=360;
        var pool=new Picture.Pool();
        long frame=MemoryUtil.nmemAllocChecked((long)w*h*4);
        try (var encoder=VideoEncoder.open(w,h,30,1500,true); var late=VideoDecoder.open(encoder.wire(),false,pool)) {
            int[] shown={0};
            for (int i=0;i<20;i++) {
                paint(frame,w,h,i);
                encoder.load(frame,w*4);
                boolean ask=i==0 || i==10;
                int now=i;
                encoder.encode(i*33L,ask,p->{ if (now>=10 && late.decode(p.data(),0,p.time(),x->{ shown[0]++; x.release(); })) assert now!=10 || p.key(); });
            }
            assert shown[0]>=9 : "late viewer saw "+shown[0];
        }
        MemoryUtil.nmemFree(frame);
        pool.close();
    }

    static void sound() {
        try (var encoder=new Opus.Encoder(128); var decoder=new Opus.Decoder()) {
            double in=0,left=0,right=0;
            int bytes=0,frames=0;
            for (int f=0;f<100;f++) {
                var l=new float[Opus.FRAME];
                var r=new float[Opus.FRAME];
                for (int i=0;i<Opus.FRAME;i++) l[i]=(float)Math.sin((f*Opus.FRAME+i)*2*Math.PI*440/Opus.RATE)*.5f;
                byte[] packet=encoder.encode(l,r);
                if (packet==null) continue;
                bytes+=packet.length;
                var out=decoder.decode(packet,0,packet.length);
                if (out==null || f<10) continue;
                assert out[0].length==Opus.FRAME;
                frames++;
                for (int i=0;i<Opus.FRAME;i++) { in+=.125; left+=out[0][i]*out[0][i]; right+=out[1][i]*out[1][i]; }
            }
            assert frames>80 && Math.abs(left/in-1)<.1 && right/in<.01 : left/in+" "+right/in;
            System.out.printf(java.util.Locale.ROOT,"Opus tone: %d frames, %.0f kbit/s, level %.2f%n",frames,bytes*8.0/2/1000,left/in);
            decoder.decode(new byte[]{1,2,3},0,3); // Damaged data must not crash.
        }
    }

    public static void main(String[] args) {
        MediaRuntime.install(Path.of(args[0]));
        assert MediaRuntime.ready() : MediaRuntime.problem();
        System.out.println("Encoders: "+VideoEncoder.available());
        video(false,false,1280,720);
        video(true,false,1280,720);
        video(true,true,1280,720);
        video(true,false,1920,1080);
        video(true,true,1920,1080);
        video(false,true,1280,720);
        lateJoin();
        sound();
        System.out.println("Cinema codecs OK");
    }
}
