package pixelpc.client.cinema;

import static org.bytedeco.ffmpeg.global.avcodec.*;
import static org.bytedeco.ffmpeg.global.avutil.*;

import java.util.function.Consumer;
import org.bytedeco.ffmpeg.avcodec.AVCodecContext;
import org.bytedeco.ffmpeg.avcodec.AVPacket;
import org.bytedeco.ffmpeg.avutil.AVBufferRef;
import org.bytedeco.ffmpeg.avutil.AVDictionary;
import org.bytedeco.ffmpeg.avutil.AVFrame;
import org.bytedeco.javacpp.BytePointer;
import org.bytedeco.javacpp.IntPointer;
import org.bytedeco.javacpp.Pointer;
import org.lwjgl.system.MemoryUtil;

// Decodes one stream on the calling thread and hands out pooled planes.
final class VideoDecoder implements AutoCloseable {
    private final int wire;
    private AVCodecContext context;
    private AVFrame frame,copied;
    private AVPacket packet;
    private AVBufferRef device;
    // Kept in a field: the native side calls it for the life of the context.
    private AVCodecContext.Get_format_AVCodecContext_IntPointer chooser;
    private int deviceFormat=AV_PIX_FMT_NONE;
    private final Picture.Pool pool;
    private boolean hardware;

    static VideoDecoder open(int wire,boolean hardware,Picture.Pool pool) {
        var decoder=new VideoDecoder(wire,pool);
        if (hardware && decoder.start(true)) return decoder;
        decoder.close();
        decoder=new VideoDecoder(wire,pool);
        if (decoder.start(false)) return decoder;
        decoder.close();
        return null;
    }
    private VideoDecoder(int wire,Picture.Pool pool) { this.wire=wire; this.pool=pool; }
    int wire() { return wire; }
    boolean hardware() { return hardware; }

    private boolean start(boolean useDevice) {
        var codec=avcodec_find_decoder(wire==VideoEncoder.H264?AV_CODEC_ID_H264:AV_CODEC_ID_VP9);
        if (codec==null) return false;
        context=avcodec_alloc_context3(codec);
        context.flags(context.flags()|AV_CODEC_FLAG_LOW_DELAY);
        // A hostile stream must not claim a huge picture and take all memory.
        context.max_pixels(4096L*2304);
        // Slices of one frame may be decoded in parallel, but frames are never held back.
        context.thread_type(2);
        context.thread_count(Math.clamp(Runtime.getRuntime().availableProcessors()/4,1,4));
        if (useDevice) {
            int type,format;
            if (Pointer.isNull(context)) return false;
            String os=System.getProperty("os.name","").toLowerCase(java.util.Locale.ROOT);
            if (os.contains("win")) { type=AV_HWDEVICE_TYPE_D3D11VA; format=AV_PIX_FMT_D3D11; }
            else if (os.contains("mac")) { type=AV_HWDEVICE_TYPE_VIDEOTOOLBOX; format=AV_PIX_FMT_VIDEOTOOLBOX; }
            else { type=AV_HWDEVICE_TYPE_VAAPI; format=AV_PIX_FMT_VAAPI; }
            device=new AVBufferRef((Pointer)null);
            if (av_hwdevice_ctx_create(device,type,(BytePointer)null,(AVDictionary)null,0)<0) return false;
            context.hw_device_ctx(av_buffer_ref(device));
            deviceFormat=format;
            chooser=new AVCodecContext.Get_format_AVCodecContext_IntPointer() {
                @Override public int call(AVCodecContext c,IntPointer formats) {
                    for (long i=0;formats.get(i)!=AV_PIX_FMT_NONE;i++) if (formats.get(i)==format) return format;
                    return formats.get(0);
                }
            };
            context.get_format(chooser);
            context.thread_count(1);
        }
        if (avcodec_open2(context,codec,(AVDictionary)null)<0) return false;
        frame=av_frame_alloc();
        copied=av_frame_alloc();
        packet=av_packet_alloc();
        hardware=useDevice;
        return true;
    }

    // Returns false when the data could not be decoded and a key frame is needed.
    boolean decode(byte[] data,int offset,long time,Consumer<Picture> out,int width,int height) {
        int size=data.length-offset;
        if (av_new_packet(packet,size)<0) return false;
        packet.data().put(data,offset,size);
        packet.pts(time);
        int sent=avcodec_send_packet(context,packet);
        av_packet_unref(packet);
        if (sent<0) return false;
        boolean clean=true;
        while (avcodec_receive_frame(context,frame)>=0) {
            var source=frame;
            if (frame.format()==deviceFormat) {
                if (av_hwframe_transfer_data(copied,frame,0)<0) { av_frame_unref(frame); return false; }
                copied.colorspace(frame.colorspace());
                copied.color_range(frame.color_range());
                source=copied;
            }
            clean&=(frame.flags()&AVFrame.AV_FRAME_FLAG_CORRUPT)==0;
            // The announced size counts. Anything else is damaged or a trick.
            var picture=source.width()==width && source.height()==height?copy(source):null;
            clean&=picture!=null;
            if (picture!=null) {
                picture.time=frame.pts();
                out.accept(picture);
            }
            av_frame_unref(copied);
            av_frame_unref(frame);
        }
        return clean;
    }

    private Picture copy(AVFrame f) {
        int w=f.width(),h=f.height(),format=f.format();
        boolean nv12=format==AV_PIX_FMT_NV12;
        if (!nv12 && format!=AV_PIX_FMT_YUV420P && format!=AV_PIX_FMT_YUVJ420P || w<16 || h<16 || w>4096 || h>2304) return null;
        var p=pool.take(w,h);
        plane(f.data(0).address(),f.linesize(0),MemoryUtil.memAddress(p.y),w,h);
        int cw=p.chromaWidth(),ch=p.chromaHeight();
        if (nv12) split(f.data(1).address(),f.linesize(1),MemoryUtil.memAddress(p.u),MemoryUtil.memAddress(p.v),cw,ch);
        else {
            plane(f.data(1).address(),f.linesize(1),MemoryUtil.memAddress(p.u),cw,ch);
            plane(f.data(2).address(),f.linesize(2),MemoryUtil.memAddress(p.v),cw,ch);
        }
        int space=f.colorspace();
        p.color=(space==AVCOL_SPC_BT470BG || space==AVCOL_SPC_SMPTE170M?Picture.BT601:Picture.BT709)
            |(f.color_range()==AVCOL_RANGE_JPEG || format==AV_PIX_FMT_YUVJ420P?Picture.FULL_RANGE:0);
        return p;
    }
    private static void plane(long from,int stride,long to,int w,int h) {
        if (stride==w) MemoryUtil.memCopy(from,to,(long)w*h);
        else for (int y=0;y<h;y++) MemoryUtil.memCopy(from+(long)y*stride,to+(long)y*w,w);
    }
    // Interleaved chroma of hardware decoders, eight samples at a time.
    private static void split(long from,int stride,long u,long v,int w,int h) {
        for (int y=0;y<h;y++) {
            long row=from+(long)y*stride;
            int x=0;
            for (;x+4<=w;x+=4) {
                long pair=MemoryUtil.memGetLong(row+x*2L);
                MemoryUtil.memPutInt(u+x,pack(pair));
                MemoryUtil.memPutInt(v+x,pack(pair>>>8));
            }
            for (;x<w;x++) {
                MemoryUtil.memPutByte(u+x,MemoryUtil.memGetByte(row+x*2L));
                MemoryUtil.memPutByte(v+x,MemoryUtil.memGetByte(row+x*2L+1));
            }
            u+=w;
            v+=w;
        }
    }
    private static int pack(long x) {
        x&=0x00ff00ff00ff00ffL;
        x=(x|x>>>8)&0x0000ffff0000ffffL;
        return (int)(x|x>>>16);
    }

    @Override public void close() {
        if (context!=null) { avcodec_free_context(context); context=null; }
        if (frame!=null) { av_frame_free(frame); frame=null; }
        if (copied!=null) { av_frame_free(copied); copied=null; }
        if (packet!=null) { av_packet_free(packet); packet=null; }
        if (device!=null && !Pointer.isNull(device)) av_buffer_unref(device);
        device=null;
        if (chooser!=null) { chooser.close(); chooser=null; }
    }
}
