package pixelpc.client.apps.steamine;

import static pixelpc.client.apps.steamine.Ui.*;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import pixelpc.steamine.Items;
import pixelpc.steamine.Profile;
import pixelpc.steamine.Wire;

// Community tab: friends, player search, chat and the market, with a sub-navigation bar.
// Row positions depend only on data, so clicks work without a font.
final class CommunityPage {
    static final int FRIENDS=0, FIND=1, CHAT=2, MARKET=3;
    static final Box VIEW=new Box(6,62,418,200);
    static Box tab(int i) { return new Box(new int[]{12,94,186,248}[i],46,new int[]{92,184,246,368}[i],60); }
    static final Box SEARCH=new Box(30,66,300,80), CHAT_FIELD=new Box(134,183,338,198), CHAT_SEND=new Box(340,183,410,198),
        PRICE=new Box(30,122,130,136), LIST=new Box(134,122,214,136);
    private static final DateTimeFormatter TIME=DateTimeFormatter.ofPattern("dd.MM HH:mm").withZone(ZoneId.systemDefault());

    private final App app;
    int view=FRIENDS;
    final Scroll scroll=new Scroll();
    String query="";
    boolean searching;

    CommunityPage(App app) { this.app=app; }

    void open(int next) {
        view=next;
        scroll.reset();
        searching=false;
        app.chat.typing=view==CHAT && !app.chat.with.isEmpty();
        if (view==MARKET) app.market.reload();
        if (view==FIND) app.send("players",Wire.msg());
        if (view==FRIENDS || view==CHAT) app.send("friends",Wire.msg());
    }

    // ---------------------------------------------------------------- rows

    record Row(int y,Profile.Card card,String state,boolean online,String header) {
        Box box() { return new Box(30,y,394,y+24); }
        Box first() { return new Box(286,y+5,340,y+19); }
        Box second() { return new Box(344,y+5,390,y+19); }
    }

    List<Row> friendRows() {
        var out=new ArrayList<Row>();
        int y=66;
        var requests=app.friendList.stream().filter(f->!f.state().equals("friend")).toList();
        var on=app.friendList.stream().filter(f->f.state().equals("friend") && f.online()).toList();
        var off=app.friendList.stream().filter(f->f.state().equals("friend") && !f.online()).toList();
        Object[][] groups={{"requests",requests},{"friendsOnline",on},{"friendsOffline",off}};
        for (Object[] group:groups) {
            @SuppressWarnings("unchecked") var list=(List<App.Friend>)group[1];
            if (list.isEmpty()) continue;
            out.add(new Row(y,null,"",false,(String)group[0]+":"+list.size()));
            y+=14;
            for (App.Friend f:list) { out.add(new Row(y,f.card(),f.state(),f.online(),null)); y+=26; }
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

    static Row playerRow(int i,Profile.Card c,String state) { return new Row(86+i*26,c,state,false,null); }

    static Box chatFriend(int i) { return new Box(12,66+i*22,128,86+i*22); }
    static Box sellChip(int i) { return new Box(30+i*62,96,88+i*62,116); }
    static Box listing(int i) { return new Box(30,160+i*30,394,188+i*30); }
    static Box listingButton(int i) { return new Box(326,167+i*30,390,181+i*30); }

    List<App.Friend> chatFriends() { return app.friendList.stream().filter(f->f.state().equals("friend")).toList(); }

    // ---------------------------------------------------------------- input

    void click(double x,double y) {
        for (int i=0;i<4;i++) if (tab(i).contains(x,y)) { open(i); return; }
        searching=false;
        if (view==CHAT) { clickChat(x,y); return; }
        if (!VIEW.contains(x,y)) return;
        double py=scroll.page(y);
        switch (view) {
            case FRIENDS -> {
                for (Row r:friendRows()) {
                    if (r.card()==null || !r.box().contains(x,py)) continue;
                    String n=r.card().name();
                    if (r.state().equals("received") && r.first().contains(x,py)) friend(n,"accept");
                    else if (!r.state().equals("friend") && r.second().contains(x,py)) friend(n,"remove");
                    else if (r.state().equals("friend") && r.second().contains(x,py)) { open(CHAT); app.chat.open(n); }
                    else app.openProfile(r.card());
                    return;
                }
            }
            case FIND -> {
                if (SEARCH.contains(x,py)) { searching=true; return; }
                var list=found();
                for (int i=0;i<list.size();i++) {
                    Profile.Card c=list.get(i);
                    Row r=playerRow(i,c,app.friendState(c.name()));
                    if (!r.box().contains(x,py)) continue;
                    if (r.second().contains(x,py)) {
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
            case MARKET -> clickMarket(x,py);
            default -> {}
        }
    }

    private void friend(String name,String action) { app.send("friend",Wire.msg().put("name",name).put("action",action)); }

    private void clickChat(double x,double y) {
        var friends=chatFriends();
        for (int i=0;i<friends.size();i++) if (chatFriend(i).contains(x,y)) { app.chat.open(friends.get(i).card().name()); return; }
        app.chat.typing=CHAT_FIELD.contains(x,y) && !app.chat.with.isEmpty();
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
        if (!searching) return false;
        StringBuilder text=new StringBuilder(query);
        input.codePoints().filter(cp->!Character.isISOControl(cp)).limit(Math.max(0,24-query.length())).forEach(text::appendCodePoint);
        query=text.toString();
        return true;
    }

    boolean key(int key) {
        if (view==CHAT) return app.chat.key(key);
        if (view==MARKET) return app.market.key(key);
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
        vertical(g,6,44,418,200,0xff1b2838,0xff10161e);
        if (view==CHAT) drawChat(g,mx,my);
        else {
            int py=scroll.mouse(VIEW,mx,my);
            scroll.begin(g,VIEW);
            int bottom=switch (view) {
                case FIND -> drawFind(g,mx,py);
                case MARKET -> drawMarket(g,mx,py);
                default -> drawFriends(g,mx,py);
            };
            scroll.end(g,VIEW,bottom+6);
        }
        // Sub-navigation, painted over the page.
        vertical(g,10,44,414,62,NAV,NAV_DARK);
        long requests=app.friendList.stream().filter(f->f.state().equals("received")).count();
        int unread=app.chat.unreadTotal();
        String[] names={label("friends")+" ("+app.friendList.stream().filter(f->f.state().equals("friend")).count()+")",
            label("findPlayers"),label("chatTab")+(unread>0?" ("+unread+")":""),label("market")};
        for (int i=0;i<4;i++) {
            Box b=tab(i);
            if (view==i || b.contains(mx,my)) g.fill(b.left(),b.top(),b.right(),b.bottom(),view==i?0xff3b78a5:0xff35688f);
            centered(g,names[i],b,(i==0 && requests>0) || (i==2 && unread>0)?GOLD:WHITE);
        }
    }

    private void avatar(GuiGraphicsExtractor g,Profile.Card c,int x,int y,int size) {
        Looks.avatar(g,app.textures,app.image(c,"av"),c.face(),x,y,size);
        Looks.frame(g,c.frame(),x,y,size);
    }

    private void person(GuiGraphicsExtractor g,Row r,int mx,int my,String status,int statusColor) {
        Box b=r.box();
        g.fill(b.left(),b.top(),b.right(),b.bottom(),b.contains(mx,my)?0xff2a3a4a:0xff1e2a36);
        avatar(g,r.card(),b.left()+4,b.top()+3,18);
        if (r.online()) g.fill(b.left()+20,b.top()+17,b.left()+24,b.top()+21,LIGHT);
        text(g,r.card().display(),b.left()+28,b.top()+4,r.online()?LIGHT:WHITE,220);
        text(g,status,b.left()+28,b.top()+14,statusColor,220);
    }

    private int drawFriends(GuiGraphicsExtractor g,int mx,int my) {
        var rows=friendRows();
        if (rows.isEmpty()) return 66+10*wrap(g,label("noFriendsYet"),30,70,360,MUTED);
        int bottom=66;
        for (Row r:rows) {
            if (r.card()==null) {
                String[] h=r.header().split(":");
                g.text(font(),caps(label(h[0]))+" ("+h[1]+")",30,r.y()+2,MUTED,false);
                continue;
            }
            switch (r.state()) {
                case "received" -> {
                    person(g,r,mx,my,label("wantsFriend"),GOLD);
                    greenButton(g,r.first(),label("accept"),r.first().contains(mx,my));
                    greyButton(g,r.second(),"✕",r.second().contains(mx,my));
                }
                case "sent" -> {
                    person(g,r,mx,my,label("requestSent"),MUTED);
                    greyButton(g,r.second(),label("cancel"),r.second().contains(mx,my));
                }
                default -> {
                    person(g,r,mx,my,label(r.online()?"online":"offline"),r.online()?LIGHT:MUTED);
                    blueButton(g,r.second(),label("chatTab"),r.second().contains(mx,my));
                    int n=app.chat.unread.getOrDefault(r.card().name().toLowerCase(Locale.ROOT),0);
                    if (n>0) right(g,"● "+n,r.first().right(),r.y()+9,GOLD);
                }
            }
            bottom=r.box().bottom();
        }
        return bottom;
    }

    private int drawFind(GuiGraphicsExtractor g,int mx,int my) {
        field(g,SEARCH,query,label("searchPlayers"),searching);
        var list=found();
        right(g,label("count",list.size()),394,69,MUTED);
        if (list.isEmpty()) return 90+10*wrap(g,label("noPlayers"),30,90,360,MUTED);
        int bottom=86;
        for (int i=0;i<list.size();i++) {
            Profile.Card c=list.get(i);
            String state=app.friendState(c.name());
            Row r=new Row(86+i*26,c,state,app.online(c.name()),null);
            person(g,r,mx,my,"@"+c.name()+" · "+label("hours",hours(c.play())),MUTED);
            Box b=r.second();
            boolean hover=b.contains(mx,my);
            switch (state) {
                case "" -> greenButton(g,new Box(b.left()-40,b.top(),b.right(),b.bottom()),"+ "+label("addFriend"),hover);
                case "received" -> greenButton(g,new Box(b.left()-40,b.top(),b.right(),b.bottom()),label("accept"),hover);
                case "sent" -> greyButton(g,new Box(b.left()-40,b.top(),b.right(),b.bottom()),label("requestSent"),hover);
                case "friend" -> text(g,"✔ "+label("isFriend"),b.left()-36,b.top()+4,GREEN,80);
                default -> text(g,label("thisIsYou"),b.left()-36,b.top()+4,MUTED,80);
            }
            bottom=r.box().bottom();
        }
        return bottom;
    }

    private void drawChat(GuiGraphicsExtractor g,int mx,int my) {
        var friends=chatFriends();
        g.fill(10,64,130,198,0xff171d25);
        if (friends.isEmpty()) wrap(g,label("noFriendsChat"),16,70,108,MUTED);
        for (int i=0;i<friends.size();i++) {
            App.Friend f=friends.get(i);
            Box b=chatFriend(i);
            boolean active=f.card().name().equalsIgnoreCase(app.chat.with);
            if (active || b.contains(mx,my)) g.fill(b.left(),b.top(),b.right(),b.bottom(),active?0xff2f4459:0xff232c38);
            avatar(g,f.card(),b.left()+3,b.top()+3,14);
            text(g,f.card().display(),b.left()+21,b.top()+2,f.online()?LIGHT:TEXT,b.width()-36);
            text(g,label(f.online()?"online":"offline"),b.left()+21,b.top()+11,f.online()?LIGHT:MUTED,b.width()-36);
            int n=app.chat.unread.getOrDefault(f.card().name().toLowerCase(Locale.ROOT),0);
            if (n>0) right(g,String.valueOf(n),b.right()-3,b.top()+6,GOLD);
        }
        g.fill(134,64,410,198,0xff1e2530);
        if (app.chat.with.isEmpty()) { centered(g,label("pickFriend"),272,120,MUTED); return; }
        Profile.Card with=null;
        for (App.Friend f:friends) if (f.card().name().equalsIgnoreCase(app.chat.with)) with=f.card();
        g.fill(134,64,410,80,0xff2a3442);
        if (with!=null) avatar(g,with,138,66,12);
        text(g,with!=null?with.display():app.chat.with,154,68,WHITE,170);
        right(g,label(app.online(app.chat.with)?"online":"offline"),406,68,app.online(app.chat.with)?LIGHT:MUTED);
        // Messages, newest at the bottom, clipped to the history area.
        g.enableScissor(134,81,410,181);
        int y=178;
        var lines=app.chat.lines;
        for (int i=lines.size()-1;i>=0 && y>81;i--) {
            Chat.Line l=lines.get(i);
            int n=Ui.lines(l.text(),266);
            y-=n*10+11;
            boolean mine=app.profile!=null && l.author().equalsIgnoreCase(app.profile.name());
            g.text(font(),fit(mine?app.profile.card().display():(with!=null?with.display():l.author()),180),140,y,mine?GREEN:LIGHT,false);
            right(g,TIME.format(Instant.ofEpochSecond(l.time())),404,y,MUTED);
            wrap(g,l.text(),140,y+10,266,TEXT);
            y-=3;
        }
        if (lines.isEmpty()) centered(g,label("chatEmpty"),272,124,MUTED);
        g.disableScissor();
        field(g,CHAT_FIELD,app.chat.draft,label("writeMessage"),app.chat.typing);
        blueButton(g,CHAT_SEND,label("post"),CHAT_SEND.contains(mx,my));
    }

    private int drawMarket(GuiGraphicsExtractor g,int mx,int my) {
        Market m=app.market;
        scaled(g,label("marketTitle"),30,66,1.25f,WHITE,false);
        right(g,label("balance")+" "+money(app.profile.wallet()),394,68,LIGHT);
        g.text(font(),caps(label("sellItem")),30,84,MUTED,false);
        var sell=m.sellable();
        if (sell.isEmpty()) text(g,label("nothingToSell"),30,100,MUTED,360);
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
            field(g,PRICE,m.price,label("priceMc"),m.typing);
            greenButton(g,LIST,label("listItem"),LIST.contains(mx,my));
        }
        if (!m.message.isEmpty()) text(g,label("market_"+m.message),220,126,m.message.equals("listed") || m.message.equals("soldTo")?GREEN:RED,174);
        else if (m.selling!=null) text(g,label("priceFor",label(m.selling.key())),220,126,MUTED,174);
        g.text(font(),caps(label("listings"))+" ("+m.listings.size()+")",30,146,MUTED,false);
        if (m.listings.isEmpty()) return 160+10*wrap(g,label(m.loaded?"noListings":"loading"),30,160,360,MUTED);
        int bottom=160;
        for (int i=0;i<m.listings.size();i++) {
            Market.Listing l=m.listings.get(i);
            Box b=listing(i);
            g.fill(b.left(),b.top(),b.right(),b.bottom(),0xff1e2a36);
            itemPreview(g,l.item(),b.left()+3,b.top()+3,22);
            text(g,label(l.item().key()),b.left()+30,b.top()+4,WHITE,150);
            text(g,label(l.item().kind()==Items.Kind.FRAME?"kindFrame":"kindBackground")+" · "+l.display(),b.left()+30,b.top()+15,MUTED,170);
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
