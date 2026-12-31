package pixelpc.client.cinema;

import java.net.InetAddress;
import java.net.URI;
import java.net.URLEncoder;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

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
        if (!q.contains(" ") && !q.contains("://") && q.contains(".") && web("https://"+q)) return "https://"+q;
        if (q.startsWith("localhost") && web("http://"+q)) return "http://"+q;
        return "https://www.google.com/search?q="+URLEncoder.encode(q,StandardCharsets.UTF_8);
    }
    // The host of an address in small letters, or an empty text.
    static String host(String url) {
        String host=null;
        try { host=URI.create(url).getHost(); }
        catch (IllegalArgumentException unusual) { /* Real pages use characters that URI rejects. */ }
        if (host==null) {
            // Cut the host out by hand, also for forms that URI does not call a host.
            int from=url.indexOf("://");
            if (from<0) return "";
            int to=from+3;
            while (to<url.length() && "/?#\\".indexOf(url.charAt(to))<0) to++;
            host=url.substring(from+3,to);
            int at=host.lastIndexOf('@');
            if (at>=0) host=host.substring(at+1);
            int port=host.lastIndexOf(':');
            if (port>0 && !host.endsWith("]")) host=host.substring(0,port);
        }
        return host.toLowerCase(Locale.ROOT);
    }

    // Public names may point into the home network as well: fritz.box, 192.168.1.1.nip.io. The answers
    // of the name service are remembered for a while.
    private record Verdict(boolean home,long until) {}
    private static final Map<String,Verdict> verdicts=new ConcurrentHashMap<>();
    static boolean knownHome(String host) { var v=verdicts.get(host); return v!=null && v.home && v.until>System.nanoTime(); }
    static boolean leadsHome(String host) {
        if (host.isEmpty()) return false;
        var old=verdicts.get(host);
        if (old!=null && old.until>System.nanoTime()) return old.home;
        var answer=new CompletableFuture<Boolean>();
        Thread.ofVirtual().name("Cinema name check").start(()->{
            boolean home=false;
            try { for (var a:InetAddress.getAllByName(host)) home|=home("http://"+(a.getAddress().length==16?"["+plain(a.getHostAddress())+"]":a.getHostAddress())+"/"); }
            catch (UnknownHostException | RuntimeException unknown) { /* The browser will say so. */ }
            if (verdicts.size()>2000) verdicts.clear();
            verdicts.put(host,new Verdict(home,System.nanoTime()+300_000_000_000L));
            answer.complete(home);
        });
        // Without an answer in time the page does not open; a second try uses the answer.
        try { return answer.get(2500,TimeUnit.MILLISECONDS); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); return true; }
        catch (ExecutionException | TimeoutException late) { return true; }
    }
    private static String plain(String address) { int zone=address.indexOf('%'); return zone<0?address:address.substring(0,zone); }

    // Devices of the home network. Another player must not reach the router of the person who runs
    // the browser, neither directly nor through a web page.
    static boolean home(String url) {
        String host=host(url);
        if (host.isEmpty()) return false;
        if (host.startsWith("[")) host=host.substring(1,Math.max(1,host.length()-1));
        if (host.endsWith(".")) host=host.substring(0,host.length()-1);
        if (host.contains(":")) {
            // A literal is parsed without a question to the name service.
            try {
                var ip=InetAddress.getByName(plain(host));
                var b=ip.getAddress();
                if (b.length==4) return true;
                boolean low=true;
                for (int i=0;i<12;i++) low&=b[i]==0;
                return low || ip.isLinkLocalAddress() || ip.isSiteLocalAddress() || ip.isMulticastAddress() || (b[0]&0xfe)==0xfc;
            } catch (UnknownHostException damaged) { return true; }
        }
        if (!host.contains(".")) return true; // localhost, router, or an address written as one number
        if (host.endsWith(".local") || host.endsWith(".localhost") || host.endsWith(".lan") || host.endsWith(".internal") || host.endsWith(".home.arpa")) return true;
        var parts=host.split("\\.");
        // Only a last part that is a number makes a browser read the host as an address.
        if (parts.length>4 || !parts[parts.length-1].matches("[0-9]+|0x[0-9a-f]*")) return false;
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
