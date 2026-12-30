package pixelpc.client.cinema;

import java.nio.ByteBuffer;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import org.lwjgl.system.MemoryUtil;

// One decoded frame: three tightly packed planes in native memory, reused through a small pool.
final class Picture {
    // Matrix and range as the shader expects them.
    static final int BT601=0, BT709=1, FULL_RANGE=2;
    final int width,height;
    final ByteBuffer y,u,v;
    long time;
    int color;
    private final Pool pool;

    private Picture(Pool pool,int width,int height) {
        this.pool=pool; this.width=width; this.height=height;
        int half=((width+1)/2)*((height+1)/2);
        y=MemoryUtil.memAlloc(width*height);
        u=MemoryUtil.memAlloc(half);
        v=MemoryUtil.memAlloc(half);
    }
    int chromaWidth() { return (width+1)/2; }
    int chromaHeight() { return (height+1)/2; }
    void release() { pool.give(this); }
    private void free() {
        MemoryUtil.memFree(y);
        MemoryUtil.memFree(u);
        MemoryUtil.memFree(v);
    }

    static final class Pool {
        private final ConcurrentLinkedQueue<Picture> spare=new ConcurrentLinkedQueue<>();
        private volatile boolean closed;
        // Pictures alive outside the pool plus spare ones, to notice leaks in tests.
        final AtomicInteger alive=new AtomicInteger();

        Picture take(int width,int height) {
            Picture p;
            while ((p=spare.poll())!=null) {
                if (p.width==width && p.height==height) return p;
                p.free();
                alive.decrementAndGet();
            }
            alive.incrementAndGet();
            return new Picture(this,width,height);
        }
        private void give(Picture p) {
            if (closed || spare.size()>=6) { p.free(); alive.decrementAndGet(); }
            else {
                spare.add(p);
                // Closed in this very moment by another thread.
                if (closed) close();
            }
        }
        void close() {
            closed=true;
            for (Picture p;(p=spare.poll())!=null;) { p.free(); alive.decrementAndGet(); }
        }
    }
}
