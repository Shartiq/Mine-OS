package pixelpc.client.apps.steamine;

import static pixelpc.client.apps.steamine.Ui.*;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import pixelpc.client.apps.mine.MineStats.Medal;

// Profile sub-pages: "Games" (play time, last launch, achievements) and "Inventory"
// (item grid with a details pane). Shown for the own profile and for other players.
final class ProfilePages {
    static final int GAMES=1, INVENTORY=2;
    static final Box VIEW=new Box(6,44,418,200), BACK=new Box(60,50,300,70),
        GAME_ROW=new Box(30,106,394,170), EQUIP=new Box(230,184,320,199);
    private static final DateTimeFormatter WHEN=DateTimeFormatter.ofPattern("dd.MM.yyyy").withZone(ZoneId.systemDefault());

    static Box tile(int i) { return new Box(36+i%5*36,114+i/5*36,68+i%5*36,146+i/5*36); }

    private final App app;
    int page, selected;

    ProfilePages(App app,int page) { this.app=app; this.page=page; }

    // Returns false when the sub-page should close.
    boolean click(double x,double y,Profile.Card c,boolean own) {
        if (!VIEW.contains(x,y)) return true;
        double py=app.pageScroll().page(y);
        if (BACK.contains(x,py)) return false;
        if (page==GAMES) {
            if (own && c.owns() && GAME_ROW.contains(x,py)) app.page(App.LIBRARY_TAB);
            return true;
        }
        var items=c.inventory();
        for (int i=0;i<items.size();i++) if (tile(i).contains(x,py)) { selected=i; return true; }
        if (own && !items.isEmpty() && EQUIP.contains(x,py)) equip(items.get(Math.min(selected,items.size()-1)));
        return true;
    }

    private void equip(Looks.Item item) {
        Profile p=app.profile;
        Profile.Card c=p.card();
        int frame=item.kind()==Looks.Kind.FRAME?item.index():c.frame();
        int bg=item.kind()==Looks.Kind.BACKGROUND?item.index():c.bg();
        try {
            p.customize(new Profile.Look(c.nick(),c.about(),c.avatar(),c.face(),frame,bg,c.bgImage(),c.theme(),c.badge()));
        } catch (java.io.IOException | IllegalStateException e) { app.error="io"; }
    }

    void render(GuiGraphicsExtractor g,int mx,int my,Profile.Card c,boolean own) {
        Looks.Theme t=Looks.theme(c.theme());
        g.fill(6,44,418,200,0xff1b2838);
        int py=app.pageScroll().mouse(VIEW,mx,my);
        app.pageScroll().begin(g,VIEW);
        // Header: avatar, name and the page name.
        vertical(g,30,46,394,74,0xff2e3440,0xff262b33);
        Looks.avatar(g,app.textures,c.avatar(),c.face(),36,49,22);
        Looks.frame(g,c.frame(),36,49,22);
        String name=fit(c.display(),120);
        scaled(g,name,64,53,1.25f,BACK.contains(mx,py)?LIGHT:WHITE,false);
        text(g,"» "+label(page==GAMES?"games":"inventory"),64+(int)(font().width(name)*1.25f)+6,56,TEXT,150);
        int bottom=page==GAMES?games(g,mx,py,c,own,t):inventory(g,mx,py,c,own,t);
        app.pageScroll().end(g,VIEW,bottom+6);
    }

    private int games(GuiGraphicsExtractor g,int mx,int my,Profile.Card c,boolean own,Looks.Theme t) {
        int count=c.owns()?1:0;
        g.text(font(),label("allGames")+" ("+count+")",34,86,WHITE,false);
        g.fill(34,96,34+font().width(label("allGames")+" ("+count+")"),97,ACCENT);
        if (!c.owns()) return 100+10*wrap(g,label("noGames"),34,110,356,MUTED);
        Box r=GAME_ROW;
        g.fill(r.left(),r.top(),r.right(),r.bottom(),own && r.contains(mx,my)?0xff2a3f52:0xff1f2d3b);
        g.fill(34,110,146,166,0xff0f1e32);
        g.enableScissor(34,110,146,166);
        App.cover(g,34,96,1f,false);
        g.disableScissor();
        scaled(g,gameTitle(),152,110,1.25f,WHITE,false);
        long play=own?app.playTicks():c.play();
        g.text(font(),caps(label("totalTime"))+":",152,124,MUTED,false);
        g.text(font(),label("hours",hours(play)),152,134,TEXT,false);
        long last=own && app.profile!=null?app.profile.lastLaunch():0;
        g.text(font(),caps(label("lastLaunch"))+":",262,124,MUTED,false);
        g.text(font(),last==0?"—":WHEN.format(Instant.ofEpochSecond(last)),262,134,TEXT,false);
        int earned=Math.max(0,app.earnedCount());
        g.text(font(),caps(label("medals"))+":",152,148,MUTED,false);
        right(g,earned+" / "+Medal.values().length,388,148,TEXT);
        g.fill(152,158,388,161,0xff0f1114);
        if (earned>0) g.fill(152,158,152+236*earned/Medal.values().length,161,ACCENT);
        return r.bottom();
    }

    private int inventory(GuiGraphicsExtractor g,int mx,int my,Profile.Card c,boolean own,Looks.Theme t) {
        var items=c.inventory();
        // Category tab, like a per-game inventory tab.
        g.fill(34,82,170,102,0xff16202d);
        g.pose().pushMatrix();
        g.pose().translate(38,85);
        g.pose().scale(.66f,.66f);
        app.icon(g);
        g.pose().popMatrix();
        text(g,"Steamine ("+items.size()+")",56,88,WHITE,110);
        g.fill(30,104,394,196,0xff16202d);
        if (items.isEmpty()) return 104+10*wrap(g,label("emptyInventory"),36,112,350,MUTED);
        selected=Math.min(selected,items.size()-1);
        int gridBottom=0;
        for (int i=0;i<items.size();i++) {
            Box b=tile(i);
            Looks.Item item=items.get(i);
            g.fill(b.left(),b.top(),b.right(),b.bottom(),0xff2a3a4a);
            if (item.kind()==Looks.Kind.FRAME) {
                Looks.avatar(g,app.textures,c.avatar(),c.face(),b.left()+7,b.top()+7,18);
                Looks.frame(g,item.index(),b.left()+7,b.top()+7,18);
            } else Looks.background(g,app.textures,item.index(),"",b.left()+2,b.top()+2,b.width()-4,b.height()-4);
            if (i==selected) outline(g,b.left()-1,b.top()-1,b.right()+1,b.bottom()+1,LIGHT);
            else if (b.contains(mx,my)) outline(g,b.left(),b.top(),b.right(),b.bottom(),MUTED);
            gridBottom=b.bottom();
        }
        // Details pane of the selected item.
        Looks.Item item=items.get(selected);
        g.fill(224,108,390,200,0xff1b2838);
        outline(g,224,108,390,200,0xff3d6c8d);
        if (item.kind()==Looks.Kind.FRAME) {
            Looks.avatar(g,app.textures,c.avatar(),c.face(),288,114,36);
            Looks.frame(g,item.index(),288,114,36);
        } else Looks.background(g,app.textures,item.index(),"",230,112,154,40);
        text(g,label(item.key()),230,156,WHITE,156);
        text(g,label(item.kind()==Looks.Kind.FRAME?"kindFrame":"kindBackground")+" · Steamine",230,166,MUTED,156);
        boolean equipped=item.kind()==Looks.Kind.FRAME?c.frame()==item.index():c.bg()==item.index();
        if (equipped) text(g,"✔ "+label("equipped"),230,188,GREEN,156);
        else if (own) blueButton(g,EQUIP,label("equip"),EQUIP.contains(mx,my));
        return Math.max(gridBottom,200);
    }
}
