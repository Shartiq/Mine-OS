package pixelpc.client;

import java.time.*;
import java.time.format.*;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;

final class DesktopTools {
    private static final int WHITE=0xfff4f7ff, SOFT=0xffb5c7df, BLUE=0xff405db2, MINT=0xff78ffd1;
    private final Apps apps;
    private final Font font;
    private final QuickSearch search=new QuickSearch();
    private boolean searching;
    private pixelpc.Drive scope;
    private YearMonth month;
    final DesktopTray tray;
    DesktopTools(Apps apps,Font font,DesktopPreferences prefs,boolean guest,Runnable settings) {
        this.apps=apps;
        this.font=font;
        tray=new DesktopTray(apps,font,prefs,guest,settings);
    }
    void toggleTray(int panel) {
        apps.cancelDrag();
        searching=false;
        month=null;
        tray.toggle(panel);
    }
    boolean active() { return tray.active() || searching || month!=null; }
    void close() { tray.close(); searching=false; month=null; }
    private static String tr(String key) { return Component.translatable("gui.pixelpc.fs."+key).getString(); }
    void toggleSearch() {
        tray.close();
        apps.cancelDrag();
        month=null;
        searching=!searching;
        if (searching) {
            scope=apps.currentVolume();
            search.filter("");
            apps.index(search,scope);
        }
    }
    void calendar() { tray.close(); apps.cancelDrag(); searching=false; month=YearMonth.now(); }
    void sharedChanged(String action) {
        if (!searching) return;
        if (action.equals("removed") && scope.medium()!=null) scope=apps.currentVolume();
        else if (action.equals("cchange") && scope.plan()==null || action.equals("mchange") && scope.medium()==null || action.equals("change") && !scope.shared()) return;
        apps.index(search,scope);
    }
    private void changeDrive() {
        if (apps.hasPersonal()) {
            scope=apps.nextVolume(scope);
            apps.index(search,scope);
        }
    }
    private void choose(int i) {
        if (i<0 || i>=search.results.size()) return;
        var item=search.results.get(i);
        close();
        apps.openResult(item,scope);
    }
    void type(String input) { if (searching) search.type(input); }
    void scroll(double delta) {
        if (tray.active()) { tray.scroll(delta); return; }
        int step=-(int)Math.signum(delta);
        if (searching) search.move(step);
        else if (month!=null) month=month.plusMonths(step);
    }
    void key(KeyEvent e) {
        int k=e.key();
        if (k==256) { close(); return; }
        if (tray.active()) return;
        if (!searching) {
            if (k==263 || k==262) month=month.plusMonths(k==263?-1:1);
            if (k==268) month=YearMonth.now();
            return;
        }
        switch (k) {
            case 258 -> changeDrive();
            case 259 -> search.backspace();
            case 265,264 -> search.move(k==265?-1:1);
            case 257,335 -> choose(search.selected);
            default -> { if (e.isPaste()) search.type(Minecraft.getInstance().keyboardHandler.getClipboard()); }
        }
    }
    void click(double x,double y) {
        if (tray.active()) { tray.click(x,y); return; }
        if (searching) {
            if (x<64 || x>=360 || y<16 || y>=205) { close(); return; }
            if (x>=270 && y>=23 && y<45) changeDrive();
            else if (x>=71 && x<353 && y>=51 && y<183) choose(search.first+(int)((y-51)/22));
        } else if (month!=null) {
            if (x<242 || x>=420 || y<56 || y>=217) close();
            else if (y<81) {
                if (x<265 || x>=397) month=month.plusMonths(x<265?-1:1);
                else month=YearMonth.now();
            }
        }
    }
    void draw(GuiGraphicsExtractor g,int x,int y) {
        if (!active() || tray.active()) return;
        g.nextStratum();
        if (searching) drawSearch(g,x,y); else drawCalendar(g,x,y);
    }
    private void center(GuiGraphicsExtractor g,String text,int x,int y,int color) {
        g.text(font,text,x-font.width(text)/2,y,color,false);
    }
    private void drawSearch(GuiGraphicsExtractor g,int x,int y) {
        g.fill(0,0,424,220,0x80081121);
        g.fill(64,16,360,205,0xff131e36);
        g.fill(64,16,360,18,0xff77b9ff);
        g.fill(71,23,265,45,0xff283958);
        String query=search.query.isEmpty()?tr("searchHint"):search.query+"_";
        g.text(font,font.plainSubstrByWidth(query,181,true),78,30,search.query.isEmpty()?SOFT:WHITE,false);
        boolean hover=apps.hasPersonal() && x>=270 && x<353 && y>=23 && y<45;
        g.fill(270,23,353,45,hover?BLUE:0xff31466e);
        center(g,apps.searchScope(scope),311,30,MINT);
        for (int row=0;row<QuickSearch.ROWS;row++) {
            int i=search.first+row,top=51+row*22;
            if (i>=search.results.size()) break;
            var item=search.results.get(i);
            boolean over=x>=71 && x<353 && y>=top && y<top+22;
            g.fill(71,top,353,top+21,over?0xff4868aa:i==search.selected?BLUE:0xff1d2c46);
            if (item.app()!=null) apps.icon(g,item.app(),85,top+3,.68f);
            else {
                boolean folder=item.entry().folder();
                g.fill(79,top+5,folder?93:90,top+16,folder?0xffffc657:0xffdaeaff);
                if (folder) g.fill(79,top+3,85,top+6,0xffeca23f);
                else for (int j=7;j<15;j+=3) g.fill(81,top+j,88,top+j+1,0xff5976a6);
            }
            g.text(font,font.plainSubstrByWidth(item.name(),147),101,top+7,WHITE,false);
            String path=item.app()!=null?tr("application"):font.plainSubstrByWidth(item.path(),92,true);
            g.text(font,path,347-font.width(path),top+7,SOFT,false);
        }
        if (search.results.isEmpty()) center(g,tr("noResults"),212,106,SOFT);
        g.text(font,apps.hasPersonal()?tr("searchHelp"):"Enter   /   Esc",73,189,SOFT,false);
        String count=(search.results.isEmpty()?0:search.selected+1)+"/"+search.results.size();
        g.text(font,count,350-font.width(count),189,MINT,false);
    }
    private void drawCalendar(GuiGraphicsExtractor g,int mx,int my) {
        var locale=Locale.forLanguageTag(Minecraft.getInstance().getLanguageManager().getSelected().replace('_','-'));
        var today=LocalDate.now();
        g.fill(242,56,420,217,0xff14213b);
        g.fill(242,56,420,81,0xff2a4066);
        if (my>=56 && my<81 && mx>=242 && mx<420) {
            int left=mx<265?242:mx>=397?397:265;
            g.fill(left,56,left==265?397:left+23,81,BLUE);
        }
        center(g,"<",254,65,WHITE);
        center(g,month.format(DateTimeFormatter.ofPattern("LLLL yyyy",locale)),331,65,WHITE);
        center(g,">",408,65,WHITE);
        for (int i=0;i<7;i++) center(g,DayOfWeek.of(i+1).getDisplayName(TextStyle.SHORT_STANDALONE,locale),259+i*24,87,i<5?SOFT:MINT);
        int offset=month.atDay(1).getDayOfWeek().getValue()-1;
        for (int day=1;day<=month.lengthOfMonth();day++) {
            int index=offset+day-1,x=259+index%7*24,y=103+index/7*18;
            boolean current=today.equals(month.atDay(day));
            if (current) g.fill(x-10,y-4,x+10,y+12,BLUE);
            center(g,Integer.toString(day),x,y,current || index%7<5?WHITE:MINT);
        }
    }
}
