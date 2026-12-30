package pixelpc.client.cinema;

import static org.bytedeco.ffmpeg.global.avcodec.*;
import static org.bytedeco.ffmpeg.global.avutil.*;

import org.bytedeco.ffmpeg.avcodec.AVCodecContext;
import org.bytedeco.ffmpeg.avcodec.AVPacket;
import org.bytedeco.ffmpeg.avutil.AVDictionary;
import org.bytedeco.ffmpeg.avutil.AVFrame;
import org.bytedeco.javacpp.BytePointer;
import org.bytedeco.javacpp.FloatPointer;
import org.bytedeco.javacpp.Pointer;

// Sound compression in 20 ms frames of 48 kHz stereo. Six channels travel as three pairs:
// front, center with bass, and surround.
final class Opus {
    static final int RATE=48000, FRAME=960;
    private Opus() {}

    static final class Encoder implements AutoCloseable {
        private final AVCodecContext context;
        private final AVFrame frame;
        private final AVPacket packet;
        private long samples;

        Encoder(int kbps) {
            var codec=avcodec_find_encoder_by_name("libopus");
            context=avcodec_alloc_context3(codec);
            context.sample_rate(RATE);
            context.sample_fmt(AV_SAMPLE_FMT_FLT);
            av_channel_layout_default(context.ch_layout(),2);
            context.bit_rate(kbps*1000L);
            context.time_base(av_make_q(1,RATE));
            var options=new AVDictionary((Pointer)null);
            av_dict_set(options,"application","audio",0);
            av_dict_set(options,"frame_duration","20",0);
            av_dict_set(options,"vbr","on",0);
            int result=avcodec_open2(context,codec,options);
            av_dict_free(options);
            if (result<0) { avcodec_free_context(context); throw new IllegalStateException("Opus encoder "+result); }
            frame=av_frame_alloc();
            frame.nb_samples(FRAME);
            frame.format(AV_SAMPLE_FMT_FLT);
            frame.sample_rate(RATE);
            av_channel_layout_default(frame.ch_layout(),2);
            av_frame_get_buffer(frame,0);
            packet=av_packet_alloc();
        }
        // One frame of two planes. Returns null while the encoder is filling up.
        byte[] encode(float[] left,float[] right) {
            av_frame_make_writable(frame);
            var mixed=new float[FRAME*2];
            for (int i=0;i<FRAME;i++) { mixed[i*2]=left[i]; mixed[i*2+1]=right[i]; }
            new FloatPointer(frame.data(0)).put(mixed);
            frame.pts(samples);
            samples+=FRAME;
            if (avcodec_send_frame(context,frame)<0) return null;
            byte[] out=null;
            while (avcodec_receive_packet(context,packet)>=0) {
                out=new byte[packet.size()];
                new BytePointer(packet.data()).get(out);
                av_packet_unref(packet);
            }
            return out;
        }
        @Override public void close() {
            avcodec_free_context(context);
            av_frame_free(frame);
            av_packet_free(packet);
        }
    }

    static final class Decoder implements AutoCloseable {
        private final AVCodecContext context;
        private final AVFrame frame;
        private final AVPacket packet;

        Decoder() {
            var codec=avcodec_find_decoder_by_name("libopus");
            if (codec==null) codec=avcodec_find_decoder(AV_CODEC_ID_OPUS);
            context=avcodec_alloc_context3(codec);
            context.sample_rate(RATE);
            av_channel_layout_default(context.ch_layout(),2);
            context.request_sample_fmt(AV_SAMPLE_FMT_FLT);
            int result=avcodec_open2(context,codec,(AVDictionary)null);
            if (result<0) { avcodec_free_context(context); throw new IllegalStateException("Opus decoder "+result); }
            frame=av_frame_alloc();
            packet=av_packet_alloc();
        }
        // Returns {left,right}, or null for damaged data.
        float[][] decode(byte[] data,int offset,int size) {
            if (av_new_packet(packet,size)<0) return null;
            packet.data().put(data,offset,size);
            int sent=avcodec_send_packet(context,packet);
            av_packet_unref(packet);
            if (sent<0 || avcodec_receive_frame(context,frame)<0) return null;
            int n=frame.nb_samples();
            if (n<1 || n>5760) { av_frame_unref(frame); return null; }
            var left=new float[n];
            var right=new float[n];
            switch (frame.format()) {
                case AV_SAMPLE_FMT_FLTP -> {
                    new FloatPointer(frame.data(0)).get(left);
                    new FloatPointer(frame.data(1)).get(right);
                }
                case AV_SAMPLE_FMT_FLT -> {
                    var mixed=new float[n*2];
                    new FloatPointer(frame.data(0)).get(mixed);
                    for (int i=0;i<n;i++) { left[i]=mixed[i*2]; right[i]=mixed[i*2+1]; }
                }
                case AV_SAMPLE_FMT_S16 -> {
                    var mixed=new short[n*2];
                    new org.bytedeco.javacpp.ShortPointer(frame.data(0)).get(mixed);
                    for (int i=0;i<n;i++) { left[i]=mixed[i*2]/32768f; right[i]=mixed[i*2+1]/32768f; }
                }
                default -> { av_frame_unref(frame); return null; }
            }
            av_frame_unref(frame);
            return new float[][]{left,right};
        }
        @Override public void close() {
            avcodec_free_context(context);
            av_frame_free(frame);
            av_packet_free(packet);
        }
    }
}
