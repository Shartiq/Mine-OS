package pixelpc.client.cinema;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

// Rules for addresses in the projector's browser.
final class Address {
    static final String HOME="https://www.youtube.com/";
    private Address() {}

    static boolean web(String s) {
        if (s==null || s.length()>2040) return false;
        try {
            var uri=URI.create(s);
            return uri.getHost()!=null && uri.getUserInfo()==null && ("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()));
        } catch (IllegalArgumentException bad) { return false; }
    }
    // Text of the address field: an address, a domain, or a search.
    static String resolve(String text) {
        String q=text.strip();
        if (web(q)) return q;
        if (!q.contains(" ") && q.contains(".") && web("https://"+q)) return "https://"+q;
        if (q.startsWith("localhost") && web("http://"+q)) return "http://"+q;
        return "https://www.google.com/search?q="+URLEncoder.encode(q,StandardCharsets.UTF_8);
    }
    // Devices of the home network. Another player must not reach the router of the person who runs
    // the browser, neither directly nor through a web page.
    static boolean home(String url) {
        String host=null;
        try { host=URI.create(url).getHost(); }
        catch (IllegalArgumentException unusual) { /* Real pages use characters that URI rejects. */ }
        if (host==null) {
            // Cut the host out by hand, also for forms that URI does not call a host.
            int from=url.indexOf("://");
            if (from<0) return false;
            int to=from+3;
            while (to<url.length() && "/?#\\".indexOf(url.charAt(to))<0) to++;
            host=url.substring(from+3,to);
            int at=host.lastIndexOf('@');
            if (at>=0) host=host.substring(at+1);
            int port=host.lastIndexOf(':');
            if (port>0 && !host.endsWith("]")) host=host.substring(0,port);
            if (host.isEmpty()) return false;
        }
        host=host.toLowerCase(Locale.ROOT);
        if (host.startsWith("[")) host=host.substring(1,Math.max(1,host.length()-1));
        if (host.endsWith(".")) host=host.substring(0,host.length()-1);
        if (host.contains(":")) return host.equals("::1") || host.equals("::") || host.startsWith("fc") || host.startsWith("fd") || host.startsWith("fe8") || host.startsWith("fe9")
            || host.startsWith("fea") || host.startsWith("feb") || host.startsWith("::ffff:");
        if (!host.contains(".")) return true; // localhost, router, or an address written as one number
        if (host.endsWith(".local") || host.endsWith(".localhost") || host.endsWith(".lan") || host.endsWith(".internal") || host.endsWith(".home.arpa")) return true;
        var parts=host.split("\\.");
        if (parts.length>4) return false;
        int[] n=new int[parts.length];
        for (int i=0;i<parts.length;i++) {
            // Octal and hexadecimal forms are also numbers for a browser.
            if (parts[i].startsWith("0x") || parts[i].length()>1 && parts[i].matches("0[0-7]+")) return true;
            if (!parts[i].matches("[0-9]{1,9}")) return false;
            n[i]=Integer.parseInt(parts[i]);
        }
        if (n.length<4) return true;
        return n[0]==0 || n[0]==10 || n[0]==127 || n[0]==169 && n[1]==254 || n[0]==172 && n[1]>=16 && n[1]<32 || n[0]==192 && n[1]==168
            || n[0]==100 && n[1]>=64 && n[1]<128 || n[0]>=224;
    }
}
