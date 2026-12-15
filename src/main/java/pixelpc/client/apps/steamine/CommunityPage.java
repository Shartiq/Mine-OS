package pixelpc.client.apps.steamine;

import static pixelpc.client.apps.steamine.Ui.*;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import pixelpc.steamine.Items;
import pixelpc.steamine.Profile;
import pixelpc.steamine.Wire;

// Community tab laid out like the Steam friends pages: a sidebar (your friends, add a friend,
// invites, blocked, chat, market) and the chosen page. The chat is a full-width window with
// a tab per conversation. Row positions depend only on data, so clicks work without a font.
final class CommunityPage {
    static final int FRIENDS=0, FIND=1, CHAT=2, MARKET=3, INVITES=4, BLOCKED=5;
    private static final int[] SIDE_Y={58,72,128,142,86,100};
    static final Box VIEW=new Box(114,44,418,200);
    static Box tab(int view) { return new Box(10,SIDE_Y[view],110,SIDE_Y[view]+13); }
    static final Box COPY=new Box(258,77,326,89), CODE=new Box(118,106,330,120), SEND_CODE=new Box(334,106,410,120),
        SEARCH=new Box(118,148,410,162), DECLINE_ALL=new Box(118,64,226,76),
        CHAT_BACK=new Box(8,45,22,57), CHAT_FIELD=new Box(10,183,386,198), CHAT_SEND=new Box(388,183,410,198),
        PRICE=new Box(118,144,218,158), LIST=new Box(222,144,302,158);
    private static final DateTimeFormatter TIME=DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault());

    private final App app;
    int view=FRIENDS;
    final Scroll scroll=new Scroll();
    String query="", code="", codeMessage="", codeName="", friendQuery="";
    boolean searching, typingCode, copied, searchingFriends;
    static final int FRIEND_LIMIT=250;
    static final Box FIND_FRIENDS=new Box(314,47,412,59), FRIEND_SEARCH=new Box(118,64,300,77);

    // "Your friends" page: tiles in two columns, online first, like the Steam friends page.
    record Tile(int x,int y,App.Friend friend,String header) {
        Box box() { return new Box(x,y,x+146,y+22); }
    }

    List<Tile> friendTiles() {
        var out=new ArrayList<Tile>();
        String q=friendQuery.strip().toLowerCase(Locale.ROOT);
        var friends=withState("friend").stream().filter(f->q.isEmpty() || f.card().name().toLowerCase(Locale.ROOT).contains(q)
            || f.card().display().toLowerCase(Locale.ROOT).contains(q)).toList();
        int y=84;
        for (boolean online:new boolean[]{true,false}) {
            var list=friends.stream().filter(f->f.online()==online).toList();
            if (list.isEmpty()) continue;
            out.add(new Tile(120,y,null,online?"friendsOnlineCaps":"friendsOfflineCaps"));
            y+=12;
            for (int i=0;i<list.size();i++) out.add(new Tile(118+i%2*150,y+i/2*26,list.get(i),null));
            y+=(list.size()+1)/2*26+6;
        }
        return out;
    }

    CommunityPage(App app) { this.app=app; }

    void open(int next) {
        view=next;
        scroll.reset();
        searching=typingCode=copied=false;
        codeMessage="";
        app.chat.typing=view==CHAT && !app.chat.with.isEmpty();
        if (view==MARKET) app.market.reload();
        if (view==FIND) app.send("players",Wire.msg());
        if (view!=MARKET) app.send("friends",Wire.msg());
    }

    // ---------------------------------------------------------------- rows

    record Row(int y,Profile.Card card,String state,boolean online,long seen,String header) {
        Box box() { return new Box(118,y,414,y+22); }
        Box first() { return new Box(300,y+4,354,y+18); }
        Box second() { return new Box(358,y+4,410,y+18); }
    }

    private List<App.Friend> withState(String state) {
        return app.friendList.stream().filter(f->f.state().equals(state)).toList();
    }

    // Rows of the friends, invites or blocked page, below the page title.
    List<Row> friendRows() {
        var out=new ArrayList<Row>();
        int y=view==INVITES?82:68;
        Object[][] groups=switch (view) {
            case INVITES -> new Object[][]{{"invitesReceived",withState("received")},{"invitesSent",withState("sent")}};
            case BLOCKED -> new Object[][]{{"blockedPlayers",withState("blocked")}};
            default -> {
                var friends=withState("friend");
                yield new Object[][]{{"friendsOnlineGroup",friends.stream().filter(App.Friend::online).toList()},
                    {"friendsOfflineGroup",friends.stream().filter(f->!f.online()).toList()}};
            }
        };
        for (Object[] group:groups) {
            @SuppressWarnings("unchecked") var list=(List<App.Friend>)group[1];
            if (list.isEmpty()) continue;
            out.add(new Row(y,null,"",false,0,group[0]+":"+list.size()));
            y+=14;
            for (App.Friend f:list) { out.add(new Row(y,f.card(),f.state(),f.online(),f.seen(),null)); y+=24; }
            y+=4;
        }
        return out;
    }

    List<Profile.Card> found() {
        String q=query.strip().toLowerCase(Locale.ROOT);
        var out=new ArrayList<Profile.Card>();
        for (Profile.Card c:app.players())
            if (q.isEmpty() || c.name().toLowerCase(Locale.ROOT).contains(q) || c.nick().toLowerCase(Locale.ROOT).contains(q)) out.add(c);
        return out;
    }

    static Row playerRow(int i,Profile.Card c,String state) { return new Row(168+i*24,c,state,false,0,null); }

    static Box chatFriend(int i) { return new Box(140,80+i*22,284,100+i*22); }
    static Box chatTab(int i) { return new Box(24+i*98,44,120+i*98,58); }
    static Box chatTabClose(int i) { Box t=chatTab(i); return new Box(t.right()-12,t.top()+2,t.right()-2,t.bottom()-2); }
    static Box sellChip(int i) { return new Box(118+i%4*74,96+i/4*22,188+i%4*74,116+i/4*22); }
    static Box listing(int i) { return new Box(118,180+i*30,414,208+i*30); }
    static Box listingButton(int i) { return new Box(346,187+i*30,410,201+i*30); }

    List<App.Friend> chatFriends() { return withState("friend"); }

    // ---------------------------------------------------------------- input

    void click(double x,double y) {
        searching=false;
        typingCode=false;
        searchingFriends=false;
        if (view==CHAT) { clickChat(x,y); return; }
        for (int i:new int[]{FRIENDS,FIND,INVITES,BLOCKED,CHAT,MARKET}) if (tab(i).contains(x,y)) {
            if (i==CHAT && app.chat.with.isEmpty() && !app.chat.tabs.isEmpty()) app.chat.open(app.chat.tabs.iterator().next());
            open(i);
            return;
        }
        if (!VIEW.contains(x,y)) return;
        double py=scroll.page(y);
        switch (view) {
            case FIND -> clickFind(x,py);
            case MARKET -> clickMarket(x,py);
            default -> clickPeople(x,py);
        }
    }

    private void clickPeople(double x,double y) {
        if (view==FRIENDS) {
            if (FIND_FRIENDS.contains(x,y)) { open(FIND); return; }
            if (FRIEND_SEARCH.contains(x,y)) { searchingFriends=true; return; }
            for (Tile t:friendTiles()) if (t.friend()!=null && t.box().contains(x,y)) { app.openProfile(t.friend().card()); return; }
            return;
        }
        if (view==INVITES && !withState("received").isEmpty() && DECLINE_ALL.contains(x,y)) {
            for (App.Friend f:withState("received")) friend(f.card().name(),"decline");
            return;
        }
        for (Row r:friendRows()) {
            if (r.card()==null || !r.box().contains(x,y)) continue;
            String n=r.card().name();
            switch (r.state()) {
                case "received" -> {
                    if (r.first().contains(x,y)) friend(n,"accept");
                    else if (r.second().contains(x,y)) friend(n,"decline");
                    else app.openProfile(r.card());
                }
                case "sent" -> { if (r.second().contains(x,y)) friend(n,"remove"); else app.openProfile(r.card()); }
                case "blocked" -> { if (r.second().contains(x,y)) friend(n,"unblock"); else app.openProfile(r.card()); }
                default -> {
                    if (r.second().contains(x,y)) app.openChat(n);
                    else app.openProfile(r.card());
                }
            }
            return;
        }
    }

    private void clickFind(double x,double y) {
        if (COPY.contains(x,y)) { copyCode(); return; }
        if (CODE.contains(x,y)) { typingCode=true; codeMessage=""; return; }
        if (SEND_CODE.contains(x,y)) { sendCode(); return; }
        if (SEARCH.contains(x,y)) { searching=true; return; }
        var list=found();
        for (int i=0;i<list.size();i++) {
            Profile.Card c=list.get(i);
            Row r=playerRow(i,c,app.friendState(c.name()));
            if (!r.box().contains(x,y)) continue;
            if (r.second().contains(x,y)) {
                switch (r.state()) {
                    case "" -> friend(c.name(),"add");
                    case "received" -> friend(c.name(),"accept");
                    case "sent" -> friend(c.name(),"remove");
                    default -> app.openProfile(c);
                }
            } else app.openProfile(c);
            return;
        }
    }

    String ownCode() { return String.valueOf(Profile.friendCode(app.profile.name())); }

    private void copyCode() {
        copied=true;
        try { Minecraft.getInstance().keyboardHandler.setClipboard(ownCode()); } catch (Throwable ignored) {}
    }

    void sendCode() {
        if (code.isBlank()) { codeMessage="noCode"; return; }
        codeMessage="";
        app.send("friendCode",Wire.msg().put("code",code));
    }

    private void friend(String name,String action) { app.send("friend",Wire.msg().put("name",name).put("action",action)); }

    private void clickChat(double x,double y) {
        if (CHAT_BACK.contains(x,y)) { open(FRIENDS); return; }
        var tabs=new ArrayList<>(app.chat.tabs);
        for (int i=0;i<tabs.size();i++) {
            if (chatTabClose(i).contains(x,y)) {
                app.chat.closeTab(tabs.get(i));
                if (app.chat.with.isEmpty() && app.chat.tabs.isEmpty()) open(FRIENDS);
                return;
            }
            if (chatTab(i).contains(x,y)) { app.chat.open(tabs.get(i)); return; }
        }
        if (app.chat.with.isEmpty()) {
            var friends=chatFriends();
            for (int i=0;i<friends.size();i++) if (chatFriend(i).contains(x,y)) { app.chat.open(friends.get(i).card().name()); return; }
            return;
        }
        app.chat.typing=CHAT_FIELD.contains(x,y);
        if (CHAT_SEND.contains(x,y)) { app.chat.send(); app.chat.typing=true; }
    }

    private void clickMarket(double x,double y) {
        Market m=app.market;
        m.typing=PRICE.contains(x,y) && m.selling!=null;
        var sell=m.sellable();
        for (int i=0;i<sell.size();i++) if (sellChip(i).contains(x,y)) { m.choose(sell.get(i)); return; }
        if (LIST.contains(x,y)) { m.list(); return; }
        for (int i=0;i<m.listings.size();i++) if (listingButton(i).contains(x,y)) {
            Market.Listing l=m.listings.get(i);
            if (l.seller().equalsIgnoreCase(app.profile.name())) m.cancel(l);
            else m.buy(l);
            return;
        }
    }

    boolean type(String input) {
        if (view==CHAT) return app.chat.type(input);
        if (view==MARKET) return app.market.type(input);
        if (searchingFriends) {
            StringBuilder text=new StringBuilder(friendQuery);
            input.codePoints().filter(cp->!Character.isISOControl(cp)).limit(Math.max(0,20-friendQuery.length())).forEach(text::appendCodePoint);
            friendQuery=text.toString();
            return true;
        }
        if (typingCode) {
            for (char c:input.toCharArray()) if (c>='0' && c<='9' && code.length()<10) code+=c;
            return true;
        }
        if (!searching) return false;
        StringBuilder text=new StringBuilder(query);
        input.codePoints().filter(cp->!Character.isISOControl(cp)).limit(Math.max(0,24-query.length())).forEach(text::appendCodePoint);
        query=text.toString();
        return true;
    }

    boolean key(int key) {
        if (view==CHAT) return app.chat.key(key);
        if (view==MARKET) return app.market.key(key);
        if (searchingFriends) {
            switch (key) {
                case 259 -> { if (!friendQuery.isEmpty()) friendQuery=friendQuery.substring(0,friendQuery.offsetByCodePoints(friendQuery.length(),-1)); }
                case 256 -> { searchingFriends=false; friendQuery=""; }
                case 257, 335 -> searchingFriends=false;
                default -> { return false; }
            }
            return true;
        }
        if (typingCode) {
            switch (key) {
                case 259 -> { if (!code.isEmpty()) code=code.substring(0,code.length()-1); }
                case 256 -> typingCode=false;
                case 257, 335 -> sendCode();
                default -> { return false; }
            }
            return true;
        }
        if (!searching) return false;
        switch (key) {
            case 259 -> { if (!query.isEmpty()) query=query.substring(0,query.offsetByCodePoints(query.length(),-1)); }
            case 256 -> { searching=false; query=""; }
            case 257, 335 -> searching=false;
            default -> { return false; }
        }
        return true;
    }

    boolean wheel(double x,double y,double delta) { return VIEW.contains(x,y) && view!=CHAT && scroll.wheel(VIEW,delta); }

    // ---------------------------------------------------------------- drawing

    void render(GuiGraphicsExtractor g,int mx,int my) {
        if (view==CHAT) { drawChat(g,mx,my); return; }
        vertical(g,6,44,418,200,0xff1f3a52,0xff131b25);
        int py=scroll.mouse(VIEW,mx,my);
        scroll.begin(g,VIEW);
        int bottom=switch (view) {
            case FIND -> drawFind(g,mx,py);
            case MARKET -> drawMarket(g,mx,py);
            default -> drawPeople(g,mx,py);
        };
        scroll.end(g,VIEW,bottom+6);
        drawSidebar(g,mx,my);
    }

    private void drawSidebar(GuiGraphicsExtractor g,int mx,int my) {
        g.fill(6,44,112,200,0x55000000);
        g.text(font(),caps(label("friends")),14,48,MUTED,false);
        g.text(font(),caps(label("community")),14,118,MUTED,false);
        g.fill(12,114,108,115,0xff2f3e4d);
        int requests=withState("received").size(), unread=app.chat.unreadTotal();
        String[] names=new String[6];
        names[FRIENDS]=label("yourFriends");
        names[FIND]=label("sideAddFriend");
        names[INVITES]=label("invites");
        names[BLOCKED]=label("sideBlocked");
        names[CHAT]=label("chatTab");
        names[MARKET]=label("sideMarket");
        String[] counts=new String[6];
        counts[FRIENDS]=String.valueOf(withState("friend").size());
        counts[BLOCKED]=String.valueOf(withState("blocked").size());
        counts[INVITES]=requests>0?String.valueOf(requests):"";
        counts[CHAT]=unread>0?String.valueOf(unread):"";
        for (int i:new int[]{FRIENDS,FIND,INVITES,BLOCKED,CHAT,MARKET}) {
            Box b=tab(i);
            boolean active=view==i;
            if (active || b.contains(mx,my)) g.fill(b.left(),b.top(),b.right(),b.bottom(),active?0xff2f4c66:0xff263a4e);
            int countW=counts[i]==null || counts[i].isEmpty()?0:font().width(counts[i])+6;
            text(g,names[i],b.left()+4,b.top()+3,active?WHITE:TEXT,b.width()-8-countW);
            if (countW>0) {
                boolean badge=i==INVITES || i==CHAT;
                if (badge) g.fill(b.right()-countW-1,b.top()+2,b.right()-1,b.bottom()-2,0xff5c7e10);
                right(g,counts[i],b.right()-4,b.top()+3,badge?0xffd2efa9:MUTED);
            }
        }
    }

    // Teal title bar of a page, like "ADD A FRIEND".
    private static void title(GuiGraphicsExtractor g,String s) {
        g.fill(114,46,418,60,0xff1d6f93);
        g.text(font(),caps(s),120,49,WHITE,false);
    }

    private void avatar(GuiGraphicsExtractor g,Profile.Card c,int x,int y,int size) {
        Looks.avatar(g,app.textures,app.image(c,"av"),c.face(),x,y,size);
        Looks.frame(g,c.frame(),x,y,size);
    }

    private void person(GuiGraphicsExtractor g,Row r,int mx,int my,String status,int statusColor) {
        Box b=r.box();
        g.fill(b.left(),b.top(),b.right(),b.bottom(),b.contains(mx,my)?0xff2a3a4a:0x66101820);
        avatar(g,r.card(),b.left()+3,b.top()+3,16);
        if (r.online()) g.fill(b.left()+20,b.top()+3,b.left()+21,b.top()+19,LIGHT);
        text(g,r.card().display(),b.left()+26,b.top()+3,r.online()?0xff6dcff6:WHITE,160);
        text(g,status,b.left()+26,b.top()+12,statusColor,160);
    }

    private int drawFriendGrid(GuiGraphicsExtractor g,int mx,int my) {
        g.fill(114,46,418,60,0xff1d6f93);
        String title=caps(label("yourFriends"))+" ";
        g.text(font(),title,120,49,WHITE,false);
        String count=String.valueOf(withState("friend").size());
        g.text(font(),count,120+font().width(title),49,WHITE,false);
        g.text(font()," / "+FRIEND_LIMIT,120+font().width(title+count),49,0xffb8d8e8,false);
        greenButton(g,FIND_FRIENDS,"+ "+label("findFriends"),FIND_FRIENDS.contains(mx,my));
        field(g,FRIEND_SEARCH,friendQuery,label("searchFriendsHint"),searchingFriends);
        magnifier(g,FRIEND_SEARCH.right()-11,FRIEND_SEARCH.top()+3,MUTED);
        var tiles=friendTiles();
        if (tiles.isEmpty()) return 84+10*wrap(g,label(friendQuery.isBlank()?"noFriendsYet":"noFriendsFound"),120,84,280,MUTED);
        int bottom=84;
        for (Tile t:tiles) {
            if (t.friend()==null) { g.text(font(),label(t.header()),t.x(),t.y(),MUTED,false); continue; }
            App.Friend f=t.friend();
            Box b=t.box();
            g.fill(b.left(),b.top(),b.right(),b.bottom(),b.contains(mx,my)?0xff2a3442:0xff1a1f27);
            avatar(g,f.card(),b.left(),b.top(),22);
            g.fill(b.left()+22,b.top(),b.left()+24,b.bottom(),f.online()?0xff53a4c4:0xff555b63);
            boolean on=f.online();
            if (on) text(g,f.card().display(),b.left()+28,b.top()+7,0xff6dcff6,114);
            else {
                text(g,f.card().display(),b.left()+28,b.top()+2,0xff8f98a0,114);
                text(g,FriendsPanel.seen(f.seen()),b.left()+28,b.top()+12,0xff6b7178,114);
            }
            bottom=b.bottom();
        }
        return bottom;
    }

    private int drawPeople(GuiGraphicsExtractor g,int mx,int my) {
        if (view==FRIENDS) return drawFriendGrid(g,mx,my);
        String key=switch (view) { case INVITES -> "invites"; case BLOCKED -> "blocked"; default -> "yourFriends"; };
        title(g,label(key));
        var rows=friendRows();
        int bottom=68;
        if (view==INVITES && !withState("received").isEmpty()) greyButton(g,DECLINE_ALL,label("declineAll"),DECLINE_ALL.contains(mx,my));
        if (rows.isEmpty()) {
            String empty=switch (view) { case INVITES -> "noInvites"; case BLOCKED -> "noBlocked"; default -> "noFriendsYet"; };
            return bottom+4+10*wrap(g,label(empty),120,bottom+4,280,MUTED);
        }
        for (Row r:rows) {
            if (r.card()==null) {
                String[] h=r.header().split(":");
                g.text(font(),caps(label(h[0]))+" ("+h[1]+")",120,r.y()+3,MUTED,false);
                continue;
            }
            switch (r.state()) {
                case "received" -> {
                    person(g,r,mx,my,label("wantsFriend"),GOLD);
                    greenButton(g,r.first(),label("accept"),r.first().contains(mx,my));
                    greyButton(g,r.second(),label("decline"),r.second().contains(mx,my));
                }
                case "sent" -> {
                    person(g,r,mx,my,label("requestSent"),MUTED);
                    greyButton(g,r.second(),label("cancel"),r.second().contains(mx,my));
                }
                case "blocked" -> {
                    person(g,r,mx,my,"@"+r.card().name(),MUTED);
                    greyButton(g,new Box(r.first().left(),r.second().top(),r.second().right(),r.second().bottom()),label("unblock"),r.second().contains(mx,my));
                }
                default -> {
                    person(g,r,mx,my,r.online()?label("online"):FriendsPanel.seen(r.seen()),r.online()?0xff4c91ac:MUTED);
                    blueButton(g,r.second(),label("chatTab"),r.second().contains(mx,my));
                    int n=app.chat.unread.getOrDefault(r.card().name().toLowerCase(Locale.ROOT),0);
                    if (n>0) right(g,"✉ "+n,r.first().right(),r.y()+8,GOLD);
                }
            }
            bottom=r.box().bottom();
        }
        return bottom;
    }

    private int drawFind(GuiGraphicsExtractor g,int mx,int my) {
        title(g,label("addFriendPage"));
        g.text(font(),label("yourCode"),120,64,WHITE,false);
        g.fill(118,74,330,92,0xff10161e);
        scaled(g,ownCode(),124,78,1.5f,WHITE,false);
        blueButton(g,COPY,caps(label(copied?"copied":"copy")),COPY.contains(mx,my));
        text(g,label("codeHint"),120,96,MUTED,290);
        field(g,CODE,code,label("enterCode"),typingCode);
        greenButton(g,SEND_CODE,label("sendInvite"),SEND_CODE.contains(mx,my));
        if (!codeMessage.isEmpty()) {
            boolean ok=codeMessage.equals("codeSent");
            text(g,ok?label("codeSent",codeName):label(codeMessage),120,123,ok?GREEN:RED,290);
        }
        g.fill(118,133,414,134,0xff2f3e4d);
        g.text(font(),label("findFriend"),120,137,WHITE,false);
        field(g,SEARCH,query,label("searchPlayers"),searching);
        var list=found();
        if (list.isEmpty()) return 170+10*wrap(g,label("noPlayers"),120,170,280,MUTED);
        int bottom=168;
        for (int i=0;i<list.size();i++) {
            Profile.Card c=list.get(i);
            String state=app.friendState(c.name());
            Row r=new Row(168+i*24,c,state,app.online(c.name()),0,null);
            person(g,r,mx,my,"@"+c.name()+" · "+label("hours",hours(c.play())),MUTED);
            Box b=r.second();
            Box wide=new Box(r.first().left(),b.top(),b.right(),b.bottom());
            boolean hover=b.contains(mx,my);
            switch (state) {
                case "" -> greenButton(g,wide,"+ "+label("addFriend"),hover);
                case "received" -> greenButton(g,wide,label("accept"),hover);
                case "sent" -> greyButton(g,wide,label("requestSent"),hover);
                case "friend" -> text(g,"✔ "+label("isFriend"),wide.left()+4,b.top()+4,GREEN,100);
                case "blocked" -> text(g,label("blocked"),wide.left()+4,b.top()+4,RED,100);
                default -> text(g,label("thisIsYou"),wide.left()+4,b.top()+4,MUTED,100);
            }
            bottom=r.box().bottom();
        }
        return bottom;
    }

    // ---------------------------------------------------------------- chat window

    private static Locale locale() {
        try { return Locale.forLanguageTag(Minecraft.getInstance().getLanguageManager().getSelected().replace('_','-')); }
        catch (Throwable e) { return Locale.getDefault(); }
    }

    private void drawChat(GuiGraphicsExtractor g,int mx,int my) {
        g.fill(6,44,418,200,0xff1e2025);
        // Conversation tabs.
        g.fill(6,44,418,58,0xff16181c);
        g.text(font(),"‹",CHAT_BACK.left()+4,CHAT_BACK.top()+2,CHAT_BACK.contains(mx,my)?WHITE:MUTED,false);
        var tabs=new ArrayList<>(app.chat.tabs);
        for (int i=0;i<tabs.size() && chatTab(i).right()<=418;i++) {
            String name=tabs.get(i);
            Box t=chatTab(i);
            boolean active=name.equalsIgnoreCase(app.chat.with);
            g.fill(t.left(),t.top(),t.right(),t.bottom(),active?0xff2c3038:t.contains(mx,my)?0xff24272e:0xff1b1d22);
            Profile.Card c=card(name);
            if (c!=null) avatar(g,c,t.left()+3,t.top()+2,10);
            int n=app.chat.unread.getOrDefault(name.toLowerCase(Locale.ROOT),0);
            text(g,(c!=null?c.display():name)+(n>0?" ("+n+")":""),t.left()+16,t.top()+3,active?0xff6dcff6:n>0?GOLD:TEXT,t.width()-30);
            g.text(font(),"✕",chatTabClose(i).left()+2,chatTabClose(i).top()+1,chatTabClose(i).contains(mx,my)?WHITE:MUTED,false);
        }
        if (app.chat.with.isEmpty()) {
            var friends=chatFriends();
            centered(g,label(friends.isEmpty()?"noFriendsChat":"pickFriend"),212,66,MUTED);
            for (int i=0;i<friends.size();i++) {
                App.Friend f=friends.get(i);
                Box b=chatFriend(i);
                g.fill(b.left(),b.top(),b.right(),b.bottom(),b.contains(mx,my)?0xff2c3340:0xff24272e);
                avatar(g,f.card(),b.left()+3,b.top()+3,14);
                text(g,f.card().display(),b.left()+21,b.top()+2,f.online()?0xff6dcff6:TEXT,b.width()-24);
                text(g,f.online()?label("online"):FriendsPanel.seen(f.seen()),b.left()+21,b.top()+11,MUTED,b.width()-24);
            }
            return;
        }
        // Messages: date separators, then groups of one author with avatar, name and time.
        record Item(int height,Chat.Line line,boolean head,String date) {}
        var items=new ArrayList<Item>();
        var dates=DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale());
        LocalDate lastDay=null;
        Chat.Line previous=null;
        for (Chat.Line l:app.chat.lines) {
            LocalDate day=Instant.ofEpochSecond(l.time()).atZone(ZoneId.systemDefault()).toLocalDate();
            if (!day.equals(lastDay)) { items.add(new Item(16,null,false,dates.format(day))); lastDay=day; previous=null; }
            boolean head=previous==null || !previous.author().equalsIgnoreCase(l.author()) || l.time()-previous.time()>300;
            items.add(new Item((head?12:0)+Ui.lines(l.text(),370)*10+(head?3:1),l,head,null));
            previous=l;
        }
        int total=items.stream().mapToInt(Item::height).sum();
        int y=total<=116?62:178-total;
        g.enableScissor(6,60,418,180);
        for (Item it:items) {
            if (y+it.height()<60) { y+=it.height(); continue; }
            if (it.date()!=null) {
                int w=font().width(it.date());
                g.fill(14,y+7,212-w/2-6,y+8,0xff3a3e46);
                g.fill(212+w/2+6,y+7,410,y+8,0xff3a3e46);
                centered(g,it.date(),212,y+4,MUTED);
            } else {
                Chat.Line l=it.line();
                boolean mine=app.profile!=null && l.author().equalsIgnoreCase(app.profile.name());
                int ty=y;
                if (it.head()) {
                    Profile.Card c=mine?app.profile.card():card(l.author());
                    if (c!=null) avatar(g,c,12,y+1,14);
                    String name=c!=null?c.display():l.author();
                    g.text(font(),fit(name,200),32,y+1,mine?0xffc4d1dc:0xff6dcff6,false);
                    g.text(font(),TIME.format(Instant.ofEpochSecond(l.time())),38+font().width(fit(name,200)),y+1,MUTED,false);
                    ty=y+12;
                }
                wrap(g,l.text(),32,ty,370,TEXT);
            }
            y+=it.height();
        }
        if (app.chat.lines.isEmpty()) centered(g,label("chatEmpty"),212,110,MUTED);
        g.disableScissor();
        // Input with a send arrow.
        g.fill(6,180,418,200,0xff16181c);
        field(g,CHAT_FIELD,app.chat.draft,label("writeMessage"),app.chat.typing);
        boolean hover=CHAT_SEND.contains(mx,my);
        g.fill(CHAT_SEND.left(),CHAT_SEND.top(),CHAT_SEND.right(),CHAT_SEND.bottom(),hover?0xff3a404c:0xff2a2e36);
        int ax=CHAT_SEND.left()+7, ay=CHAT_SEND.top()+3;
        for (int i=0;i<5;i++) g.fill(ax+i,ay+i,ax+i+1,ay+9-i,hover?WHITE:TEXT);
        g.fill(ax+5,ay+4,ax+9,ay+5,hover?WHITE:TEXT);
    }

    private Profile.Card card(String name) {
        for (App.Friend f:app.friendList) if (f.card().name().equalsIgnoreCase(name)) return f.card();
        for (Profile.Card c:app.players()) if (c.name().equalsIgnoreCase(name)) return c;
        return null;
    }

    // ---------------------------------------------------------------- market

    private int drawMarket(GuiGraphicsExtractor g,int mx,int my) {
        Market m=app.market;
        title(g,label("marketTitle"));
        right(g,label("balance")+" "+money(app.profile.wallet()),412,49,0xffd2efa9);
        g.text(font(),caps(label("sellItem")),120,84,MUTED,false);
        var sell=m.sellable();
        if (sell.isEmpty()) text(g,label("nothingToSell"),120,100,MUTED,290);
        for (int i=0;i<sell.size();i++) {
            Box b=sellChip(i);
            Items.Item item=sell.get(i);
            boolean chosen=m.selling!=null && m.selling.id().equals(item.id());
            g.fill(b.left(),b.top(),b.right(),b.bottom(),chosen?0xff2f4459:b.contains(mx,my)?0xff2a3a4a:0xff1e2a36);
            if (chosen) outline(g,b.left(),b.top(),b.right(),b.bottom(),LIGHT);
            itemPreview(g,item,b.left()+2,b.top()+2,16);
            text(g,label(item.key()),b.left()+20,b.top()+6,TEXT,b.width()-22);
        }
        if (m.selling!=null) {
            field(g,PRICE,m.price,label("priceEmer"),m.typing);
            greenButton(g,LIST,label("listItem"),LIST.contains(mx,my));
        }
        if (!m.message.isEmpty()) text(g,label("market_"+m.message),306,148,m.message.equals("listed") || m.message.equals("soldTo")?GREEN:RED,108);
        else if (m.selling!=null) text(g,label("priceFor",label(m.selling.key())),306,148,MUTED,108);
        g.text(font(),caps(label("listings"))+" ("+m.listings.size()+")",120,168,MUTED,false);
        if (m.listings.isEmpty()) return 180+10*wrap(g,label(m.loaded?"noListings":"loading"),120,180,280,MUTED);
        int bottom=180;
        for (int i=0;i<m.listings.size();i++) {
            Market.Listing l=m.listings.get(i);
            Box b=listing(i);
            g.fill(b.left(),b.top(),b.right(),b.bottom(),0xff1e2a36);
            itemPreview(g,l.item(),b.left()+3,b.top()+3,22);
            text(g,label(l.item().key()),b.left()+30,b.top()+4,WHITE,130);
            text(g,label(l.item().kind()==Items.Kind.FRAME?"kindFrame":"kindBackground")+" · "+l.display(),b.left()+30,b.top()+15,MUTED,150);
            right(g,money(l.price()),listingButton(i).left()-6,b.top()+10,GOLD);
            boolean own=l.seller().equalsIgnoreCase(app.profile.name());
            Box button=listingButton(i);
            if (own) greyButton(g,button,label("unlist"),button.contains(mx,my));
            else if (app.profile.owns(l.item())) text(g,"✔ "+label("ownedItem"),button.left(),button.top()+4,GREEN,64);
            else greenButton(g,button,label("buyNow"),button.contains(mx,my));
            bottom=b.bottom();
        }
        return bottom;
    }

    private void itemPreview(GuiGraphicsExtractor g,Items.Item item,int x,int y,int size) {
        if (item.kind()==Items.Kind.FRAME) {
            Looks.avatar(g,app.textures,app.image(app.profile.card(),"av"),app.profile.card().face(),x+2,y+2,size-4);
            Looks.frame(g,item.index(),x+2,y+2,size-4);
        } else Looks.background(g,app.textures,item.index(),"",x,y,size,size);
    }
}
