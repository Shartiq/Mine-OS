package pixelpc.client.cinema;

import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;

// One line of text with a cursor, a selection and the clipboard.
final class PanelField {
    private final int limit;
    private String text="";
    private int cursor,anchor,from;
    private long touched;

    PanelField(int limit) { this.limit=limit; }
    String text() { return text; }
    void set(String s) { text=s.length()>limit?s.substring(0,limit):s; cursor=anchor=text.length(); from=0; }
    void selectAll() { anchor=0; cursor=text.length(); touched=Clock.now(); }

    private void replace(String s) {
        int a=Math.min(cursor,anchor),b=Math.max(cursor,anchor);
        var clean=new StringBuilder();
        s.codePoints().forEach(c->{ if (!Character.isISOControl(c) && c!='§') clean.appendCodePoint(c); });
        int room=limit-(text.length()-(b-a));
        if (clean.length()>room) clean.setLength(Math.max(0,room));
        text=text.substring(0,a)+clean+text.substring(b);
        cursor=anchor=a+clean.length();
        touched=Clock.now();
    }
    void type(String s) { replace(s); }
    // Returns false for keys that mean something to the window: Enter, Escape, Tab.
    boolean key(KeyEvent e) {
        touched=Clock.now();
        boolean shift=(e.modifiers()&1)!=0,word=(e.modifiers()&(net.minecraft.util.Util.getPlatform()==net.minecraft.util.Util.OS.OSX?4:2))!=0;
        var clipboard=Minecraft.getInstance().keyboardHandler;
        if (e.isSelectAll()) { selectAll(); return true; }
        if (e.isCopy() || e.isCut()) {
            if (cursor!=anchor) clipboard.setClipboard(text.substring(Math.min(cursor,anchor),Math.max(cursor,anchor)));
            if (e.isCut() && cursor!=anchor) replace("");
            return true;
        }
        if (e.isPaste()) { replace(clipboard.getClipboard()); return true; }
        switch (e.key()) {
            case 259 -> { if (cursor==anchor) anchor=word?jump(-1):step(-1); replace(""); }
            case 261 -> { if (cursor==anchor) anchor=word?jump(1):step(1); replace(""); }
            case 263 -> move(!shift && cursor!=anchor?Math.min(cursor,anchor):word?jump(-1):step(-1),shift);
            case 262 -> move(!shift && cursor!=anchor?Math.max(cursor,anchor):word?jump(1):step(1),shift);
            case 268 -> move(0,shift);
            case 269 -> move(text.length(),shift);
            default -> { return false; }
        }
        return true;
    }
    private void move(int to,boolean select) { cursor=to; if (!select) anchor=to; }
    private int step(int by) {
        if (by<0) return cursor==0?0:text.offsetByCodePoints(cursor,-1);
        return cursor==text.length()?cursor:text.offsetByCodePoints(cursor,1);
    }
    private int jump(int by) {
        int i=cursor;
        while (by<0 && i>0 && !Character.isLetterOrDigit(text.charAt(i-1))) i--;
        while (by<0 && i>0 && Character.isLetterOrDigit(text.charAt(i-1))) i--;
        while (by>0 && i<text.length() && !Character.isLetterOrDigit(text.charAt(i))) i++;
        while (by>0 && i<text.length() && Character.isLetterOrDigit(text.charAt(i))) i++;
        return i;
    }

    void click(PanelUi ui,double x) {
        int best=from;
        for (int i=from;i<=text.length();i++) {
            double at=ui.width(text.substring(from,i),false);
            if (at>x+2.4) break;
            best=i;
        }
        cursor=anchor=best;
        touched=Clock.now();
    }
    void draw(PanelUi ui,int x,int y,int w) {
        cursor=Math.min(cursor,text.length());
        anchor=Math.min(anchor,text.length());
        // Keep the cursor inside the visible part.
        if (cursor<from) from=cursor;
        while (from<cursor && ui.width(text.substring(from,cursor),false)>w-2) from++;
        while (from>0 && ui.width(text.substring(from-1),false)<w-2) from--;
        String shown=text.substring(from);
        int n=shown.length();
        while (n>0 && ui.width(shown.substring(0,n),false)>w) n=Math.min(n-1,(int)(n*.9));
        while (n<shown.length() && ui.width(shown.substring(0,n+1),false)<=w) n++;
        shown=shown.substring(0,n);
        int a=Math.clamp(Math.min(cursor,anchor)-from,0,n),b=Math.clamp(Math.max(cursor,anchor)-from,0,n);
        if (b>a) ui.rect(x+ui.width(shown.substring(0,a),false),y-1.5,ui.width(shown.substring(a,b),false),11,0xff2c5f7d);
        ui.text(shown,x,y,PanelUi.WHITE,false);
        if ((Clock.now()-touched)%1000<560) ui.rect(x+ui.width(shown.substring(0,Math.clamp(cursor-from,0,n)),false),y-1.5,.8,11,PanelUi.AQUA);
    }
}
