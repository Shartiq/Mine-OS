package pixelpc.client.apps.steamine;

import static pixelpc.client.apps.steamine.Ui.*;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;

// The bell in the header: friend invites, unread messages, accepted invites and market sales.
// A dropdown like Steam's "Notifications" with "Show all", which opens the full list.
final class Notifications {
    static final Box BELL=new Box(274,24,290,41), AREA=new Box(176,43,414,0), SHOW_ALL=new Box(326,46,410,58);
    static final int INVITES=0, MESSAGES=1, MARKET=2, FRIENDS=3;
    private static final DateTimeFormatter WHEN=DateTimeFormatter.ofPattern("dd.MM HH:mm").withZone(ZoneId.systemDefault());
    private static final int KEPT=30, SHOWN=5;

    // key: label key; args are raw values resolved when drawn; target: where a click leads.
    record Note(long time,String key,String[] args,int target) {}
    record Row(String key,String[] args,int target,long time) {}

    private final App app;
    final List<Note> history=new ArrayList<>();
    int seen;
    boolean open, page;

    Notifications(App app) { this.app=app; }

    void add(String key,int target,String... args) {
        history.add(0,new Note(System.currentTimeMillis()/1000,key,args,target));
        while (history.size()>KEPT) history.remove(history.size()-1);
    }

    int invites() { return (int)app.friendList.stream().filter(f->f.state().equals("received")).count(); }

    // Live counters first, then the history, newest first.
    List<Row> rows() {
        var out=new ArrayList<Row>();
        if (invites()>0) out.add(new Row("noteInvites",new String[]{String.valueOf(invites())},INVITES,0));
        int unread=app.chat.unreadTotal();
        if (unread>0) out.add(new Row("noteMessages",new String[]{String.valueOf(unread)},MESSAGES,0));
        for (Note n:history) out.add(new Row(n.key(),n.args(),n.target(),n.time()));
        return out;
    }

    int badge() { return invites()+app.chat.unreadTotal()+Math.max(0,history.size()-seen); }

    static Box row(int i) { return new Box(180,62+i*16,410,77+i*16); }
    static Box pageRow(int i) { return new Box(30,70+i*20,394,88+i*20); }

    Box area() { return new Box(AREA.left(),AREA.top(),AREA.right(),row(Math.max(1,Math.min(SHOWN,rows().size()))-1).bottom()+4); }

    void toggle() {
        open=!open;
        if (open) seen=history.size();
    }

    // True when the click belonged to the dropdown.
    boolean click(double x,double y) {
        if (!open) return false;
        open=false;
        if (!area().contains(x,y)) return BELL.contains(x,y);
        if (SHOW_ALL.contains(x,y)) { app.showNotifications(); return true; }
        var rows=rows();
        for (int i=0;i<Math.min(SHOWN,rows.size());i++) if (row(i).contains(x,y)) { go(rows.get(i)); return true; }
        return true;
    }

    // Click on the full page.
    void clickPage(double x,double y) {
        var rows=rows();
        for (int i=0;i<rows.size();i++) if (pageRow(i).contains(x,y)) { go(rows.get(i)); return; }
    }

    private void go(Row r) {
        switch (r.target()) {
            case INVITES -> app.openCommunity(CommunityPage.INVITES);
            case MESSAGES -> {
                String with=app.chat.unread.entrySet().stream().filter(e->e.getValue()>0).map(java.util.Map.Entry::getKey).findFirst().orElse("");
                String name=with;
                for (App.Friend f:app.friendList) if (f.card().name().toLowerCase(Locale.ROOT).equals(with)) name=f.card().name();
                if (name.isEmpty()) app.openCommunity(CommunityPage.CHAT); else app.openChat(name);
            }
            case MARKET -> app.openCommunity(CommunityPage.MARKET);
            default -> app.openCommunity(CommunityPage.FRIENDS);
        }
    }

    static String describe(Row r) {
        return switch (r.key()) {
            case "noteSold" -> label("noteSold",label(r.args()[0]),r.args()[1],money(Long.parseLong(r.args()[2])));
            default -> label(r.key(),(Object[])r.args());
        };
    }

    // ---------------------------------------------------------------- drawing

    void drawBell(GuiGraphicsExtractor g,int mx,int my) {
        int n=badge();
        boolean hover=BELL.contains(mx,my) || open;
        g.fill(BELL.left(),BELL.top(),BELL.right(),BELL.bottom(),n>0?(hover?0xff6fbf2b:0xff5c9e20):hover?0xff3d4450:0xff2a2f38);
        int x=BELL.left()+4, y=BELL.top()+4, c=n>0?WHITE:hover?WHITE:TEXT;
        g.fill(x+3,y,x+5,y+1,c);
        g.fill(x+2,y+1,x+6,y+2,c);
        g.fill(x+1,y+2,x+7,y+7,c);
        g.fill(x,y+7,x+8,y+8,c);
        g.fill(x+3,y+9,x+5,y+10,c);
    }

    void drawDropdown(GuiGraphicsExtractor g,int mx,int my) {
        Box a=area();
        g.fill(a.left()-1,a.top()-1,a.right()+2,a.bottom()+2,0x88000000);
        g.fill(a.left(),a.top(),a.right(),a.bottom(),0xff23262e);
        outline(g,a.left(),a.top(),a.right(),a.bottom(),0xff3d4450);
        g.text(font(),label("notifications"),182,49,WHITE,false);
        darkButton(g,SHOW_ALL,label("showAll"),SHOW_ALL.contains(mx,my),TEXT);
        var rows=rows();
        if (rows.isEmpty()) { text(g,label("noNotifications"),184,66,MUTED,220); return; }
        for (int i=0;i<Math.min(SHOWN,rows.size());i++) {
            Box b=row(i);
            Row r=rows.get(i);
            g.fill(b.left(),b.top(),b.right(),b.bottom(),b.contains(mx,my)?0xff3d4450:0xff2f343d);
            icon(g,r.target(),b.left()+4,b.top()+4);
            text(g,describe(r),b.left()+18,b.top()+4,WHITE,b.width()-22);
        }
    }

    void drawPage(GuiGraphicsExtractor g,int mx,int my) {
        vertical(g,6,44,418,200,0xff1f3a52,0xff131b25);
        g.fill(30,48,394,62,0xff1d6f93);
        g.text(font(),caps(label("notifications")),36,51,WHITE,false);
        var rows=rows();
        if (rows.isEmpty()) { text(g,label("noNotifications"),34,72,MUTED,340); return; }
        g.enableScissor(6,64,418,200);
        for (int i=0;i<rows.size();i++) {
            Box b=pageRow(i);
            Row r=rows.get(i);
            g.fill(b.left(),b.top(),b.right(),b.bottom(),b.contains(mx,my)?0xff2a3a4a:0x66101820);
            icon(g,r.target(),b.left()+5,b.top()+5);
            text(g,describe(r),b.left()+20,b.top()+5,WHITE,250);
            if (r.time()>0) right(g,WHEN.format(Instant.ofEpochSecond(r.time())),b.right()-5,b.top()+5,MUTED);
        }
        g.disableScissor();
    }

    private static void icon(GuiGraphicsExtractor g,int target,int x,int y) {
        int c=switch (target) { case INVITES -> GREEN; case MESSAGES -> LIGHT; case MARKET -> GOLD; default -> 0xff6dcff6; };
        if (target==MESSAGES) {
            g.fill(x,y,x+9,y+6,c);
            g.fill(x+1,y+1,x+8,y+2,0xff23262e);
            return;
        }
        if (target==MARKET) { g.fill(x+1,y,x+8,y+7,c); g.fill(x+3,y+2,x+6,y+5,0xff23262e); return; }
        g.fill(x+2,y,x+6,y+4,c);
        g.fill(x,y+5,x+8,y+8,c);
        g.fill(x+8,y+2,x+11,y+3,c);
        g.fill(x+9,y+1,x+10,y+4,c);
    }
}
