package pixelpc.client;

import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import pixelpc.Control;
import pixelpc.client.apps.minetify.Minetify;

final class Apps {
    private static final int WHITE=0xffffffff, FIRST=9, ROW=32;
    private final DesktopPreferences prefs;
    private final Font font;
    private final boolean guest;
    private final AppSession session;
    private final AppTabs<DesktopApp> tabs;
    private final List<DesktopApp> catalog;

    Apps(Minecraft mc, BlockPos pos, UUID device, UUID account, DesktopPreferences prefs,boolean guest) {
        this.guest=guest;
        this.prefs=prefs;
        font=mc.font;
        var context=new DesktopApp.Context(mc,pos,device,account);
        catalog=guest?List.of(new pixelpc.client.apps.files.App(context),new pixelpc.client.apps.notes.App(context,true),
            new pixelpc.client.apps.calculator.App(context)):AppCatalog.create(context);
        session=new AppSession(catalog,view->{
            if (ClientPlayNetworking.canSend(Control.TYPE))
                ClientPlayNetworking.send(new Control("view",Integer.toString(view),""));
        });
        tabs=session.tabs;
        var notes=find(pixelpc.client.apps.notes.App.class);
        find(pixelpc.client.apps.files.App.class).bind(notes.drive(),()->{
            notes.documentChanged();
            session.open(notes);
        });
    }

    void tick() { session.tick(); }
    void receive(CustomPacketPayload packet) {
        for (DesktopApp app:catalog) app.receive(packet);
    }
    void removed() {
        session.dispose();
    }
    private <T extends DesktopApp> T find(Class<T> type) {
        return catalog.stream().filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
    }
    void openFiles() { session.open(find(pixelpc.client.apps.files.App.class)); }
    void showDesktop() { session.open(null); }
    void launch(int row) { session.launch(row); }

    private void icon(GuiGraphicsExtractor g,DesktopApp app,float center,float top,float scale) {
        g.pose().pushMatrix();
        g.pose().translate(center,top).scale(scale,scale).translate(-11,0);
        g.fill(2,2,23,23,0x66000000);
        app.icon(g);
        g.pose().popMatrix();
    }

    private void arrow(GuiGraphicsExtractor g,int x,int y,int mx,int my,String symbol) {
        boolean hover=mx>=x && mx<x+16 && my>=y && my<y+16;
        g.fill(x,y,x+16,y+16,hover?0xff5964db:0xdd293150);
        g.text(font,symbol,x+5,y+4,WHITE,false);
    }

    private void strip(GuiGraphicsExtractor g,int mx,int my) {
        if (tabs.overflow()) {
            arrow(g,61,222,mx,my,"<");
            arrow(g,227,222,mx,my,">");
        }
        for (int i=tabs.first();i<tabs.end();i++) {
            DesktopApp app=tabs.at(i);
            int x=tabs.left(i);
            boolean active=tabs.selected==app;
            boolean hover=mx>=x && mx<x+AppTabs.SLOT && my>=220 && my<240;
            if (active || hover) g.fill(x,221,x+28,240,hover?0xff47578b:0xff394670);
            icon(g,app,x+14,222,.65f);
            g.fill(x+(active?4:10),237,x+(active?24:18),239,active?0xff83cbff:0xff818fb8);
            if (hover) {
                String title=font.plainSubstrByWidth(app.windowTitle(),190);
                int w=font.width(title)+12, left=Math.max(2,x+14-w/2);
                g.fill(left,200,left+w,217,0xff12182d);
                g.text(font,title,left+6,205,WHITE,false);
            }
        }
        if (!guest) Minetify.INSTANCE.taskbar(g);
    }

    boolean tabClick(double x,double y,boolean middle) {
        if (y<220 || y>=240) return false;
        int index=tabs.hit(x);
        if (index>=0) {
            DesktopApp app=tabs.at(index);
            if (middle) session.close(app);
            else session.open(tabs.selected==app?null:app);
        } else if (!middle && tabs.overflow() && x>=61 && x<243) {
            session.open(tabs.cycle(x<77?-1:1));
        } else if (!guest && !middle && x>=247 && x<374) Minetify.INSTANCE.taskbarClick();
        return true;
    }

    void launcher(GuiGraphicsExtractor g,int mx,int my) {
        if (session.pages()>1) {
            arrow(g,75,54,mx,my,"<");
            arrow(g,123,54,mx,my,">");
            String count=session.pageLabel();
            g.text(font,count,107-font.width(count)/2,58,WHITE,false);
        }
        for (int i=0;i<session.rows();i++) {
            DesktopApp app=session.at(i);
            int y=72+i*14;
            if (mx>=2 && mx<140 && my>=y && my<y+14) g.fill(2,y,140,y+14,0xff293150);
            icon(g,app,15,y+1,.52f);
            g.text(font,font.plainSubstrByWidth(app.title(),107),30,y+3,WHITE,false);
        }
    }

    boolean menuPageClick(double x,double y) {
        if (session.pages()==1 || y<54 || y>=70) return false;
        if (x>=75 && x<91) session.turn(-1);
        else if (x>=123 && x<139) session.turn(1);
        else return false;
        return true;
    }

    boolean pageScroll(double delta) {
        if (delta==0 || session.pages()==1) return false;
        session.turn(delta>0?-1:1);
        return true;
    }

    private boolean shortcuts() {
        return prefs.shortcuts && (tabs.selected==null || tabs.selected.window()!=DesktopApp.Window.FULL);
    }

    private void shortcuts(GuiGraphicsExtractor g,int mx,int my) {
        for (int i=0;i<session.rows();i++) {
            DesktopApp app=session.at(i);
            int y=FIRST+i*ROW;
            if (mx>=3 && mx<60 && my>=y && my<y+ROW)
                g.fill(3,y,60,y+ROW-1,0x663d64b4);
            icon(g,app,31,y+1,.69f);
            String label=font.plainSubstrByWidth(app.title(),66);
            g.pose().pushMatrix();
            g.pose().translate(31,y+19).scale(.84f,.84f);
            g.text(font,label,-font.width(label)/2,0,WHITE);
            g.pose().popMatrix();
        }
        if (session.pages()>1) {
            arrow(g,2,202,mx,my,"<");
            arrow(g,44,202,mx,my,">");
            String count=session.pageLabel();
            g.text(font,count,31-font.width(count)/2,206,WHITE);
        }
    }

    void render(GuiGraphicsExtractor g,int mx,int my) {
        if (shortcuts()) shortcuts(g,mx,my);
        if (tabs.selected!=null) window(g,tabs.selected,mx,my);
        strip(g,mx,my);
    }

    private void window(GuiGraphicsExtractor g,DesktopApp app,int mx,int my) {
        int l=app.window().left,r=app.window().right;
        g.fill(l+2,7,r+2,218,0x44030a19);
        g.fill(l,4,r,216,0xff121624);
        icon(g,app,l+12,7,.52f);
        g.text(font,font.plainSubstrByWidth(app.windowTitle(),r-l-68),l+24,9,WHITE,false);
        if (my>=4 && my<21 && mx>=r-40 && mx<r)
            g.fill(mx<r-20?r-40:r-20,4,mx<r-20?r-20:r,21,mx<r-20?0xff384466:0xffbd405a);
        g.fill(r-34,14,r-26,15,0xffbac3dd);
        g.text(font,"x",r-13,8,WHITE,false);
        g.fill(l+2,21,r-2,214,app.background());
        g.pose().pushMatrix();
        app.render(g,mx,my);
        g.pose().popMatrix();
    }

    void click(double x,double y) {
        if (tabClick(x,y,false)) return;
        if (shortcuts() && x>=2 && x<60) {
            if (y>=FIRST && y<FIRST+session.rows()*ROW) launch((int)(y-FIRST)/ROW);
            else if (session.pages()>1 && y>=202 && y<218) {
                if (x<18) session.turn(-1);
                else if (x>=44) session.turn(1);
            }
            return;
        }
        var app=tabs.selected;
        if (app==null || x<app.window().left || x>=app.window().right) return;
        int right=app.window().right;
        if (y>=4 && y<21 && x>=right-40) {
            if (x>=right-20) session.close(app);
            else showDesktop();
        } else if (y>=21 && y<216) app.click(x,y);
    }

    boolean scroll(double x,double y,double delta) {
        if (tabs.hit(x)>=0 && y>=220 && y<240 && delta!=0) {
            session.open(tabs.cycle(delta>0?-1:1));
            return true;
        }
        if (shortcuts() && x>=0 && x<60 && y>=0 && y<220 && pageScroll(delta)) return true;
        return tabs.selected!=null && tabs.selected.scroll(x,y,delta);
    }

    boolean press(double x,double y,int button) {
        return tabs.selected!=null && tabs.selected.press(x,y,button);
    }
    void move(double x,double y) { if (tabs.selected!=null) tabs.selected.move(x,y); }
    void release(double x,double y,int button) {
        if (tabs.selected!=null) tabs.selected.release(x,y,button);
    }
    boolean type(String input) { return tabs.selected!=null && tabs.selected.type(input); }
    boolean keyUp(KeyEvent e) { return tabs.selected!=null && tabs.selected.keyUp(e); }

    boolean key(KeyEvent e) {
        if ((e.modifiers()&2)!=0) {
            if (e.key()==258 && tabs.size()>0) { session.open(tabs.cycle((e.modifiers()&1)==0?1:-1)); return true; }
            if (e.key()==87 && tabs.selected!=null) { session.close(tabs.selected); return true; }
            if (e.key()==84) { showDesktop(); return true; }
        }
        if (tabs.selected==null) return false;
        if (tabs.selected.key(e)) return true;
        if (e.key()==256) { showDesktop(); return true; }
        return false;
    }
}
