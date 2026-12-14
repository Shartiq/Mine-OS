package pixelpc.client.apps.steamine;

import pixelpc.steamine.Items;
import pixelpc.steamine.Profile;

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
        EQUIP=new Box(230,184,320,199);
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
            var list=owned(c);
            for (int i=0;i<list.size();i++)
                if (own && gameRow(i).contains(x,py)) { app.pick=list.get(i); app.page(App.LIBRARY_TAB); }
            return true;
        }
        var items=c.inventory();
        for (int i=0;i<items.size();i++) if (tile(i).contains(x,py)) { selected=i; return true; }
        if (own && !items.isEmpty() && EQUIP.contains(x,py)) equip(items.get(Math.min(selected,items.size()-1)));
        return true;
    }

    private void equip(Items.Item item) {
        Profile.Card c=app.profile.card();
        int frame=item.kind()==Items.Kind.FRAME?item.index():c.frame();
        int bg=item.kind()==Items.Kind.BACKGROUND?item.index():c.bg();
        app.send("customize",Editor.look(c.nick(),c.about(),c.avatar(),c.face(),frame,bg,c.bgImage(),c.theme(),c.badge()));
    }

    void render(GuiGraphicsExtractor g,int mx,int my,Profile.Card c,boolean own) {
        Looks.Theme t=Looks.theme(c.theme());
        g.fill(6,44,418,200,0xff1b2838);
        int py=app.pageScroll().mouse(VIEW,mx,my);
        app.pageScroll().begin(g,VIEW);
        // Header: avatar, name and the page name.
        vertical(g,30,46,394,74,0xff2e3440,0xff262b33);
        Looks.avatar(g,app.textures,app.image(c,"av"),c.face(),36,49,22);
        Looks.frame(g,c.frame(),36,49,22);
        String name=fit(c.display(),120);
        scaled(g,name,64,53,1.25f,BACK.contains(mx,py)?LIGHT:WHITE,false);
        text(g,"» "+label(page==GAMES?"games":"inventory"),64+(int)(font().width(name)*1.25f)+6,56,TEXT,150);
        int bottom=page==GAMES?games(g,mx,py,c,own,t):inventory(g,mx,py,c,own,t);
        app.pageScroll().end(g,VIEW,bottom+6);
    }

    static Box gameRow(int i) { return new Box(30,106+i*70,394,170+i*70); }

    static java.util.List<Catalog.Entry> owned(Profile.Card c) {
        var out=new java.util.ArrayList<Catalog.Entry>();
        for (Catalog.Entry e:Catalog.ALL) if (c.owns(e.id())) out.add(e);
        return out;
    }

    private int games(GuiGraphicsExtractor g,int mx,int my,Profile.Card c,boolean own,Looks.Theme t) {
        var list=owned(c);
        String title=label("allGames")+" ("+list.size()+")";
        g.text(font(),title,34,86,WHITE,false);
        g.fill(34,96,34+font().width(title),97,ACCENT);
        if (list.isEmpty()) return 100+10*wrap(g,label("noGames"),34,110,356,MUTED);
        int bottom=0;
        for (int i=0;i<list.size();i++) {
            Catalog.Entry e=list.get(i);
            Box r=gameRow(i);
            int y=r.top();
            g.fill(r.left(),r.top(),r.right(),r.bottom(),own && r.contains(mx,my)?0xff2a3f52:0xff1f2d3b);
            g.fill(34,y+4,146,y+60,0xff0f1e32);
            g.enableScissor(34,y+4,146,y+60);
            Covers.cover(g,e.id(),34,y-10,1f);
            g.disableScissor();
            scaled(g,e.name(),152,y+4,1.25f,WHITE,false);
            if (e.medals()) {
                long play=own?app.playTicks():c.play();
                g.text(font(),caps(label("totalTime"))+":",152,y+18,MUTED,false);
                g.text(font(),label("hours",hours(play)),152,y+28,TEXT,false);
                long last=own && app.profile!=null?app.profile.lastLaunch():0;
                g.text(font(),caps(label("lastLaunch"))+":",262,y+18,MUTED,false);
                g.text(font(),last==0?"—":WHEN.format(Instant.ofEpochSecond(last)),262,y+28,TEXT,false);
                int earned=own?Math.max(0,app.earnedCount()):c.level();
                g.text(font(),caps(label("medals"))+":",152,y+42,MUTED,false);
                right(g,earned+" / "+Medal.values().length,388,y+42,TEXT);
                g.fill(152,y+52,388,y+55,0xff0f1114);
                if (earned>0) g.fill(152,y+52,152+236*earned/Medal.values().length,y+55,ACCENT);
            } else {
                g.text(font(),caps(label("record"))+":",152,y+18,MUTED,false);
                g.text(font(),own?app.records.getOrDefault(e.id(),"—"):"—",152,y+28,TEXT,false);
                text(g,label(e.about()[0]),152,y+44,MUTED,236);
            }
            bottom=r.bottom();
        }
        return bottom;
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
            Items.Item item=items.get(i);
            g.fill(b.left(),b.top(),b.right(),b.bottom(),0xff2a3a4a);
            if (item.kind()==Items.Kind.FRAME) {
                Looks.avatar(g,app.textures,app.image(c,"av"),c.face(),b.left()+7,b.top()+7,18);
                Looks.frame(g,item.index(),b.left()+7,b.top()+7,18);
            } else Looks.background(g,app.textures,item.index(),"",b.left()+2,b.top()+2,b.width()-4,b.height()-4);
            if (i==selected) outline(g,b.left()-1,b.top()-1,b.right()+1,b.bottom()+1,LIGHT);
            else if (b.contains(mx,my)) outline(g,b.left(),b.top(),b.right(),b.bottom(),MUTED);
            gridBottom=b.bottom();
        }
        // Details pane of the selected item.
        Items.Item item=items.get(selected);
        g.fill(224,108,390,200,0xff1b2838);
        outline(g,224,108,390,200,0xff3d6c8d);
        if (item.kind()==Items.Kind.FRAME) {
            Looks.avatar(g,app.textures,app.image(c,"av"),c.face(),288,114,36);
            Looks.frame(g,item.index(),288,114,36);
        } else Looks.background(g,app.textures,item.index(),"",230,112,154,40);
        text(g,label(item.key()),230,156,WHITE,156);
        text(g,label(item.kind()==Items.Kind.FRAME?"kindFrame":"kindBackground")+" · Steamine",230,166,MUTED,156);
        boolean equipped=item.kind()==Items.Kind.FRAME?c.frame()==item.index():c.bg()==item.index();
        if (equipped) text(g,"✔ "+label("equipped"),230,188,GREEN,156);
        else if (own) blueButton(g,EQUIP,label("equip"),EQUIP.contains(mx,my));
        return Math.max(gridBottom,200);
    }
}
