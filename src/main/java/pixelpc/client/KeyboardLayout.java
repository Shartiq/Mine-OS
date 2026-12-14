package pixelpc.client;

import java.util.Locale;
import com.sun.jna.Native;
import com.sun.jna.platform.win32.User32;
import com.sun.jna.win32.StdCallLibrary;

final class KeyboardLayout {
    private interface Languages extends StdCallLibrary {
        int GetLocaleInfoW(int locale,int field,char[] buffer,int length);
    }
    private static final class Windows {
        static final Languages API=Native.load("kernel32",Languages.class);
        static String current() {
            // Thread zero is Minecraft's window thread when called from the client tick.
            var layout=User32.INSTANCE.GetKeyboardLayout(0);
            if (layout==null) return "--";
            char[] language=new char[16];
            int n=API.GetLocaleInfoW(layout.getLanguageIdentifier()&65535,0x59,language,language.length);
            return n>1?Locale.forLanguageTag(new String(language,0,n-1)).getISO3Language().toUpperCase(Locale.ROOT):"--";
        }
    }
    private boolean available=System.getProperty("os.name","").startsWith("Windows");
    String current() {
        if (available) {
            try { return Windows.current(); }
            catch (java.util.MissingResourceException unknown) { return "--"; }
            catch (RuntimeException | LinkageError unavailable) { available=false; }
        }
        return "--";
    }
}
