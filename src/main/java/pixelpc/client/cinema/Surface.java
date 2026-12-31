package pixelpc.client.cinema;

import java.awt.Rectangle;
import java.nio.ByteBuffer;
import org.lwjgl.system.MemoryUtil;

// The current picture of a browser in one block of native BGRA memory. The browser thread writes
// only changed areas. The encoder and the graphics upload read it, each at its own pace.
class Surface {
    interface Upload { void rows(long address,int width,int height,int top,int count); }

    private int width,height;
    private long pixels;
    private long version,changed;
    private int top=Integer.MAX_VALUE,bottom=-1;
    // A drop-down list is painted by the browser as a separate small picture on top.
    private Rectangle popup;
    private long popupPixels;
    private int popupWidth,popupHeight;
    private boolean closed;

    synchronized void paint(boolean isPopup,Rectangle[] areas,ByteBuffer source,int w,int h) {
        if (closed || w<1 || h<1 || w>4096 || h>2304 || source.capacity()<(long)w*h*4) return;
        long from=MemoryUtil.memAddress0(source);
        if (isPopup) {
            if (popup==null) return;
            if (popupWidth!=w || popupHeight!=h) {
                MemoryUtil.nmemFree(popupPixels);
                popupPixels=MemoryUtil.nmemAllocChecked((long)w*h*4);
                popupWidth=w;
                popupHeight=h;
            }
            MemoryUtil.memCopy(from,popupPixels,(long)w*h*4);
            overlay();
            touch(popup.y,popup.y+popupHeight);
            return;
        }
        if (w!=width || h!=height) {
            MemoryUtil.nmemFree(pixels);
            pixels=MemoryUtil.nmemAllocChecked((long)w*h*4);
            width=w;
            height=h;
            // Rows of the old size mean nothing in the new picture.
            top=Integer.MAX_VALUE;
            bottom=-1;
            areas=new Rectangle[]{new Rectangle(0,0,w,h)};
        }
        for (var a:areas) {
            int x0=Math.max(0,a.x),y0=Math.max(0,a.y),x1=Math.min(w,a.x+a.width),y1=Math.min(h,a.y+a.height);
            if (x0>=x1 || y0>=y1) continue;
            if (x0==0 && x1==w) MemoryUtil.memCopy(from+(long)y0*w*4,pixels+(long)y0*w*4,(long)(y1-y0)*w*4);
            else for (int y=y0;y<y1;y++) {
                long offset=((long)y*w+x0)*4;
                MemoryUtil.memCopy(from+offset,pixels+offset,(long)(x1-x0)*4);
            }
            touch(y0,y1);
        }
        overlay();
    }
    private void touch(int y0,int y1) {
        top=Math.min(top,Math.max(0,y0));
        bottom=Math.max(bottom,Math.min(height,y1));
        version++;
        changed=Clock.now();
        notifyAll();
    }
    private void overlay() {
        if (popup==null || popupPixels==0) return;
        int x0=Math.max(0,popup.x),x1=Math.min(width,popup.x+popupWidth);
        if (x0>=x1) return;
        for (int y=0;y<popupHeight;y++) {
            int target=popup.y+y;
            if (target<0 || target>=height) continue;
            MemoryUtil.memCopy(popupPixels+((long)y*popupWidth+x0-popup.x)*4,pixels+((long)target*width+x0)*4,(long)(x1-x0)*4);
        }
    }
    synchronized void popup(Rectangle area) { popup=area; if (area==null) { popupWidth=popupHeight=0; MemoryUtil.nmemFree(popupPixels); popupPixels=0; } }

    synchronized int width() { return width; }
    synchronized int height() { return height; }
    synchronized long version() { return version; }
    // Waits for a change after the given version. Returns the new version.
    synchronized long await(long known,long millis) throws InterruptedException {
        if (version==known && !closed) wait(millis);
        return version;
    }
    synchronized void wake() { notifyAll(); }

    // Gives the encoder a stable view. Returns the time of the last change, or -1 when the size differs.
    synchronized long read(int w,int h,VideoEncoder encoder) {
        // Encoders need even sizes, so an odd last row or column is left out.
        if (closed || pixels==0 || w!=(width&~1) || h!=(height&~1)) return -1;
        encoder.load(pixels,width*4);
        return changed;
    }
    // Hands the changed rows to the graphics thread. Without a change nothing is uploaded.
    synchronized void upload(boolean everything,Upload out) {
        if (closed || pixels==0) return;
        int y0=everything?0:top,y1=Math.min(height,everything?height:bottom);
        if (y0<y1) out.rows(pixels+(long)y0*width*4,width,height,y0,y1-y0);
        top=Integer.MAX_VALUE;
        bottom=-1;
    }

    synchronized void close() {
        closed=true;
        MemoryUtil.nmemFree(pixels);
        MemoryUtil.nmemFree(popupPixels);
        pixels=popupPixels=0;
        notifyAll();
    }
}
