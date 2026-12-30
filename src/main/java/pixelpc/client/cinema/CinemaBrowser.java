package pixelpc.client.cinema;

import de.keksuccino.rinku.OSPlatform;
import de.keksuccino.rinku.Rinku;
import java.awt.Rectangle;
import java.nio.ByteBuffer;
import java.security.SecureRandom;
import java.util.Map;
import java.util.Vector;
import java.util.concurrent.ConcurrentHashMap;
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
        // Lines that the helper script writes for us: "media playing time length", and "format" for
        // a film that this build of Chromium cannot decode.
        void script(String line);
        // A password field got or lost the focus.
        void fields();
        void crashed();
    }

    private final Surface surface;
    private final Events events;
    private final CefRequestContext profile;
    // Every frame gets its own secret word for its reports, so that an advertisement cannot speak
    // for the page around it. The value is the last time a password field of the frame had the focus.
    private final Map<String,Long> tokens=new ConcurrentHashMap<>();
    private static final SecureRandom random=new SecureRandom();
    private volatile String typed="";
    private double scale=1;
    private int buttons,clicks=1;
    private long pressed;
    private double pressX,pressY;
    private volatile boolean closing;
    private volatile String current="";

    // Must be called on the render thread, like every creation of a Rinku browser.
    static CinemaBrowser create(String url,boolean own,int height,int fps,boolean surround,Surface surface,Events events) {
        if (!Rinku.isInitialized()) throw new IllegalStateException("Rinku is not ready");
        var client=Rinku.getApp().getHandle().createClient();
        // No cache path: everything stays in memory.
        var profile=CefRequestContext.createContext(new CefRequestContextSettings(),null);
        var settings=new CefBrowserSettings();
        settings.windowless_frame_rate=fps;
        var browser=new CinemaBrowser(client,url,profile,settings,surface,events);
        browser.scale=height/(double)HEIGHT;
        browser.current=url;
        browser.typed=own?Address.host(url):"";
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
            // Without focus the page neither accepts keys nor reports its password fields.
            if (!closing) setFocus(true);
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
    // Only an address typed on this computer may lead into the home network, and only to that device.
    void open(String url,boolean own) {
        if (closing || !Address.web(url) || !own && Address.home(url)) return;
        typed=own?Address.host(url):"";
        current=url;
        loadURL(url);
    }
    String address() { return current; }

    // ---------------------------------------------------------------- helper script

    // Reports focus on password fields (again and again while it lasts, because the field may vanish
    // with its page) and the state of the main video. Values reach us through
    // console lines with a secret prefix, nothing is added to the visible page.
    private String helper() {
        if (tokens.size()>2000) tokens.clear();
        String token=Long.toHexString(random.nextLong())+Long.toHexString(random.nextLong());
        tokens.put(token,0L);
        return """
            (()=>{if(window.__c)return;Object.defineProperty(window,'__c',{value:1});
            const t='%s ',log=console.debug.bind(console),say=s=>log(t+s);
            const secret=()=>{let a=document.activeElement;while(a&&a.shadowRoot&&a.shadowRoot.activeElement)a=a.shadowRoot.activeElement;
            return !!(a&&a.tagName==='INPUT'&&(a.type==='password'||/one-time-code|cc-|password/.test(a.autocomplete||'')))};
            let on=false;const check=beat=>{const v=secret();if(v!==on||v&&beat){on=v;say('pw '+(v?1:0))}};
            for(const n of ['focusin','focusout','pointerup','keydown'])addEventListener(n,()=>{check();queueMicrotask(check)},true);
            addEventListener('error',e=>{const v=e.target;if(!v||!v.tagName)return;const m=v.tagName==='SOURCE'?v.parentElement:v;
            if(m&&/^(VIDEO|AUDIO)$/.test(m.tagName)&&(m.error&&m.error.code>=3||v.tagName==='SOURCE'&&m.networkState===3))say('format')},true);
            const best=()=>[...document.querySelectorAll('video,audio')].filter(v=>v.readyState>0).sort((a,b)=>(b.videoWidth||0)*(b.paused?1:4)-(a.videoWidth||0)*(a.paused?1:4))[0];
            Object.defineProperty(window,'__v',{value:best});let last='';
            setInterval(()=>{check(true);const v=best();const s=v?'media '+(v.paused?0:1)+' '+Math.floor(v.currentTime)+' '+(isFinite(v.duration)?Math.floor(v.duration):0):'media none';if(s!==last){last=s;if(v||window===top)say(s)}},500);
            })()""".formatted(token);
    }
    // The script repeats its report while the field has the focus.
    boolean secret() {
        long now=Clock.now();
        for (long seen:tokens.values()) if (now-seen<2500) return true;
        return false;
    }
    void script(String code) { if (!closing) executeJavaScript(code,"",0); }
    void playPause() { script("(()=>{const v=window.__v&&window.__v();if(v){v.paused?v.play():v.pause()}})()"); }
    void seek(int seconds) { script("(()=>{const v=window.__v&&window.__v();if(v)v.currentTime=Math.max(0,v.currentTime+("+seconds+"))})()"); }
    // After a change of the person who runs the show the film goes on where it was.
    void resumeAt(int second) {
        script("(()=>{let n=0;const id=setInterval(()=>{const v=window.__v&&window.__v();if(v&&v.readyState>0&&v.duration>"+second+"){v.currentTime="+second+";v.play();clearInterval(id)}if(++n>60)clearInterval(id)},500)})()");
    }

    // Chromium also plays every sound itself until its audio handler is connected, which happens a
    // moment after the sound begins. The page is muted for the computer; the handler still hears it.
    private void quiet() { if (!closing) setAudioMuted(true); }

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
                if (!frame.isMain()) return;
                current=url;
                // A public page after a device of the home network must not reach that device.
                if (!Address.host(url).equals(typed)) typed="";
                events.address(url);
            }
            @Override public void onTitleChange(CefBrowser b,String title) { events.title(title); }
            @Override public boolean onConsoleMessage(CefBrowser b,CefSettings.LogSeverity level,String text,String source,int line) {
                if (text==null || text.length()>200) return true;
                int cut=text.indexOf(' ');
                String token=cut<0?"":text.substring(0,cut),said=text.substring(cut+1);
                if (!tokens.containsKey(token)) return true;
                if (said.startsWith("pw ")) { tokens.replace(token,said.equals("pw 1")?Clock.now():0L); events.fields(); }
                else events.script(said);
                return true;
            }
        });
        client.addLoadHandler(new CefLoadHandlerAdapter() {
            @Override public void onLoadingStateChange(CefBrowser b,boolean busy,boolean back,boolean forward) { quiet(); events.loading(busy,back,forward); }
            @Override public void onLoadStart(CefBrowser b,CefFrame frame,CefRequest.TransitionType type) { 
                quiet();
                // The frames of the last page are gone, and their password fields with them.
                if (frame.isMain()) { tokens.clear(); events.fields(); }
                frame.executeJavaScript(helper(),"",0);
            }
            @Override public void onLoadEnd(CefBrowser b,CefFrame frame,int status) { frame.executeJavaScript(helper(),"",0); }
            @Override public void onLoadError(CefBrowser b,CefFrame frame,CefLoadHandler.ErrorCode code,String text,String url) {
                // A cancelled load is a normal part of browsing.
                if (frame.isMain() && code!=CefLoadHandler.ErrorCode.ERR_ABORTED) events.failed(url,code.getCode(),text);
            }
        });
        client.addLifeSpanHandler(new CefLifeSpanHandlerAdapter() {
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
                return !(url.startsWith("https:") || url.startsWith("http:") || url.startsWith("about:") || url.startsWith("blob:") || url.startsWith("data:")) || blocked(url)
                    || url.startsWith("http") && !Address.host(url).equals(typed) && Address.leadsHome(Address.host(url));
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
    private boolean blocked(String url) {
        return (url.startsWith("http") || url.startsWith("ws")) && !Address.host(url).equals(typed) && (Address.home(url) || Address.knownHome(Address.host(url)));
    }

    void shut() {
        if (closing) return;
        closing=true;
        // Closes the page and, once it is gone, the client with its handlers.
        getClient().dispose();
    }
    boolean closing() { return closing; }
    // The native page is gone: now its profile can be released too.
    @Override public void onBeforeClose() {
        super.onBeforeClose();
        try { profile.dispose(); }
        catch (RuntimeException | LinkageError ignored) { /* Already released with the browser. */ }
    }
}
