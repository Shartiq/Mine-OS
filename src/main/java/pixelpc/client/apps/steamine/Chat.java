package pixelpc.client.apps.steamine;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import pixelpc.steamine.Wire;

// Direct messages between friends. The server keeps the history and pushes new messages.
final class Chat {
    record Line(long time,String author,String text) {}

    private final App app;
    String with="";
    // Open conversations, shown as tabs of the chat window (lower-case names kept as typed).
    final java.util.LinkedHashSet<String> tabs=new java.util.LinkedHashSet<>();
    List<Line> lines=List.of();
    String draft="";
    boolean typing;
    // Unread message counts per friend (lower-case name).
    final Map<String,Integer> unread=new HashMap<>();
    // Short notice in the status bar: a new message, or a market sale (item key, buyer, price).
    String toast="";
    String[] sale;
    int toastTicks;

    Chat(App app) { this.app=app; }

    void open(String friend) {
        if (tabs.stream().noneMatch(t->t.equalsIgnoreCase(friend))) tabs.add(friend);
        with=friend;
        lines=List.of();
        typing=true;
        unread.remove(friend.toLowerCase(Locale.ROOT));
        app.send("chat",Wire.msg().put("with",friend));
    }

    void closeTab(String friend) {
        tabs.removeIf(t->t.equalsIgnoreCase(friend));
        if (!friend.equalsIgnoreCase(with)) return;
        if (tabs.isEmpty()) { with=""; lines=List.of(); typing=false; }
        else open(tabs.iterator().next());
    }

    void send() {
        if (with.isEmpty() || draft.isBlank()) return;
        app.send("say",Wire.msg().put("to",with).put("text",draft));
        draft="";
    }

    int unreadTotal() { return unread.values().stream().mapToInt(Integer::intValue).sum(); }

    void handle(String op,Wire.Msg m) {
        if (op.equals("chat")) {
            if (!m.get("with").equalsIgnoreCase(with)) return;
            var out=new ArrayList<Line>();
            for (var row:m.rows()) out.add(new Line(Wire.big(row,"time",0),Wire.get(row,"author"),Wire.get(row,"text")));
            lines=List.copyOf(out);
            return;
        }
        // A new message from a friend.
        String from=m.get("from");
        if (tabs.stream().noneMatch(t->t.equalsIgnoreCase(from))) tabs.add(from);
        boolean visible=app.showingChat() && from.equalsIgnoreCase(with);
        if (!visible) {
            unread.merge(from.toLowerCase(Locale.ROOT),1,Integer::sum);
            toast=from+": "+m.get("text");
            sale=null;
            toastTicks=100;
        }
    }

    void tick() { if (toastTicks>0 && --toastTicks==0) { toast=""; sale=null; } }

    String notice() {
        if (sale!=null) return Ui.label("soldToast",Ui.label(sale[0]),sale[1],Ui.money(Long.parseLong(sale[2])));
        return toast;
    }

    boolean type(String input) {
        if (!typing || with.isEmpty()) return false;
        int space=pixelpc.steamine.Service.CHAT-draft.codePointCount(0,draft.length());
        StringBuilder text=new StringBuilder(draft);
        input.codePoints().filter(cp->!Character.isISOControl(cp) && cp!='§').limit(Math.max(0,space)).forEach(text::appendCodePoint);
        draft=text.toString();
        return true;
    }

    boolean key(int key) {
        if (!typing || with.isEmpty()) return false;
        switch (key) {
            case 259 -> { if (!draft.isEmpty()) draft=draft.substring(0,draft.offsetByCodePoints(draft.length(),-1)); }
            case 256 -> typing=false;
            case 257, 335 -> send();
            default -> { return false; }
        }
        return true;
    }
}
