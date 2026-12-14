package pixelpc.client.apps.steamine;

import static pixelpc.client.apps.steamine.Ui.*;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import pixelpc.steamine.Wire;

// "Friends & chat" window: opened from the status bar, docked on the right like the Steam
// friends list. Own status, search, friend requests, favorites, online and offline friends,
// and a context menu per friend. Positions depend only on data, so clicks work without a font.
final class FriendsPanel {
    static final Box AREA=new Box(246,22,418,200), CLOSE=new Box(404,24,416,34),
        SEARCH_BTN=new Box(362,49,376,61), INVITES_BTN=new Box(378,49,396,61), ADD_BTN=new Box(398,49,416,61),
        FIELD=new Box(250,49,360,61), LIST=new Box(246,63,418,200), BACK=new Box(398,65,414,77);
    static final int MENU_W=132, ROW_H=13;
    // Context menu rows; TRADE and MANAGE open a submenu.
    static final int MESSAGE=0, PROFILE=1, COMMON=2, TRADE=3, MANAGE=4;
    private static final String[] MAIN={"menuMessage","menuOpenProfile","menuCommonGames","menuTrade","menuManage"};

    record Row(int y,App.Friend friend,String header) {
        Box box() { return new Box(248,y,416,y+20); }
        Box accept() { return new Box(374,y+4,390,y+16); }
        Box decline() { return new Box(394,y+4,410,y+16); }
    }

    record Menu(App.Friend friend,int x,int y) {
        Box row(int i) { return new Box(x,y+i*ROW_H,x+MENU_W,y+(i+1)*ROW_H); }
        Box area() { return new Box(x,y,x+MENU_W,y+MAIN.length*ROW_H); }
        Box subRow(int parent,int i) {
            int sx=Math.max(6,x-MENU_W+2), sy=Math.min(y+parent*ROW_H,198-3*ROW_H);
            return new Box(sx,sy+i*ROW_H,sx+MENU_W,sy+(i+1)*ROW_H);
        }
    }

    private final App app;
    boolean open, invites, searching;
    String query="";
    Menu menu;
    int sub=-1;
    final Scroll scroll=new Scroll();

    FriendsPanel(App app) { this.app=app; }

    void toggle() {
        if (open) { close(); return; }
        open=true;
        invites=false;
        scroll.reset();
        app.send("friends",Wire.msg());
    }

    void close() {
        open=false;
        menu=null;
        sub=-1;
        searching=false;
        query="";
    }

    // ---------------------------------------------------------------- rows

    private boolean matches(App.Friend f) {
        String q=query.strip().toLowerCase(Locale.ROOT);
        return q.isEmpty() || f.card().name().toLowerCase(Locale.ROOT).contains(q) || f.card().display().toLowerCase(Locale.ROOT).contains(q);
    }

    List<App.Friend> received() { return app.friendList.stream().filter(f->f.state().equals("received")).toList(); }
    List<App.Friend> sent() { return app.friendList.stream().filter(f->f.state().equals("sent")).toList(); }

    List<Row> rows() {
        var out=new ArrayList<Row>();
        int y=64;
        if (invites) {
            out.add(new Row(y,null,"invitesTitle"));
            y+=16;
            for (App.Friend f:received()) { out.add(new Row(y,f,null)); y+=22; }
            if (!sent().isEmpty()) {
                out.add(new Row(y+2,null,"invitesSent"));
                y+=16;
                for (App.Friend f:sent()) { out.add(new Row(y,f,null)); y+=22; }
            }
            return out;
        }
        var friends=app.friendList.stream().filter(f->f.friend() && matches(f))
            .sorted(Comparator.comparing(f->f.card().display().toLowerCase(Locale.ROOT))).toList();
        var favs=friends.stream().filter(App.Friend::fav).toList();
        var on=friends.stream().filter(f->f.online() && !f.fav()).toList();
        var off=friends.stream().filter(f->!f.online() && !f.fav()).toList();
        Object[][] groups={{"favoritesGroup",favs},{"friendsOnlineGroup",on},{"friendsOfflineGroup",off}};
        for (Object[] group:groups) {
            @SuppressWarnings("unchecked") var list=(List<App.Friend>)group[1];
            if (list.isEmpty() && group[0].equals("favoritesGroup")) continue;
            out.add(new Row(y,null,group[0]+":"+list.size()));
            y+=14;
            for (App.Friend f:list) { out.add(new Row(y,f,null)); y+=22; }
            y+=4;
        }
        return out;
    }

    Box declineAll() {
        int y=80;
        for (Row r:rows()) y=Math.max(y,r.y()+(r.friend()!=null?22:16));
        return new Box(252,y+4,412,y+18);
    }

    // ---------------------------------------------------------------- input

    // True when the click belonged to the panel or its menu.
    boolean click(double x,double y) {
        if (menu!=null) {
            Menu m=menu;
            if (sub>=0) {
                String[] items=subItems(m.friend(),sub);
                for (int i=0;i<items.length;i++) if (m.subRow(sub,i).contains(x,y)) { act(m.friend(),items[i]); return true; }
            }
            for (int i=0;i<MAIN.length;i++) if (m.row(i).contains(x,y)) {
                if (i==TRADE || i==MANAGE) { sub=sub==i?-1:i; return true; }
                act(m.friend(),MAIN[i]);
                return true;
            }
            menu=null;
            sub=-1;
            if (!AREA.contains(x,y)) return false;
        }
        if (!AREA.contains(x,y)) return false;
        searching=false;
        if (CLOSE.contains(x,y)) { close(); return true; }
        if (SEARCH_BTN.contains(x,y) || FIELD.contains(x,y)) { searching=true; invites=false; return true; }
        if (INVITES_BTN.contains(x,y)) { invites=!invites; scroll.reset(); return true; }
        if (ADD_BTN.contains(x,y)) { close(); app.openCommunity(CommunityPage.FIND); return true; }
        if (!LIST.contains(x,y)) return true;
        double py=scroll.page(y);
        if (invites) {
            if (BACK.contains(x,py)) { invites=false; scroll.reset(); return true; }
            if (!received().isEmpty() && declineAll().contains(x,py)) {
                for (App.Friend f:received()) friend(f,"decline");
                return true;
            }
        }
        for (Row r:rows()) {
            if (r.friend()==null || !r.box().contains(x,py)) continue;
            App.Friend f=r.friend();
            if (invites) {
                if (f.state().equals("received") && r.accept().contains(x,py)) friend(f,"accept");
                else if (r.decline().contains(x,py)) friend(f,"decline");
                else { close(); app.openProfile(f.card()); }
                return true;
            }
            openMenu(f,x,y);
            return true;
        }
        return true;
    }

    void openMenu(App.Friend f,double x,double y) {
        int mx=(int)Math.min(Math.max(x,6),418-MENU_W), my=(int)Math.min(y,198-MAIN.length*ROW_H);
        menu=new Menu(f,mx,my);
        sub=-1;
    }

    String[] subItems(App.Friend f,int parent) {
        return parent==TRADE?new String[]{"menuInventory","menuMarket"}
            :new String[]{f.fav()?"menuUnfavorite":"menuFavorite","menuRemoveFriend","menuBlock"};
    }

    private void friend(App.Friend f,String action) {
        app.send("friend",Wire.msg().put("name",f.card().name()).put("action",action));
    }

    void act(App.Friend f,String item) {
        menu=null;
        sub=-1;
        switch (item) {
            case "menuFavorite" -> { friend(f,"favorite"); return; }
            case "menuUnfavorite" -> { friend(f,"unfavorite"); return; }
            case "menuRemoveFriend" -> { friend(f,"remove"); return; }
            case "menuBlock" -> { friend(f,"block"); return; }
            default -> {}
        }
        close();
        switch (item) {
            case "menuMessage" -> app.openChat(f.card().name());
            case "menuOpenProfile" -> app.openProfile(f.card());
            case "menuCommonGames" -> { app.openProfile(f.card()); app.openSub(ProfilePages.GAMES,0); }
            case "menuInventory" -> { app.openProfile(f.card()); app.openSub(ProfilePages.INVENTORY,0); }
            case "menuMarket" -> app.openCommunity(CommunityPage.MARKET);
            default -> {}
        }
    }

    boolean type(String input) {
        if (!searching) return false;
        StringBuilder text=new StringBuilder(query);
        input.codePoints().filter(cp->!Character.isISOControl(cp)).limit(Math.max(0,20-query.length())).forEach(text::appendCodePoint);
        query=text.toString();
        scroll.reset();
        return true;
    }

    boolean key(int key) {
        if (menu!=null && key==256) { menu=null; sub=-1; return true; }
        if (searching) {
            switch (key) {
                case 259 -> { if (!query.isEmpty()) query=query.substring(0,query.offsetByCodePoints(query.length(),-1)); }
                case 256 -> { searching=false; query=""; }
                case 257, 335 -> searching=false;
                default -> { return false; }
            }
            return true;
        }
        if (key==256) { close(); return true; }
        return false;
    }

    boolean wheel(double x,double y,double delta) { return LIST.contains(x,y) && scroll.wheel(LIST,delta); }

    // ---------------------------------------------------------------- drawing

    void render(GuiGraphicsExtractor g,int mx,int my) {
        // Shadow and body.
        g.fill(AREA.left()-2,AREA.top(),AREA.left(),AREA.bottom(),0x66000000);
        g.fill(AREA.left(),AREA.top(),AREA.right(),AREA.bottom(),0xff1e2127);
        // Own status.
        vertical(g,AREA.left(),22,AREA.right(),48,0xff2c4c66,0xff1f2c3a);
        var me=app.profile.card();
        Looks.avatar(g,app.textures,app.image(me,"av"),me.face(),251,25,20);
        Looks.frame(g,me.frame(),251,25,20);
        text(g,me.display()+" ▾",276,27,LIGHT,124);
        g.text(font(),label("online"),276,38,0xff57a6c9,false);
        g.text(font(),"✕",CLOSE.left()+2,CLOSE.top()+1,CLOSE.contains(mx,my)?WHITE:MUTED,false);
        // Bar: title or search field, requests and add-friend buttons.
        vertical(g,AREA.left(),48,AREA.right(),62,0xff4b5260,0xff3a404c);
        if (searching || !query.isEmpty()) field(g,FIELD,query,label("searchFriends"),searching);
        else g.text(font(),caps(label("friends")),252,52,TEXT,false);
        iconButton(g,SEARCH_BTN,mx,my,false);
        magnifier(g,SEARCH_BTN.left()+3,SEARCH_BTN.top()+2,SEARCH_BTN.contains(mx,my)?WHITE:TEXT);
        iconButton(g,INVITES_BTN,mx,my,invites);
        person(g,INVITES_BTN.left()+3,INVITES_BTN.top()+2,invites?GOLD:INVITES_BTN.contains(mx,my)?WHITE:TEXT);
        int requests=received().size();
        if (requests>0) {
            g.fill(INVITES_BTN.right()-7,INVITES_BTN.top()+5,INVITES_BTN.right()-1,INVITES_BTN.bottom()-1,0xffd94126);
            String n=requests>9?"9":String.valueOf(requests);
            g.pose().pushMatrix();
            g.pose().translate(INVITES_BTN.right()-6,INVITES_BTN.top()+6);
            g.pose().scale(.6f,.6f);
            g.text(font(),n,1,0,WHITE,false);
            g.pose().popMatrix();
        }
        iconButton(g,ADD_BTN,mx,my,false);
        person(g,ADD_BTN.left()+3,ADD_BTN.top()+2,ADD_BTN.contains(mx,my)?WHITE:TEXT);
        g.fill(ADD_BTN.right()-7,ADD_BTN.top()+6,ADD_BTN.right()-2,ADD_BTN.top()+7,GREEN);
        g.fill(ADD_BTN.right()-5,ADD_BTN.top()+4,ADD_BTN.right()-4,ADD_BTN.top()+9,GREEN);
        g.fill(AREA.left()+4,62,AREA.right()-4,63,0xff1a6f9a);
        // List.
        boolean overMenu=menu!=null && (menu.area().contains(mx,my) || sub>=0 && subArea().contains(mx,my));
        int py=overMenu?-1000:scroll.mouse(LIST,mx,my);
        scroll.begin(g,LIST);
        int bottom=invites?drawInvites(g,mx,py):drawFriends(g,mx,py);
        scroll.end(g,LIST,bottom+6);
        if (menu!=null) drawMenu(g,mx,my);
    }

    private Box subArea() {
        int n=subItems(menu.friend(),sub).length;
        Box first=menu.subRow(sub,0);
        return new Box(first.left(),first.top(),first.right(),first.top()+n*ROW_H);
    }

    private static void iconButton(GuiGraphicsExtractor g,Box b,int mx,int my,boolean active) {
        if (active || b.contains(mx,my)) g.fill(b.left(),b.top(),b.right(),b.bottom(),active?0xff2f4459:0xff5a6272);
    }

    // A tiny head-and-shoulders icon.
    private static void person(GuiGraphicsExtractor g,int x,int y,int color) {
        g.fill(x+2,y,x+6,y+4,color);
        g.fill(x,y+5,x+8,y+9,color);
        g.fill(x+1,y+4,x+7,y+5,color);
    }

    private void avatar(GuiGraphicsExtractor g,App.Friend f,int x,int y,int size) {
        Looks.avatar(g,app.textures,app.image(f.card(),"av"),f.card().face(),x,y,size);
        Looks.frame(g,f.card().frame(),x,y,size);
        if (f.online()) g.fill(x+size+1,y,x+size+2,y+size,LIGHT);
    }

    private int drawFriends(GuiGraphicsExtractor g,int mx,int my) {
        var rows=rows();
        int bottom=64;
        boolean any=rows.stream().anyMatch(r->r.friend()!=null);
        for (Row r:rows) {
            if (r.friend()==null) {
                String[] h=r.header().split(":");
                String title=label(h[0]);
                g.text(font(),title,252,r.y()+3,TEXT,false);
                g.text(font(),"("+h[1]+")",256+font().width(title),r.y()+3,MUTED,false);
                if (h[0].equals("friendsOfflineGroup")) g.fill(250,r.y()-3,414,r.y()-2,0xff32363e);
                bottom=r.y()+14;
                continue;
            }
            App.Friend f=r.friend();
            Box b=r.box();
            boolean hover=b.contains(mx,my) || menu!=null && menu.friend().card().name().equals(f.card().name());
            if (hover) g.fill(b.left(),b.top(),b.right(),b.bottom(),0xff2c3340);
            avatar(g,f,b.left()+3,b.top()+2,16);
            text(g,f.card().display(),b.left()+25,b.top()+2,f.online()?0xff6dcff6:0xffaeb3b8,140);
            text(g,f.online()?label("online"):seen(f.seen()),b.left()+25,b.top()+11,f.online()?0xff4c91ac:MUTED,140);
            if (f.fav()) right(g,"★",b.right()-4,b.top()+6,GOLD);
            int n=app.chat.unread.getOrDefault(f.card().name().toLowerCase(Locale.ROOT),0);
            if (n>0) right(g,"✉ "+n,b.right()-(f.fav()?14:4),b.top()+6,GOLD);
            bottom=b.bottom();
        }
        if (!any) bottom=66+10*wrap(g,label(query.isBlank()?"noFriendsYet":"noFriendsFound"),252,bottom+4,160,MUTED);
        return bottom;
    }

    private int drawInvites(GuiGraphicsExtractor g,int mx,int my) {
        int bottom=80;
        for (Row r:rows()) {
            if (r.friend()==null) {
                g.text(font(),label(r.header()),252,r.y()+4,r.header().equals("invitesTitle")?GOLD:MUTED,false);
                if (r.header().equals("invitesTitle"))
                    g.text(font(),"←",BACK.left()+3,BACK.top()+2,BACK.contains(mx,my)?WHITE:GOLD,false);
                continue;
            }
            App.Friend f=r.friend();
            Box b=r.box();
            if (b.contains(mx,my)) g.fill(b.left(),b.top(),b.right(),b.bottom(),0xff2c3340);
            avatar(g,f,b.left()+3,b.top()+2,16);
            text(g,f.card().display(),b.left()+25,b.top()+2,WHITE,96);
            text(g,"@"+f.card().name(),b.left()+25,b.top()+11,MUTED,96);
            if (f.state().equals("received")) roundButton(g,r.accept(),"✔",r.accept().contains(mx,my));
            roundButton(g,r.decline(),"✕",r.decline().contains(mx,my));
            bottom=b.bottom();
        }
        if (received().isEmpty() && sent().isEmpty()) return 84+10*wrap(g,label("noInvites"),252,84,160,MUTED);
        if (!received().isEmpty()) {
            Box all=declineAll();
            greyButton(g,all,label("declineAll"),all.contains(mx,my));
            bottom=all.bottom();
        }
        return bottom;
    }

    private static void roundButton(GuiGraphicsExtractor g,Box b,String s,boolean hover) {
        outline(g,b.left(),b.top(),b.right(),b.bottom(),hover?WHITE:0xff5a6272);
        centered(g,s,b,hover?WHITE:MUTED);
    }

    private void drawMenu(GuiGraphicsExtractor g,int mx,int my) {
        Menu m=menu;
        for (int i=0;i<MAIN.length;i++) if ((i==TRADE || i==MANAGE) && m.row(i).contains(mx,my)) sub=i;
        Box a=m.area();
        menuBox(g,a);
        for (int i=0;i<MAIN.length;i++) {
            Box b=m.row(i);
            boolean hover=b.contains(mx,my) || sub==i;
            if (hover) g.fill(b.left()+1,b.top(),b.right()-1,b.bottom(),0xff4f5564);
            text(g,label(MAIN[i]),b.left()+6,b.top()+3,hover?WHITE:TEXT,MENU_W-18);
            if (i==TRADE || i==MANAGE) g.text(font(),"›",b.right()-8,b.top()+3,TEXT,false);
            if (i==PROFILE) g.fill(b.left()+4,b.top(),b.right()-4,b.top()+1,0xff5d6470);
        }
        if (sub<0) return;
        String[] items=subItems(m.friend(),sub);
        menuBox(g,subArea());
        for (int i=0;i<items.length;i++) {
            Box b=m.subRow(sub,i);
            boolean hover=b.contains(mx,my);
            if (hover) g.fill(b.left()+1,b.top(),b.right()-1,b.bottom(),0xff4f5564);
            text(g,label(items[i]),b.left()+6,b.top()+3,items[i].equals("menuBlock")?RED:hover?WHITE:TEXT,MENU_W-10);
        }
    }

    private static void menuBox(GuiGraphicsExtractor g,Box b) {
        g.fill(b.left()-1,b.top()-1,b.right()+2,b.bottom()+2,0x88000000);
        g.fill(b.left(),b.top(),b.right(),b.bottom(),0xff3d4450);
        outline(g,b.left(),b.top(),b.right(),b.bottom(),0xff4b5260);
    }

    // "Online 2 h ago" from the server's last sign-out time.
    static String seen(long epoch) {
        if (epoch<=0) return label("offline");
        long minutes=Math.max(1,(System.currentTimeMillis()/1000-epoch)/60);
        if (minutes<60) return label("seenMinutes",minutes);
        long hours=minutes/60;
        if (hours<24) return label("seenHours",hours);
        long days=hours/24;
        if (days<7) return label("seenDays",days);
        if (days<35) return label("seenWeeks",days/7);
        return label("seenMonths",Math.max(1,days/30));
    }
}
