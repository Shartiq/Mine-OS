package pixelpc.client.cinema;

import de.keksuccino.rinku.Rinku;
import java.awt.Rectangle;
import java.nio.ByteBuffer;
import org.cef.CefBrowserSettings;
import org.cef.CefClient;
import org.cef.CefRequestContextSettings;
import org.cef.browser.CefBrowser;
import org.cef.browser.CefBrowserOsr;
import org.cef.browser.CefRequestContext;
import org.cef.handler.CefAudioHandler;
import org.cef.misc.CefAudioParameters;
import org.cef.misc.CefChannelLayout;
import org.cef.misc.DataPointer;

// Adds one feature of the cinema page after another to a plain page, to find the one Chromium refuses.
final class BrowserProbe extends CefBrowserOsr {
    volatile int paints,packets;
    volatile boolean loud;
    private BrowserProbe(CefClient client,String url,CefRequestContext context,CefBrowserSettings settings) { super(client,url,false,context,settings); }
    static BrowserProbe open(String url,boolean rate,boolean audio,CefRequestContext context) {
        var client=Rinku.getApp().getHandle().createClient();
        CefBrowserSettings settings=null;
        if (rate) { settings=new CefBrowserSettings(); settings.windowless_frame_rate=60; }
        var browser=new BrowserProbe(client,url,context,settings);
        if (audio) client.addAudioHandler(new CefAudioHandler() {
            @Override public boolean getAudioParameters(CefBrowser b,CefAudioParameters p) {
                p.setChannelLayout(CefChannelLayout.CEF_CHANNEL_LAYOUT_STEREO); p.setSampleRate(48000); p.setFramesPerBuffer(960); return true;
            }
            @Override public void onAudioStreamStarted(CefBrowser b,CefAudioParameters p,int count) {}
            @Override public void onAudioStreamPacket(CefBrowser b,DataPointer data,int frames,long time) {
                browser.packets++;
                var one=org.lwjgl.system.MemoryUtil.memFloatBuffer(org.lwjgl.system.MemoryUtil.memGetAddress(data.getAddress()),frames);
                for (int i=0;i<frames;i++) if (Math.abs(one.get(i))>CinemaWorldTest.TONE/2) browser.loud=true;
            }
            @Override public void onAudioStreamStopped(CefBrowser b) {}
            @Override public void onAudioStreamError(CefBrowser b,String text) {}
        });
        browser.updateScreenInfo(1,32,8);
        browser.browser_rect_.setBounds(0,0,1280,720);
        browser.setCloseAllowed();
        browser.createImmediately();
        browser.wasResized(1280,720);
        return browser;
    }
    static CefRequestContext memory() { return CefRequestContext.createContext(new CefRequestContextSettings(),null); }
    @Override public void onPaint(CefBrowser browser,boolean popup,Rectangle[] areas,ByteBuffer buffer,int width,int height) { paints++; }
}
