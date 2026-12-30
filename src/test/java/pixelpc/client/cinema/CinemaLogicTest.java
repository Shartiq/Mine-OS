package pixelpc.client.cinema;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.lang.ref.WeakReference;
import java.net.URI;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.function.Consumer;
import java.util.function.ToDoubleFunction;
import net.minecraft.core.BlockPos;
import pixelpc.cinema.CinemaMedia;
import pixelpc.cinema.CinemaMessage;
import pixelpc.cinema.CinemaState.Quality;

// Parts of the cinema client that need no game, no browser and no native libraries: address rules,
// the choice of quality, joining of video frames, the form of remote input and personal settings.
// cinema.ps1 compiles this file into its test mod too; the game never calls it.
public final class CinemaLogicTest {
    private static final List<String> failures=new ArrayList<>();
    private static final Random random=new Random(26);

    // All groups run even when one check fails, so that a single run shows every problem.
    private static void check(boolean ok,String what) {
        if (ok) return;
        if (failures.size()<40) System.out.println("FAILED "+what);
        failures.add(what);
    }

    // ---------------------------------------------------------------- addresses

    private static void home() {
        String[] home={
            // Loopback in every notation that a browser understands.
            "http://127.0.0.1/","http://127.0.0.1","https://127.0.0.1:8443/x?y#z","http://127.255.255.254/","http://127.1/","http://127.0.1/","http://0x7f.1/","http://0X7F.0.0.1/","http://127.0.0.0x1/",
            "http://0177.0.0.1/","http://0177.1/","http://127.0.0.01/","http://2130706433/","http://0x7f000001/","http://017700000001/","http://0/","http://0.0.0.0:8080/",
            // Private, shared, link-local, multicast and reserved networks.
            "http://10.0.0.1/","http://10.255.255.255/","http://10.1/","http://172.16.0.1/","http://172.31.255.255/","http://192.168.0.1/","http://192.168.257/","http://192.168.1.1:80/login",
            "http://100.64.0.1/","http://100.127.255.255/","http://169.254.169.254/latest/meta-data","http://224.0.0.1/","http://239.255.255.250/","http://255.255.255.255/",
            // A dot at the end, a user name, capital letters.
            "http://127.0.0.1./","http://192.168.0.1.:80/","http://localhost./","http://user@127.0.0.1/","http://user:secret@192.168.0.1:8080/","http://example.com@10.0.0.1/","http://example.com:80@10.0.0.1:81/",
            // Chromium ends the host at a backslash.
            "http://10.0.0.1\\@example.com/","http://10.0.0.1?@example.com/","http://10.0.0.1#@example.com/",
            "http://localhost/","HTTP://LOCALHOST:3000/","http://sub.localhost/","http://router/","http://nas.local/","http://NAS.LOCAL./","http://box.lan/","http://pc.home.arpa/","http://metadata.google.internal/",
            // Paths with characters that the Java parser rejects.
            "http://127.0.0.1/a|b","http://127.0.0.1:8080/{x}","http://[::1]/a|b","http://[::1]:80/a b",
            "ws://127.0.0.1:9222/","wss://192.168.0.5/socket",
            // IPv6.
            "http://[::1]/","http://[::1]:8080/","http://[::]/","http://[fc00::1]/","http://[fd12:3456::1]/","http://[FE80::1]/","http://[fe80::1%25eth0]/","http://[febf::1]/",
            "http://[::ffff:127.0.0.1]/","http://[::ffff:7f00:1]/","http://[::FFFF:192.168.0.1]/","http://[::ffff:c0a8:1]/",
        };
        for (var url:home) check(Address.home(url),"home network is not recognized: "+url);
        // The same IPv6 addresses written without the shortest form. They pass web(), so the check
        // of an address from another player has to know them.
        for (var url:new String[]{"http://[0:0:0:0:0:0:0:1]/","http://[0000:0000:0000:0000:0000:0000:0000:0001]/","http://[0::1]/","http://[::0:1]/","http://[0:0:0:0:0:0:0:0]/",
                "http://[0:0:0:0:0:ffff:127.0.0.1]/","http://[0:0:0:0:0:ffff:7f00:1]/","http://[::0:ffff:192.168.0.1]/"})
            check(Address.home(url),"long IPv6 form of the home network is not recognized: "+url);
        // Odd forms: refused as an address, or known as the home network.
        for (var url:new String[]{"http:127.0.0.1/","http:/127.0.0.1/","http:///127.0.0.1/","http://%31%32%37.0.0.1/","http://127%2e0.0.1/","http://１２７.0.0.1/","http://127。0。0。1/","http://127.0.0.1:80:90/",
                "http://127.0.0\n.1/","\thttp://127.0.0.1/","//127.0.0.1/","http://::1/","http://[::1/","http://127.0.0.1%00.example.com/","http://example.com%2f@127.0.0.1/"})
            check(!Address.web(url) || Address.home(url),"another player can open "+url);
        String[] open={
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=10s","https://youtu.be/x","https://rutube.ru/video/1/","http://example.com:8080/","https://EXAMPLE.com./","https://sub.domain.example.co.uk/",
            "http://8.8.8.8/","https://1.1.1.1/dns-query","http://9.255.255.255/","http://11.0.0.1/","http://126.255.255.255/","http://128.0.0.1/","http://172.15.255.255/","http://172.32.0.1/","http://192.167.0.1/","http://192.169.0.1/",
            "http://100.63.255.255/","http://100.128.0.1/","http://169.253.0.1/","http://169.255.0.1/","http://223.255.255.255/",
            // Names that begin with digits or only look like a private address.
            "https://123.com/","https://163.com/","https://4.example.com/","https://10.example.com/","https://127.example.com/","https://localhost.example.com/","https://mylocalhost.com/","https://local.example/","https://fd.example.com/",
            // A private address in the path or in a parameter is not the host.
            "https://example.com/?next=http://127.0.0.1/","https://example.com/#@192.168.0.1","https://example.com/127.0.0.1","https://example.com/a|b?x={1}","https://example.com\\@10.0.0.1/","wss://example.com/live",
            "http://[2001:4860:4860::8888]/","http://[2606:4700:4700::1111]:443/","https://пример.рф/",
        };
        for (var url:open) check(!Address.home(url),"public address is refused: "+url);
        // Real sites. Only a last part that is a number makes a browser read the host as an address.
        for (var url:new String[]{"https://0x0.st/","https://0xacab.org/","https://007.com/","https://00.example.com/"}) check(!Address.home(url),"public site is taken for an address in the home network: "+url);
        for (var url:new String[]{"about:blank","data:text/html,127.0.0.1","blob:https://example.com/1","","http://"}) check(!Address.home(url),"not a network address: "+url);
    }

    private static void web() {
        for (var url:new String[]{"https://www.youtube.com/","http://example.com","HTTPS://Example.COM/a?b=c#d","https://example.com:8443/","http://localhost:3000/","http://192.168.0.1/","http://[::1]:80/",
            "https://ru.wikipedia.org/wiki/Кино","https://a.example/"+"x".repeat(2000)}) check(Address.web(url),"address is refused: "+url);
        for (var url:new String[]{null,"","youtube.com","//example.com/","file:///C:/Windows/win.ini","ftp://example.com/","javascript:alert(1)","data:text/html,x","about:blank","chrome://version","view-source:https://example.com/",
            "blob:https://example.com/1","https:example.com","https:///x","https://","https://user@example.com/","https://user:secret@example.com/","https://exa mple.com/","https://example.com/a b","ws://example.com/",
            "https://a.example/"+"x".repeat(2040)}) check(!Address.web(url),"address is accepted: "+url);
        check(Address.web(Address.HOME) && !Address.home(Address.HOME),"start page");
    }

    private static final String SEARCH="https://www.google.com/search?q=";
    private static void resolve() {
        String[][] expected={
            {"https://youtu.be/x?t=1","https://youtu.be/x?t=1"},{"  http://example.com/a  ","http://example.com/a"},{"youtube.com","https://youtube.com"},{"example.com:8080/x","https://example.com:8080/x"},
            {"ru.wikipedia.org/wiki/Кино","https://ru.wikipedia.org/wiki/Кино"},{"192.168.1.5:8096","https://192.168.1.5:8096"},{"localhost","http://localhost"},{"localhost:8080/film","http://localhost:8080/film"},
            {"how to cook","https://www.google.com/search?q=how+to+cook"},{"кот",SEARCH+"%D0%BA%D0%BE%D1%82"},{"what is example.com",SEARCH+"what+is+example.com"},{"3.14",SEARCH+"3.14"},{"a&b=c#d",SEARCH+"a%26b%3Dc%23d"},{"",SEARCH},{"   ",SEARCH},
            {"javascript:alert(1)",SEARCH+"javascript%3Aalert%281%29"},{"user@example.com",SEARCH+"user%40example.com"},
        };
        for (var pair:expected) check(Address.resolve(pair[0]).equals(pair[1]),"\""+pair[0]+"\" leads to "+Address.resolve(pair[0]));
        for (var text:new String[]{"http://","...",".","a.","%","%zz.com","\\\\server\\share","C:\\film.mp4","<script>","\u0000","😀","https://a.b/%zz"}) check(Address.web(Address.resolve(text)),"\""+text+"\" leads to "+Address.resolve(text));
        // A full address that web() does not accept: opened as it is, or searched, but never with a
        // second "https://" in front, which leads to a computer with the name "https".
        for (var text:new String[]{"https://пример.рф/","https://my_site.example.com/film","https://user:secret@example.com/","ftp://example.com/","file:///C:/film.mp4"}) {
            var to=Address.resolve(text);
            check(to.equals(text) || !List.of("http","https","ftp","file").contains(String.valueOf(URI.create(to).getHost())),"\""+text+"\" leads to "+to);
        }
    }

    // ---------------------------------------------------------------- quality

    private static Tuner tuner(int height,int fps,int kbps,int personal,boolean hardware) {
        var t=new Tuner();
        t.limits(height,fps,kbps);
        t.personal(personal);
        t.hardware(hardware);
        return t;
    }
    private static void trouble(Tuner t) { t.feedback(4,4,0,false,10); }
    private static void calm(Tuner t) { t.feedback(4,0,0,false,10); }

    private static final java.util.Set<String> told=new java.util.HashSet<>();
    // The same broken limit shows up in many combinations and is reported once.
    private static void limit(boolean ok,String what) { if (!ok && told.add(what)) check(false,what); }

    private static void limits() {
        check(new Tuner().plan().equals(new Tuner.Plan(720,30,2800)),"first plan "+new Tuner().plan());
        // The lowest values are the ones that the server settings allow (CinemaConfig).
        for (int height:new int[]{360,480,600,720,1080,1440,2160}) for (int fps:new int[]{5,24,30,60}) for (int kbps:new int[]{300,350,1000,8000,30000})
            for (int personal:new int[]{480,720,1080,1440}) for (boolean hardware:new boolean[]{true,false}) for (var quality:Quality.values()) {
                var t=tuner(height,fps,kbps,personal,hardware);
                t.quality(quality);
                for (int i=0;i<160;i++) {
                    var p=t.plan();
                    limit(p.height()<=height,"a server limit of "+height+" lines gives "+p.height());
                    limit(p.kbps()<=kbps,"a server limit of "+kbps+" kbit/s gives "+p.kbps());
                    limit(p.fps()<=fps,"a server limit of "+fps+" frames gives "+p.fps());
                    limit(p.height()<=personal,"an own limit of "+personal+" lines gives "+p.height());
                    limit(p.fps()<=quality.fps && (quality==Quality.AUTO || p.height()<=quality.height),"quality "+quality+" gives "+p);
                    limit(hardware || p.height()<=720 && p.fps()<=30,"without a hardware encoder "+p);
                    limit(p.kbps()>0 && p.fps()>0 && p.height()>=Math.min(height,480),"too small "+p);
                    // Calm, trouble and calm again: the limits hold in every state.
                    if (i>=60 && i<75) trouble(t); else calm(t);
                }
            }
        // A fixed choice gets what it asks for when nothing stands against it.
        for (var quality:new Quality[]{Quality.LOW,Quality.MEDIUM,Quality.HIGH,Quality.ULTRA}) {
            var t=tuner(2160,60,30000,1440,true);
            t.quality(quality);
            for (int i=0;i<100;i++) calm(t);
            check(t.plan().equals(new Tuner.Plan(quality.height,quality.fps,Tuner.full(quality.height,quality.fps))),"fixed quality "+quality+" "+t.plan());
        }
    }

    private static void congestion() {
        // Every kind of trouble lowers the bitrate at once.
        for (int kind=0;kind<4;kind++) {
            var t=new Tuner();
            t.feedback(kind==3?0:4,kind==0?2:0,kind==1?4:0,kind>=2,10);
            check(t.plan().kbps()<2800*.8 && t.plan().height()==720,"trouble "+kind+" gives "+t.plan());
        }
        var one=new Tuner();
        one.feedback(10,4,3,false,10);
        check(one.plan().kbps()==2800,"a minority of slow viewers must not lower the picture for all");
        one.feedback(0,0,0,false,0);
        check(one.plan().kbps()==2800,"a show without viewers is no trouble");
        // As long as the line is too slow the bitrate only falls, also when the size changes.
        for (var quality:new Quality[]{Quality.AUTO,Quality.HIGH}) for (int personal:new int[]{1440,480}) {
            var t=tuner(1080,60,8000,personal,true);
            t.quality(quality);
            var first=t.plan();
            for (int i=1;i<=30;i++) {
                var before=t.plan();
                trouble(t);
                check(t.plan().kbps()<=before.kbps(),"second "+i+" of congestion raises "+before+" to "+t.plan()+" in "+quality+" with own limit "+personal);
            }
            check(t.plan().kbps()<first.kbps()*.4 && (quality!=Quality.AUTO || t.plan().height()==480),"30 bad seconds give only "+t.plan());
        }
        // A hiccup costs a few seconds and no change of the size.
        var t=new Tuner();
        trouble(t);
        int back=0;
        while (t.plan().kbps()<2800 && back<100) { calm(t); back++; check(t.plan().height()==720,"a hiccup changed the size"); }
        check(back<=15,"recovery from a hiccup takes "+back+" s");
        // After a long bad time everything returns.
        t=new Tuner();
        for (int i=0;i<60;i++) trouble(t);
        check(t.plan().height()==480 && t.plan().kbps()<=700,"after a bad minute "+t.plan());
        for (int i=0;i<300;i++) calm(t);
        check(t.plan().height()==1080 && t.plan().kbps()==Tuner.full(1080,30),"after five good minutes "+t.plan());
        // Then it judges like at the beginning: one slow second is no reason for a smaller picture.
        t=new Tuner();
        for (int i=0;i<300;i++) trouble(t);
        for (int i=0;i<200;i++) calm(t);
        var before=t.plan();
        t.feedback(4,0,0,false,500);
        check(t.plan().height()==before.height(),"one slow frame second after an old congestion turns "+before+" into "+t.plan());
        // A computer that cannot keep up gets a smaller picture, but not after one slow second.
        t=new Tuner();
        t.feedback(4,0,0,false,60);
        check(t.plan().height()==720,"one slow second");
        for (int i=0;i<10;i++) t.feedback(4,0,0,false,60);
        check(t.plan().height()==480,"slow encoder "+t.plan());
        // A new choice starts from the beginning.
        t=new Tuner();
        for (int i=0;i<20;i++) trouble(t);
        t.quality(Quality.HIGH);
        check(t.plan().equals(new Tuner.Plan(1080,60,7800)),"new choice "+t.plan());
    }

    // Runs the tuner against a line of a fixed speed and an encoder of a fixed speed.
    private static List<Tuner.Plan> run(Tuner t,int seconds,int line,ToDoubleFunction<Tuner.Plan> encoder) {
        var out=new ArrayList<Tuner.Plan>();
        for (int i=0;i<seconds;i++) {
            var p=t.plan();
            out.add(p);
            boolean slow=p.kbps()>line;
            t.feedback(3,slow?3:0,0,false,encoder.applyAsDouble(p));
        }
        return out;
    }
    private static int changes(List<Tuner.Plan> plans) {
        int n=0;
        for (int i=1;i<plans.size();i++) if (plans.get(i).height()!=plans.get(i-1).height()) n++;
        return n;
    }
    private static void steady() {
        // On a line of constant speed the size settles and the line is used reasonably.
        for (int line=400;line<=12_000;line+=100) {
            var plans=run(tuner(1080,60,8000,1440,true),1200,line,p->8);
            var late=plans.subList(600,1200);
            check(changes(late)<=1,"a line of "+line+" kbit/s: the size changes "+changes(late)+" times in ten minutes");
            double mean=late.stream().mapToInt(Tuner.Plan::kbps).average().orElse(0);
            int possible=Math.min(line,Tuner.full(1080,30));
            check(mean>possible*.6 && mean<possible*1.1,"a line of "+line+" kbit/s carries "+Math.round(mean));
        }
        // An encoder that is fast enough for 720 lines and too slow for 1080 must not be tried again
        // every minute: each change starts a new encoder and a new key frame for everyone.
        var plans=run(tuner(1080,60,8000,1440,true),1200,20_000,p->p.height()>=1080?40:12);
        check(changes(plans)<=8,"an encoder too slow for 1080 lines: the size changes "+changes(plans)+" times in twenty minutes");
        plans=run(tuner(1080,60,8000,1440,true),1200,20_000,p->p.height()>=720?40:12);
        check(changes(plans)<=8,"an encoder too slow for 720 lines: the size changes "+changes(plans)+" times in twenty minutes");
        plans=run(tuner(1080,60,8000,1440,false),1200,20_000,p->p.height()>=720?40:12);
        check(changes(plans)<=1,"a slow software encoder: the size changes "+changes(plans)+" times in twenty minutes");
    }

    // ---------------------------------------------------------------- frames

    private static List<CinemaMedia> parts(boolean key,int sequence,int parts,int size) {
        var out=new ArrayList<CinemaMedia>();
        for (int i=0;i<parts;i++) {
            var data=new byte[size-(i==parts-1?size/2:0)];
            Arrays.fill(data,(byte)(sequence*31+i));
            out.add(new CinemaMedia(1,key?CinemaMedia.KEYFRAME:CinemaMedia.VIDEO,sequence,sequence*33L,(short)i,(short)parts,data));
        }
        return out;
    }
    // Feeds all parts and returns the last answer. No answer may come before the last part.
    private static Assembler.Frame feed(Assembler a,List<CinemaMedia> parts) {
        Assembler.Frame last=null;
        for (var p:parts) {
            check(last==null,"a frame came before its last part");
            last=a.add(p);
        }
        return last;
    }
    private static boolean same(Assembler.Frame f,List<CinemaMedia> parts) {
        if (f==null || f.time()!=parts.getFirst().time() || f.key()!=(parts.getFirst().kind()==CinemaMedia.KEYFRAME)) return false;
        var b=Unpooled.buffer();
        for (var p:parts) b.writeBytes(p.data());
        return b.equals(Unpooled.wrappedBuffer(f.data()));
    }

    private static void frames() {
        var a=new Assembler();
        check(a.broken(),"a new stream needs a key frame");
        check(feed(a,parts(false,4,1,10))==null && a.broken(),"a picture before the first key frame");
        // Any number starts a stream, and every number of parts joins in order.
        int n=5;
        for (int count:new int[]{1,2,3,17,CinemaMedia.MAX_PARTS}) for (boolean key:new boolean[]{true,false}) {
            var p=parts(key || n==5,n++,count,count>20?CinemaMedia.PART:300);
            check(same(feed(a,p),p) && !a.broken(),"frame of "+count+" parts");
        }
        // The number may pass the largest int.
        a=new Assembler();
        for (int i=-3;i<3;i++) { var p=parts(i==-3,Integer.MAX_VALUE+i,2,50); check(same(feed(a,p),p),"sequence "+(Integer.MAX_VALUE+i)); }

        // A lost frame: nothing but a key frame goes on.
        a=started();
        check(feed(a,parts(false,2,2,40))==null && a.broken(),"a gap in the numbers");
        check(feed(a,parts(false,3,2,40))==null && feed(a,parts(false,1,2,40))==null && a.broken(),"pictures after a gap");
        var key=parts(true,4,3,40);
        check(same(feed(a,key),key) && !a.broken() && feed(a,parts(false,5,2,40))!=null,"a key frame repairs the stream");
        // A lost part at every place, in a normal and in a key frame.
        for (boolean k:new boolean[]{false,true}) for (int lost=0;lost<4;lost++) {
            a=started();
            var p=parts(k,1,4,40);
            p.remove(lost);
            check(feed(a,p)==null,"frame without its part "+lost);
            check(feed(a,parts(false,2,1,40))==null && a.broken(),"the picture after a frame without its part "+lost);
            key=parts(true,3,2,40);
            check(same(feed(a,key),key) && !a.broken(),"key frame after a lost part "+lost);
        }
        // Swapped and repeated parts never give a frame with wrong contents.
        for (int round=0;round<3000;round++) {
            a=started();
            var p=parts(random.nextBoolean(),1,2+random.nextInt(4),20);
            var mixed=new ArrayList<>(p);
            if (random.nextBoolean()) java.util.Collections.shuffle(mixed,random);
            for (int i=random.nextInt(3);i>0;i--) mixed.add(random.nextInt(mixed.size()),mixed.get(random.nextInt(mixed.size())));
            int whole=0;
            for (var m:mixed) { var f=a.add(m); if (f!=null) { whole++; check(same(f,p),"mixed parts gave a wrong frame"); } }
            if (mixed.equals(p)) check(whole==1,"ordered parts");
            check(whole<=mixed.size()/p.size(),"more frames than parts");
            key=parts(true,9,2,20);
            check(same(feed(a,key),key),"key frame after mixed parts");
        }
        a=started();
        var twice=parts(false,1,1,40);
        check(a.add(twice.getFirst())!=null && a.add(twice.getFirst())==null,"a repeated picture is shown once");
        // Two frames at the same time: the parts of one must not end in the other.
        a=started();
        var x=parts(false,1,2,40);
        var y=parts(false,2,2,40);
        check(a.add(x.get(0))==null && a.add(y.get(0))==null && a.add(x.get(1))==null && a.add(y.get(1))==null && a.broken(),"interleaved frames");
        a=started();
        a.reset();
        check(a.broken() && feed(a,parts(false,1,1,40))==null,"after a reset only a key frame helps");
        var again=parts(true,0,1,40);
        check(same(feed(a,again),again),"key frame after a reset");
    }
    private static Assembler started() {
        var a=new Assembler();
        check(feed(a,parts(true,0,2,40))!=null,"first key frame");
        return a;
    }

    private static void hostile() {
        // Impossible numbers are ignored and do not disturb the frame that is being joined.
        int[][] numbers={{0,0},{0,-1},{-1,2},{-1,-1},{2,2},{1,1},{5,2},{0,97},{96,97},{0,32767},{32766,32767},{-32768,-32768},{-32768,32767}};
        for (byte kind:new byte[]{CinemaMedia.VIDEO,CinemaMedia.KEYFRAME}) {
            var a=started();
            var p=parts(false,1,2,40);
            check(a.add(p.get(0))==null,"first part");
            for (var n:numbers) check(a.add(new CinemaMedia(1,kind,1,0,(short)n[0],(short)n[1],new byte[10]))==null,"part "+n[0]+" of "+n[1]);
            check(a.add(new CinemaMedia(1,kind,1,0,(short)1,(short)2,new byte[0]))==null,"empty part");
            for (byte other:new byte[]{CinemaMedia.AUDIO,CinemaMedia.POINTER,-1,4,127}) check(a.add(new CinemaMedia(1,other,1,0,(short)0,(short)1,new byte[5]))==null,"kind "+other);
            check(same(a.add(p.get(1)),p) && !a.broken(),"the frame after impossible parts");
        }
        // The number of parts changes on the way.
        var a=started();
        a.add(parts(false,1,3,40).get(0));
        check(a.add(parts(false,1,4,40).get(1))==null && a.broken(),"another number of parts");
        // Anything at all: no exception, and a frame never exceeds its limit.
        a=new Assembler();
        for (int i=0;i<300_000;i++) {
            var m=new CinemaMedia(1,(byte)(random.nextInt(6)-1),random.nextInt(4),0,(short)(random.nextInt(5)-1),(short)(random.nextInt(5)-1),new byte[random.nextInt(4)]);
            try {
                var f=a.add(m);
                if (f!=null) check(f.data().length>0 && f.data().length<=CinemaMedia.MAX_FRAME,"size of a frame");
            } catch (RuntimeException e) { check(false,"assembler threw "+e+" for part "+m.part()+" of "+m.parts()); break; }
        }
        // Frames that never end are forgotten: only the parts of the last one may stay in memory.
        a=new Assembler();
        var old=new ArrayList<WeakReference<byte[]>>();
        for (int i=0;i<200;i++) {
            var p=parts(true,i,CinemaMedia.MAX_PARTS,2048);
            for (int k=0;k<p.size()-1;k++) { a.add(p.get(k)); if (i<199) old.add(new WeakReference<>(p.get(k).data())); }
        }
        long kept=0;
        for (int i=0;i<20;i++) {
            System.gc();
            kept=old.stream().filter(r->r.get()!=null).count();
            if (kept==0) break;
        }
        check(kept==0,kept+" parts of forgotten frames stay in memory");
        check(a.broken(),"an endless frame");
    }

    // ---------------------------------------------------------------- input

    private static byte[] bytes(Consumer<ByteBuf> body) { return CinemaMessage.of(CinemaMessage.INPUT,BlockPos.ZERO,body).data(); }

    private static void input() {
        check(Input.unit(0)==0 && Input.unit(1)==65535 && Input.unit(.5)==32768,"ends and middle");
        check(Input.unit(-.1)==0 && Input.unit(1.1)==65535 && Input.unit(-1e300)==0 && Input.unit(1e300)==65535 && Input.unit(Double.NaN)==0
            && Input.unit(Double.NEGATIVE_INFINITY)==0 && Input.unit(Double.POSITIVE_INFINITY)==65535,"outside of the picture");
        check(Input.fraction(0)==0 && Input.fraction(65535)==1 && Input.fraction((short)65535)==1 && Input.fraction((short)40000)==40000/65535.0,"sign of a short");
        for (int i=0;i<65536;i++) if (Input.unit(Input.fraction(i))!=i || Input.fraction(i)<0 || Input.fraction(i)>1) { check(false,"step "+i); break; }
        for (int i=0;i<10_000;i++) { double v=random.nextDouble(); if (Math.abs(Input.fraction(Input.unit(v))-v)>.5001/65535) { check(false,"exactness at "+v); break; } }
        // The byte form, as the other side reads it.
        check(Arrays.equals(bytes(Input.move(1,0)),new byte[]{Input.MOVE,-1,-1,0,0}),"move");
        check(Arrays.equals(bytes(Input.button(true,1,0,1)),new byte[]{Input.PRESS,1,0,0,-1,-1}) && bytes(Input.button(false,0,0,0))[0]==Input.RELEASE,"buttons");
        var b=Unpooled.wrappedBuffer(bytes(Input.wheel(.5,1,-2.5,2)));
        check(b.readByte()==Input.WHEEL && b.readUnsignedShort()==32768 && b.readUnsignedShort()==65535 && b.readFloat()==-2.5f && b.readByte()==2 && !b.isReadable(),"wheel");
        b=Unpooled.wrappedBuffer(bytes(Input.key(true,-5,300,4)));
        check(b.readByte()==Input.KEY_DOWN && b.readInt()==-5 && b.readInt()==300 && b.readByte()==4 && !b.isReadable() && bytes(Input.key(false,1,1,0))[0]==Input.KEY_UP,"keys");
        b=Unpooled.wrappedBuffer(bytes(Input.open("https://example.com/кино")));
        check(b.readByte()==Input.OPEN && CinemaMessage.text(b).equals("https://example.com/кино") && !b.isReadable(),"address");
        b=Unpooled.wrappedBuffer(bytes(Input.type("ё")));
        check(b.readByte()==Input.TYPE && CinemaMessage.text(b).equals("ё") && !b.isReadable(),"text");
        b=Unpooled.wrappedBuffer(bytes(Input.seek(-10)));
        check(b.readByte()==Input.SEEK && b.readInt()==-10 && !b.isReadable(),"seek");
        check(Arrays.equals(bytes(Input.zoom(-1)),new byte[]{Input.ZOOM,-1}) && Arrays.equals(bytes(Input.simple(Input.STOP)),new byte[]{Input.STOP}),"zoom and simple actions");
        // The server passes on at most 2300 bytes.
        check(bytes(Input.type("й".repeat(20_000))).length<=2300 && bytes(Input.open("https://a.example/"+"x".repeat(20_000))).length<=2300,"a long text is lost on the server");
        int[] all={Input.MOVE,Input.PRESS,Input.RELEASE,Input.WHEEL,Input.KEY_DOWN,Input.KEY_UP,Input.TYPE,Input.OPEN,Input.BACK,Input.FORWARD,Input.RELOAD,Input.PLAY,Input.SEEK,Input.ZOOM,Input.STOP};
        check(Arrays.stream(all).distinct().count()==all.length,"every action has its own number");
    }

    // ---------------------------------------------------------------- personal settings

    private static List<Object> values(CinemaPrefs p) {
        return List.of(p.volume,p.muted,p.hidden,p.beam,p.glow,p.hardwareEncoder,p.hardwareDecoder,p.hrtf,p.maxHeight,p.maxShows,p.distance,p.consent);
    }
    private static void preferences() throws Exception {
        var folder=Files.createTempDirectory("cinema-prefs");
        try {
            // The class also opens the file of the game through Fabric Loader, see src/test/stubs.
            var file=folder.resolve("test.properties");
            var fresh=values(new CinemaPrefs(file));
            check(fresh.equals(List.of(100,false,false,true,true,true,0,0,1440,2,96,false)),"defaults "+fresh);
            check(!Files.exists(file),"reading must not write");
            var p=new CinemaPrefs(file);
            p.volume=35; p.muted=true; p.hidden=true; p.beam=false; p.glow=false; p.hardwareEncoder=false; p.hardwareDecoder=2; p.hrtf=1; p.maxHeight=720; p.maxShows=5; p.distance=40; p.consent=true;
            p.save();
            check(values(new CinemaPrefs(file)).equals(values(p)),"saved settings "+values(new CinemaPrefs(file)));
            Files.writeString(file,"volume=999\nhardware-decoder=9\nhrtf=-4\nmax-height=99999\nmax-shows=0\ndistance=1\n");
            check(values(new CinemaPrefs(file)).equals(List.of(150,false,false,true,true,true,2,0,1440,1,16,false)),"limits "+values(new CinemaPrefs(file)));
            Files.writeString(file,"volume=loud\nmax-height=\nmax-shows=2.5\ndistance=99999999999\nhrtf=0x1");
            check(values(new CinemaPrefs(file)).equals(fresh),"broken numbers "+values(new CinemaPrefs(file)));
            Files.write(file,new byte[]{0,1,2,'\\','u','x',(byte)255});
            check(values(new CinemaPrefs(file)).equals(fresh),"broken file");
            // The privacy notice counts as read only after a clear yes.
            for (var text:new String[]{"consent=","consent=1","consent=yes","consent"}) { Files.writeString(file,text); check(!new CinemaPrefs(file).consent,text); }
            new CinemaPrefs(folder.resolve("missing/folder.properties")).save();
        } finally {
            try (var files=Files.walk(folder)) { for (var f:files.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(f); }
        }
    }

    private interface Group { void run() throws Exception; }
    private static void group(String name,Group group) {
        int before=failures.size();
        try { group.run(); }
        catch (Exception | Error e) { check(false,name+" threw "+e); e.printStackTrace(System.out); }
        System.out.println((failures.size()==before?"ok     ":"FAILED ")+name);
    }

    public static void main(String[] args) {
        // Expected complaints about broken files would hide the results.
        var quiet=java.util.logging.Logger.getLogger("MineOS Cinema");
        quiet.setLevel(java.util.logging.Level.OFF);
        group("home network",CinemaLogicTest::home);
        group("web addresses",CinemaLogicTest::web);
        group("address field",CinemaLogicTest::resolve);
        group("quality limits",CinemaLogicTest::limits);
        group("congestion",CinemaLogicTest::congestion);
        group("steady quality",CinemaLogicTest::steady);
        group("video frames",CinemaLogicTest::frames);
        group("hostile frames",CinemaLogicTest::hostile);
        group("remote input",CinemaLogicTest::input);
        group("personal settings",CinemaLogicTest::preferences);
        java.lang.ref.Reference.reachabilityFence(quiet);
        if (!failures.isEmpty()) {
            System.out.println("Cinema logic: "+failures.size()+" failed checks");
            System.exit(1);
        }
        System.out.println("Cinema logic OK");
    }
}
