package pixelpc.steamine;

import java.util.*;

// Message format between the Steamine client and server: "key=value" lines for the head,
// then rows separated by a line with "#". Values escape backslash, CR and LF.
public final class Wire {
    private Wire() {}

    public static final class Msg {
        private final Map<String,String> head=new LinkedHashMap<>();
        private final List<Map<String,String>> rows=new ArrayList<>();

        public Msg put(String key,Object value) { head.put(key,String.valueOf(value)); return this; }
        public String get(String key) { return head.getOrDefault(key,""); }

        public int num(String key,int fallback) {
            try { return Integer.parseInt(get(key)); } catch (NumberFormatException e) { return fallback; }
        }

        public long big(String key,long fallback) {
            try { return Long.parseLong(get(key)); } catch (NumberFormatException e) { return fallback; }
        }

        public boolean flag(String key) { return get(key).equals("1") || get(key).equals("true"); }

        public Map<String,String> row() {
            var row=new LinkedHashMap<String,String>();
            rows.add(row);
            return row;
        }

        public List<Map<String,String>> rows() { return rows; }

        public String encode() {
            var out=new StringBuilder();
            head.forEach((k,v)->out.append(k).append('=').append(escape(v)).append('\n'));
            for (var row:rows) {
                out.append("#\n");
                row.forEach((k,v)->out.append(k).append('=').append(escape(v)).append('\n'));
            }
            return out.toString();
        }

        public static Msg decode(String text) {
            var msg=new Msg();
            Map<String,String> target=msg.head;
            for (String line:text.split("\n")) {
                if (line.equals("#")) { target=msg.row(); continue; }
                int eq=line.indexOf('=');
                if (eq<=0) continue;
                target.put(line.substring(0,eq),unescape(line.substring(eq+1)));
            }
            return msg;
        }
    }

    public static Msg msg() { return new Msg(); }

    static String escape(String value) {
        return value.replace("\\","\\\\").replace("\n","\\n").replace("\r","\\r");
    }

    static String unescape(String value) {
        var out=new StringBuilder(value.length());
        for (int i=0;i<value.length();i++) {
            char c=value.charAt(i);
            if (c=='\\' && i+1<value.length()) {
                char n=value.charAt(++i);
                out.append(n=='n'?'\n':n=='r'?'\r':n);
            } else out.append(c);
        }
        return out.toString();
    }

    public static String get(Map<String,String> row,String key) { return row.getOrDefault(key,""); }

    public static int num(Map<String,String> row,String key,int fallback) {
        try { return Integer.parseInt(get(row,key)); } catch (NumberFormatException e) { return fallback; }
    }

    public static long big(Map<String,String> row,String key,long fallback) {
        try { return Long.parseLong(get(row,key)); } catch (NumberFormatException e) { return fallback; }
    }

    // Public card fields. Images are optional because lists stay small.
    public static void card(Map<String,String> row,Profile.Card c,boolean images) {
        row.put("name",c.name());
        row.put("nick",c.nick());
        row.put("about",c.about());
        row.put("face",Integer.toString(c.face()));
        row.put("frame",Integer.toString(c.frame()));
        row.put("bg",Integer.toString(c.bg()));
        row.put("theme",Integer.toString(c.theme()));
        row.put("badge",Integer.toString(c.badge()));
        row.put("play",Long.toString(c.play()));
        row.put("games",String.join(",",c.games()));
        row.put("items",String.join(",",c.items()));
        row.put("medals",Integer.toString(c.medals()));
        // Image versions let clients cache pictures between lists.
        row.put("av",c.avatar().isEmpty()?"":Integer.toHexString(c.avatar().hashCode()));
        row.put("bi",c.bgImage().isEmpty()?"":Integer.toHexString(c.bgImage().hashCode()));
        if (images) {
            row.put("avatar",c.avatar());
            row.put("bgimg",c.bgImage());
        }
    }

    public static Profile.Card card(Map<String,String> row) {
        var items=new LinkedHashSet<String>();
        for (String id:get(row,"items").split(",")) if (Items.item(id)!=null) items.add(id);
        var games=new LinkedHashSet<String>();
        for (String id:get(row,"games").split(",")) if (Games.get(id)!=null) games.add(id);
        String avatar=get(row,"avatar"), bgImage=get(row,"bgimg");
        return new Profile.Card(get(row,"name"),get(row,"nick"),get(row,"about"),
            avatar.length()==Profile.AVATAR_B64?avatar:"",num(row,"face",0),num(row,"frame",0),num(row,"bg",0),
            bgImage.length()==Profile.BACKGROUND_B64?bgImage:"",num(row,"theme",0),num(row,"badge",-1),
            big(row,"play",0),Set.copyOf(games),Set.copyOf(items),num(row,"medals",0)&63);
    }

    public static Profile.Card card(Msg msg) {
        var row=new LinkedHashMap<String,String>();
        for (String key:new String[]{"name","nick","about","face","frame","bg","theme","badge","play","games","items","avatar","bgimg","medals"})
            row.put(key,msg.get(key));
        return card(row);
    }
}
