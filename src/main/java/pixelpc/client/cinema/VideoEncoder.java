package pixelpc.client.cinema;

import static org.bytedeco.ffmpeg.global.avcodec.*;
import static org.bytedeco.ffmpeg.global.avutil.*;
import static org.bytedeco.ffmpeg.global.swscale.*;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import org.bytedeco.ffmpeg.avcodec.AVCodecContext;
import org.bytedeco.ffmpeg.avcodec.AVPacket;
import org.bytedeco.ffmpeg.avutil.AVDictionary;
import org.bytedeco.ffmpeg.avutil.AVFrame;
import org.bytedeco.ffmpeg.swscale.SwsContext;
import org.bytedeco.javacpp.BytePointer;
import org.bytedeco.javacpp.DoublePointer;
import org.bytedeco.javacpp.IntPointer;
import org.bytedeco.javacpp.Pointer;
import org.bytedeco.javacpp.PointerPointer;

// Turns browser frames into a video stream. A graphics card encoder is preferred: it costs about
// two milliseconds per frame and almost no processor time. VP9 in software is the fallback.
final class VideoEncoder implements AutoCloseable {
    static final int H264=1, VP9=2;
    record Packet(byte[] data,boolean key,long time) {}
    private record Choice(String name,int wire,int format,boolean hardware) {}
    // NVIDIA and Apple take the browser's BGRA picture directly, so no conversion is needed.
    private static final List<Choice> CHOICES=List.of(
        new Choice("h264_nvenc",H264,AV_PIX_FMT_BGR0,true),
        new Choice("h264_videotoolbox",H264,AV_PIX_FMT_BGRA,true),
        new Choice("h264_mf",H264,AV_PIX_FMT_NV12,true),
        new Choice("h264_qsv",H264,AV_PIX_FMT_NV12,true),
        new Choice("libvpx-vp9",VP9,AV_PIX_FMT_YUV420P,false));
    // Encoders that failed once are not tried again in this session.
    private static final java.util.Set<String> broken=java.util.concurrent.ConcurrentHashMap.newKeySet();

    final int width,height,fps;
    private final Choice choice;
    private int kbps;
    private AVCodecContext context;
    private AVFrame frame;
    private AVPacket packet;
    private SwsContext scale;
    private PointerPointer<Pointer> source;
    private IntPointer stride;
    private byte[] header=new byte[0];
    private long last=Long.MIN_VALUE;

    static VideoEncoder open(int width,int height,int fps,int kbps,boolean hardware) {
        for (var choice:CHOICES) {
            if (choice.hardware && !hardware || broken.contains(choice.name)) continue;
            VideoEncoder encoder=null;
            try {
                encoder=new VideoEncoder(choice,width,height,fps,kbps);
                if (encoder.start()) return encoder;
            } catch (RuntimeException | LinkageError failed) { /* Try the next one. */ }
            broken.add(choice.name);
            if (encoder!=null) encoder.close();
        }
        // A blacklist of everything would leave no encoder after one bad moment.
        broken.remove("libvpx-vp9");
        return null;
    }

    private VideoEncoder(Choice choice,int width,int height,int fps,int kbps) {
        this.choice=choice; this.width=width; this.height=height; this.fps=fps; this.kbps=kbps;
    }
    String name() { return choice.name; }
    int wire() { return choice.wire; }
    boolean hardware() { return choice.hardware; }
    int kbps() { return kbps; }

    private boolean start() {
        var codec=avcodec_find_encoder_by_name(choice.name);
        if (codec==null) return false;
        context=avcodec_alloc_context3(codec);
        context.width(width);
        context.height(height);
        context.pix_fmt(choice.format);
        context.time_base(av_make_q(1,1000));
        context.framerate(av_make_q(fps,1));
        // Key frames are made on request; a long interval keeps the bitrate even.
        context.gop_size(fps*20);
        context.max_b_frames(0);
        rate();
        context.colorspace(AVCOL_SPC_BT709);
        context.color_range(AVCOL_RANGE_MPEG);
        context.color_primaries(AVCOL_PRI_BT709);
        context.color_trc(AVCOL_TRC_BT709);
        var options=new AVDictionary((Pointer)null);
        switch (choice.name) {
            case "h264_nvenc" -> {
                set(options,"preset","p3");
                set(options,"tune","ull");
                set(options,"rc","vbr");
                set(options,"zerolatency","1");
                set(options,"delay","0");
                set(options,"forced-idr","1");
                set(options,"spatial-aq","1");
            }
            case "h264_videotoolbox" -> { set(options,"realtime","1"); set(options,"allow_sw","0"); }
            case "h264_mf" -> { set(options,"scenario","live_streaming"); set(options,"hw_encoding","1"); set(options,"rate_control","ld_vbr"); }
            case "h264_qsv" -> { set(options,"preset","veryfast"); set(options,"async_depth","1"); set(options,"forced_idr","1"); }
            default -> {
                set(options,"deadline","realtime");
                set(options,"cpu-used",height>=1000?"9":"8");
                set(options,"lag-in-frames","0");
                set(options,"row-mt","1");
                set(options,"tile-columns","2");
                context.thread_count(Math.clamp(Runtime.getRuntime().availableProcessors()/3,2,6));
            }
        }
        int result=avcodec_open2(context,codec,options);
        av_dict_free(options);
        if (result<0) return false;
        if (context.extradata_size()>0) {
            header=new byte[context.extradata_size()];
            new BytePointer(context.extradata()).get(header);
        }
        frame=av_frame_alloc();
        frame.width(width);
        frame.height(height);
        frame.format(choice.format);
        frame.colorspace(context.colorspace());
        frame.color_range(context.color_range());
        if (av_frame_get_buffer(frame,0)<0) return false;
        packet=av_packet_alloc();
        if (!direct()) {
            scale=sws_getContext(width,height,AV_PIX_FMT_BGRA,width,height,choice.format,SWS_BILINEAR,null,null,(DoublePointer)null);
            if (scale==null) return false;
            var table=sws_getCoefficients(SWS_CS_ITU709);
            sws_setColorspaceDetails(scale,table,1,table,0,0,1<<16,1<<16);
        }
        source=new PointerPointer<>(4);
        stride=new IntPointer(4);
        return true;
    }
    private static void set(AVDictionary d,String key,String value) { av_dict_set(d,key,value,0); }
    private boolean direct() { return choice.format==AV_PIX_FMT_BGR0 || choice.format==AV_PIX_FMT_BGRA; }
    private void rate() {
        context.bit_rate(kbps*1000L);
        context.rc_max_rate(kbps*1300L);
        context.rc_buffer_size(kbps*600);
    }
    // NVENC changes the bitrate while running. Others need a new encoder.
    boolean retune(int next) {
        if (next==kbps) return true;
        if (!choice.name.equals("h264_nvenc")) return false;
        kbps=next;
        rate();
        return true;
    }

    // A pointer to memory that this class does not own.
    private static final class Raw extends BytePointer {
        Raw(long target) { super((Pointer)null); address=target; }
    }

    // Copies one BGRA picture into the encoder. The caller holds the lock of the pixels only here.
    void load(long address,int lineBytes) {
        av_frame_make_writable(frame);
        if (direct()) {
            int target=frame.linesize(0);
            long out=frame.data(0).address();
            if (target==lineBytes && lineBytes==width*4) org.lwjgl.system.MemoryUtil.memCopy(address,out,(long)lineBytes*height);
            else for (int y=0;y<height;y++) org.lwjgl.system.MemoryUtil.memCopy(address+(long)y*lineBytes,out+(long)y*target,width*4L);
        } else {
            source.put(0,new Raw(address));
            stride.put(0,lineBytes);
            sws_scale(scale,source,stride,0,height,frame.data(),frame.linesize());
        }
    }

    // Encodes the loaded picture. Times must grow, so a repeated picture gets the next millisecond.
    boolean encode(long time,boolean key,Consumer<Packet> out) {
        if (time<=last) time=last+1;
        last=time;
        frame.pts(time);
        frame.pict_type(key?AV_PICTURE_TYPE_I:AV_PICTURE_TYPE_NONE);
        if (key) frame.flags(frame.flags()|AVFrame.AV_FRAME_FLAG_KEY); else frame.flags(frame.flags()&~AVFrame.AV_FRAME_FLAG_KEY);
        if (avcodec_send_frame(context,frame)<0) return false;
        while (avcodec_receive_packet(context,packet)>=0) {
            var data=new byte[packet.size()];
            new BytePointer(packet.data()).get(data);
            boolean first=(packet.flags()&AV_PKT_FLAG_KEY)!=0;
            if (first && choice.wire==H264 && header.length>0 && !parameters(data)) {
                var joined=new byte[header.length+data.length];
                System.arraycopy(header,0,joined,0,header.length);
                System.arraycopy(data,0,joined,header.length,data.length);
                data=joined;
            }
            out.accept(new Packet(data,first,packet.pts()));
            av_packet_unref(packet);
        }
        return true;
    }
    // A key frame must carry its sequence parameters, or late viewers cannot start.
    private static boolean parameters(byte[] d) {
        for (int i=0;i+3<Math.min(d.length,256);i++) if (d[i]==0 && d[i+1]==0 && d[i+2]==1 && (d[i+3]&31)==7) return true;
        return false;
    }

    @Override public void close() {
        if (context!=null) { avcodec_free_context(context); context=null; }
        if (frame!=null) { av_frame_free(frame); frame=null; }
        if (packet!=null) { av_packet_free(packet); packet=null; }
        if (scale!=null) { sws_freeContext(scale); scale=null; }
        if (source!=null) { source.deallocate(); source=null; }
        if (stride!=null) { stride.deallocate(); stride=null; }
    }

    static List<String> available() {
        var out=new ArrayList<String>();
        for (var c:CHOICES) if (avcodec_find_encoder_by_name(c.name)!=null && !broken.contains(c.name)) out.add(c.name);
        return out;
    }
}
