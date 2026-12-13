package pixelpc.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.input.KeyEvent;

// Shared text editing for Notes and Minecord, including surrogate pairs.
public abstract class TextApp implements DesktopApp {
    protected final Minecraft mc;
    protected TextApp(Context context) { mc=context.mc(); }
    protected abstract String text();
    protected abstract void update(String value);
    protected abstract int limit();
    protected boolean multiline() { return false; }
    protected void enter() { if (multiline()) type("\n"); }

    public boolean type(String input) {
        int limit=limit();
        StringBuilder out=new StringBuilder(text());
        for (int i=0;i<input.length() && out.length()<limit;) {
            int cp=input.codePointAt(i);
            i+=Character.charCount(cp);
            if (cp=='§' || Character.isISOControl(cp) && !(cp=='\n' && multiline())) continue;
            if (out.length()+Character.charCount(cp)>limit) break;
            out.appendCodePoint(cp);
        }
        update(out.toString());
        return true;
    }

    public boolean key(KeyEvent e) {
        if (e.key()==257 || e.key()==335) { enter(); return true; }
        String value=text();
        if (e.key()==259) {
            if (!value.isEmpty()) update(value.substring(0,value.offsetByCodePoints(value.length(),-1)));
            return true;
        }
        if (e.isPaste()) return type(mc.keyboardHandler.getClipboard());
        if (e.isCopy()) { mc.keyboardHandler.setClipboard(value); return true; }
        return false;
    }
}
