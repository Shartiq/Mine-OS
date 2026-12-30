package pixelpc.client.cinema;

import de.keksuccino.rinku.OSPlatform;
import de.keksuccino.rinku.Rinku;
import java.awt.Rectangle;
import java.nio.ByteBuffer;
import java.util.Vector;
import org.cef.CefBrowserSettings;
import org.cef.CefClient;
import org.cef.CefRequestContextSettings;
import org.cef.CefSettings;
import org.cef.browser.CefBrowser;
import org.cef.browser.CefBrowserOsr;
import org.cef.browser.CefFrame;
import org.cef.browser.CefRequestContext;
import org.cef.callback.CefBeforeDownloadCallback;
import org.cef.callback.CefContextMenuParams;
import org.cef.callback.CefDownloadItem;
import org.cef.callback.CefDownloadItemCallback;
import org.cef.callback.CefFileDialogCallback;
import org.cef.callback.CefJSDialogCallback;
import org.cef.callback.CefMediaAccessCallback;
import org.cef.callback.CefMenuModel;
import org.cef.callback.CefPermissionPromptCallback;
import org.cef.event.CefKeyEvent;
import org.cef.event.CefMouseEvent;
import org.cef.event.CefMouseWheelEvent;
import org.cef.handler.CefAudioHandler;
import org.cef.handler.CefContextMenuHandlerAdapter;
import org.cef.handler.CefDialogHandler;
import org.cef.handler.CefDisplayHandlerAdapter;
import org.cef.handler.CefDownloadHandler;
import org.cef.handler.CefJSDialogHandler;
import org.cef.handler.CefJSDialogHandlerAdapter;
import org.cef.handler.CefLifeSpanHandlerAdapter;
import org.cef.handler.CefLoadHandler;
import org.cef.handler.CefLoadHandlerAdapter;
import org.cef.handler.CefPermissionHandler;
import org.cef.handler.CefRequestHandler;
import org.cef.handler.CefRequestHandlerAdapter;
import org.cef.handler.CefResourceRequestHandler;
import org.cef.handler.CefResourceRequestHandlerAdapter;
import org.cef.misc.BoolRef;
import org.cef.misc.CefAudioParameters;
import org.cef.misc.CefChannelLayout;
import org.cef.misc.DataPointer;
import org.cef.network.CefRequest;
import org.lwjgl.system.MemoryUtil;

// The real Chromium page behind a projector, without a window. It has its own temporary profile:
// cookies and logins are kept apart from the Mineium browser and vanish when the page is closed.
// Only this page is ever captured, never the desktop or another program.
final class CinemaBrowser extends CefBrowserOsr {
    // The page is always laid out for this size. Quality changes the sharpness, not the layout.
    static final int WIDTH=1280, HEIGHT=720;

    interface Events {
        void sound(float[][] channels);
        void address(String url);
        void title(String title);
        void loading(boolean busy,boolean back,boolean forward);
        void failed(String url,int code,String text);
        // Lines that the helper script writes for us: "pw 1", "media playing time length".
        void script(String line);
        void crashed();
    }

    private final Surface surface;
    private final Events events;
    private final CefRequestContext profile;
    private final String token=Long.toHexString(new java.security.SecureRandom().nextLong());
    private double scale=1;
    private int buttons,clicks=1;
    private long pressed;
    private double pressX,pressY;
    private volatile boolean closing,localHost;
    private volatile String current="";

    // Must be called on the render thread, like every creation of a Rinku browser.
    static CinemaBrowser create(String url,int height,int fps,boolean surround,Surface surface,Events events) {
        if (!Rinku.isInitialized()) throw new IllegalStateException("Rinku is not ready");
        var client=Rinku.getApp().getHandle().createClient();
        // No cache path: everything stays in memory.
        var profile=CefRequestContext.createContext(new CefRequestContextSettings(),null);
        var settings=new CefBrowserSettings();
        settings.windowless_frame_rate=fps;
        var browser=new CinemaBrowser(client,url,profile,settings,surface,events);
        browser.scale=height/(double)HEIGHT;
        browser.current=url;
        browser.localHost=Address.home(url);
        browser.install(client,surround);
        browser.updateScreenInfo(browser.scale,32,8);
        browser.browser_rect_.setBounds(0,0,WIDTH,HEIGHT);
        browser.setCloseAllowed();
        browser.createImmediately();
        browser.wasResized(WIDTH,HEIGHT);
        return browser;
    }
    private CinemaBrowser(CefClient client,String url,CefRequestContext profile,CefBrowserSettings settings,Surface surface,Events events) {
        super(client,url,false,profile,settings);
        this.profile=profile;
        this.surface=surface;
        this.events=events;
    }

    // ---------------------------------------------------------------- picture

    @Override public void onPaint(CefBrowser browser,boolean popup,Rectangle[] areas,ByteBuffer buffer,int width,int height) {
        if (!closing && areas!=null && areas.length>0 && buffer!=null) surface.paint(popup,areas,buffer,width,height);
    }
    @Override public void onPopupShow(CefBrowser browser,boolean show) {
        if (!show) { surface.popup(null); invalidate(); }
    }
    @Override public void onPopupSize(CefBrowser browser,Rectangle size) {
        surface.popup(new Rectangle((int)Math.round(size.x*scale),(int)Math.round(size.y*scale),(int)(size.width*scale),(int)(size.height*scale)));
    }
    void sharpness(int height) {
        double next=height/(double)HEIGHT;
        if (closing || Math.abs(next-scale)<.001) return;
        scale=next;
        updateScreenInfo(scale,32,8);
        notifyScreenInfoChanged();
        wasResized(WIDTH,HEIGHT);
        invalidate();
    }
    void rate(int fps) { if (!closing) setWindowlessFrameRate(Math.clamp(fps,1,60)); }
    void repaint() { if (!closing) invalidate(); }

    // ---------------------------------------------------------------- input

    void move(double x,double y) { mouse(503,x,y,0,0); }
    void button(boolean down,int button,double x,double y) {
        // Right and middle are swapped between the game and the browser.
        int b=button==1?2:button==2?1:0,mask=16<<b;
        if (down) {
            buttons|=mask;
            // Two quick presses in one place are a double click: players use it for full screen.
            long now=System.nanoTime();
            clicks=now-pressed<400_000_000L && Math.abs(x-pressX)+Math.abs(y-pressY)<.01 && clicks==1?2:1;
            pressed=now;
            pressX=x;
            pressY=y;
        } else buttons&=~mask;
        mouse(down?1:0,x,y,clicks,b);
    }
    private void mouse(int id,double x,double y,int clicks,int button) {
        if (!closing) sendMouseEvent(new CefMouseEvent(id,(int)(x*WIDTH),(int)(y*HEIGHT),clicks,button,buttons));
    }
    void wheel(double x,double y,double amount,int modifiers) {
        if (closing) return;
        if ((modifiers&2)!=0) { zoom(amount>0?1:-1); return; }
        if (!OSPlatform.getPlatform().isMacOS()) amount=(amount<0?Math.floor(amount):Math.ceil(amount))*3;
        sendMouseWheelEvent(new CefMouseWheelEvent(0,(int)(x*WIDTH),(int)(y*HEIGHT),amount,modifiers));
    }
    void key(boolean down,int key,int scancode,int modifiers) {
        if (closing) return;
        var e=new CefKeyEvent(down?1:0,key,(char)key,modifiers);
        e.scancode=scancode;
        sendKeyEvent(e);
    }
    void type(String text) { if (!closing) for (char c:text.toCharArray()) sendKeyEvent(new CefKeyEvent(2,c,c,0)); }
    void zoom(int step) { if (!closing) setZoomLevel(step==0?0:Math.clamp(getZoomLevel()+step*.5,-4,6)); }
    // Only an address typed on this computer may lead into the home network.
    void open(String url,boolean own) {
        if (closing || !Address.web(url) || !own && Address.home(url)) return;
        localHost=own && Address.home(url);
        current=url;
        loadURL(url);
    }
    String address() { return current; }

    // ---------------------------------------------------------------- helper script

    // Reports focus on password fields and the state of the main video. Values reach us through
    // console lines with a secret prefix, nothing is added to the visible page.
    private String helper() {
        return """
            (()=>{if(window.__c)return;Object.defineProperty(window,'__c',{value:1});
            const t='%s ',say=s=>console.debug(t+s);
            const secret=e=>{const a=e&&e.composedPath&&e.composedPath()[0]||e.target;return !!(a&&a.tagName==='INPUT'&&(a.type==='password'||/one-time-code|cc-|password/.test(a.autocomplete||'')))};
            let on=false;const set=v=>{if(v!==on){on=v;say('pw '+(v?1:0))}};
            addEventListener('focusin',e=>set(secret(e)),true);addEventListener('focusout',()=>set(false),true);
            const best=()=>[...document.querySelectorAll('video,audio')].filter(v=>v.readyState>0).sort((a,b)=>(b.videoWidth||0)*(b.paused?1:4)-(a.videoWidth||0)*(a.paused?1:4))[0];
            Object.defineProperty(window,'__v',{value:best});let last='';
            setInterval(()=>{const v=best();const s=v?'media '+(v.paused?0:1)+' '+Math.floor(v.currentTime)+' '+(isFinite(v.duration)?Math.floor(v.duration):0):'media none';if(s!==last){last=s;if(v||window===top)say(s)}},500);
            })()""".formatted(token);
    }
    void script(String code) { if (!closing) executeJavaScript(code,"",0); }
    void playPause() { script("(()=>{const v=window.__v&&window.__v();if(v){v.paused?v.play():v.pause()}})()"); }
    void seek(int seconds) { script("(()=>{const v=window.__v&&window.__v();if(v)v.currentTime=Math.max(0,v.currentTime+("+seconds+"))})()"); }
    // After a change of the person who runs the show the film goes on where it was.
    void resumeAt(int second) {
        script("(()=>{let n=0;const id=setInterval(()=>{const v=window.__v&&window.__v();if(v&&v.readyState>0&&v.duration>"+second+"){v.currentTime="+second+";v.play();clearInterval(id)}if(++n>60)clearInterval(id)},500)})()");
    }

    // ---------------------------------------------------------------- handlers

    private void install(CefClient client,boolean surround) {
        client.addAudioHandler(new CefAudioHandler() {
            private int channels=2;
            @Override public boolean getAudioParameters(CefBrowser b,CefAudioParameters p) {
                p.setChannelLayout(surround?CefChannelLayout.CEF_CHANNEL_LAYOUT_5_1:CefChannelLayout.CEF_CHANNEL_LAYOUT_STEREO);
                p.setSampleRate(Opus.RATE);
                p.setFramesPerBuffer(Opus.FRAME);
                return true;
            }
            @Override public void onAudioStreamStarted(CefBrowser b,CefAudioParameters p,int count) { channels=count; }
            @Override public void onAudioStreamPacket(CefBrowser b,DataPointer data,int frames,long time) {
                if (closing || frames<1 || frames>8192 || channels<1) return;
                // An array of channel pointers, each to 32 bit samples.
                long table=data.getAddress();
                int n=Math.min(channels,6);
                var sound=new float[Math.max(2,n)][frames];
                for (int c=0;c<n;c++) MemoryUtil.memFloatBuffer(MemoryUtil.memGetAddress(table+(long)c*8),frames).get(sound[c]);
                if (n==1) sound[1]=sound[0].clone();
                events.sound(sound);
            }
            @Override public void onAudioStreamStopped(CefBrowser b) {}
            @Override public void onAudioStreamError(CefBrowser b,String text) {}
        });
        client.addDisplayHandler(new CefDisplayHandlerAdapter() {
            @Override public void onAddressChange(CefBrowser b,CefFrame frame,String url) {
                if (frame.isMain()) { current=url; events.address(url); }
            }
            @Override public void onTitleChange(CefBrowser b,String title) { events.title(title); }
            @Override public boolean onConsoleMessage(CefBrowser b,CefSettings.LogSeverity level,String text,String source,int line) {
                if (text!=null && text.startsWith(token+" ") && text.length()<200) events.script(text.substring(token.length()+1));
                return true;
            }
        });
        client.addLoadHandler(new CefLoadHandlerAdapter() {
            @Override public void onLoadingStateChange(CefBrowser b,boolean busy,boolean back,boolean forward) { events.loading(busy,back,forward); }
            @Override public void onLoadStart(CefBrowser b,CefFrame frame,CefRequest.TransitionType type) { frame.executeJavaScript(helper(),"",0); }
            @Override public void onLoadEnd(CefBrowser b,CefFrame frame,int status) { frame.executeJavaScript(helper(),"",0); }
            @Override public void onLoadError(CefBrowser b,CefFrame frame,CefLoadHandler.ErrorCode code,String text,String url) {
                // A cancelled load is a normal part of browsing.
                if (frame.isMain() && code!=CefLoadHandler.ErrorCode.ERR_ABORTED) events.failed(url,code.getCode(),text);
            }
        });
        client.addLifeSpanHandler(new CefLifeSpanHandlerAdapter() {
            // The audio handler only gets a copy: without this Chromium would also play the film
            // straight into the speakers of the computer. Works only once the native page exists.
            @Override public void onAfterCreated(CefBrowser b) { setAudioMuted(true); }
            // New windows open in the same picture.
            @Override public boolean onBeforePopup(CefBrowser b,CefFrame frame,String url,String name) {
                if (Address.web(url) && !Address.home(url)) loadURL(url);
                return true;
            }
        });
        var guard=new CefResourceRequestHandlerAdapter() {
            @Override public boolean onBeforeResourceLoad(CefBrowser b,CefFrame frame,CefRequest request) { return blocked(request.getURL()); }
        };
        client.addRequestHandler(new CefRequestHandlerAdapter() {
            @Override public boolean onBeforeBrowse(CefBrowser b,CefFrame frame,CefRequest request,boolean gesture,boolean redirect) {
                String url=request.getURL();
                return !(url.startsWith("https:") || url.startsWith("http:") || url.startsWith("about:") || url.startsWith("blob:") || url.startsWith("data:")) || blocked(url);
            }
            @Override public CefResourceRequestHandler getResourceRequestHandler(CefBrowser b,CefFrame frame,CefRequest request,boolean navigation,boolean download,String origin,BoolRef disabled) { return guard; }
            @Override public void onRenderProcessTerminated(CefBrowser b,CefRequestHandler.TerminationStatus status,int code,String text) { events.crashed(); }
        });
        // Camera, microphone, location and the like are always refused.
        client.addPermissionHandler(new CefPermissionHandler() {
            @Override public boolean onRequestMediaAccessPermission(CefBrowser b,CefFrame frame,String origin,int kinds,CefMediaAccessCallback answer) { answer.Cancel(); return true; }
            @Override public boolean onShowPermissionPrompt(CefBrowser b,long id,String origin,int kinds,CefPermissionPromptCallback answer) {
                answer.Continue(org.cef.handler.CefPermissionRequestResult.CEF_PERMISSION_RESULT_DENY);
                return true;
            }
        });
        client.addDownloadHandler(new CefDownloadHandler() {
            @Override public boolean canDownload(CefBrowser b,String url,String method) { return false; }
            @Override public boolean onBeforeDownloadWithDecision(CefBrowser b,CefDownloadItem item,String name,CefBeforeDownloadCallback answer) { return false; }
            @Override public void onDownloadUpdated(CefBrowser b,CefDownloadItem item,CefDownloadItemCallback control) { control.cancel(); }
        });
        client.addDialogHandler(new CefDialogHandler() {
            @Override public boolean onFileDialog(CefBrowser b,FileDialogMode mode,String title,String path,Vector<String> types,CefFileDialogCallback answer) { answer.Cancel(); return true; }
        });
        // System message boxes would open over the game.
        client.addJSDialogHandler(new CefJSDialogHandlerAdapter() {
            @Override public boolean onJSDialog(CefBrowser b,String origin,CefJSDialogHandler.JSDialogType type,String text,String value,CefJSDialogCallback answer,BoolRef suppress) {
                suppress.set(true);
                return false;
            }
            @Override public boolean onBeforeUnloadDialog(CefBrowser b,String text,boolean reload,CefJSDialogCallback answer) { answer.Continue(true,""); return true; }
        });
        client.addContextMenuHandler(new CefContextMenuHandlerAdapter() {
            @Override public void onBeforeContextMenu(CefBrowser b,CefFrame frame,CefContextMenuParams params,CefMenuModel model) { model.clear(); }
        });
    }
    private boolean blocked(String url) { return !localHost && (url.startsWith("http") || url.startsWith("ws")) && Address.home(url); }

    void shut() {
        if (closing) return;
        closing=true;
        close(true);
    }
    boolean closing() { return closing; }
    // The native page is gone: now its client and profile can be released too.
    @Override public void onBeforeClose() {
        super.onBeforeClose();
        try { profile.dispose(); }
        catch (RuntimeException | LinkageError ignored) { /* Already released with the browser. */ }
    }
}
