package pixelpc.client.apps.files;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import pixelpc.Drive;

/** Only the currently mounted volume is searched. Walking from root excludes detached trash subtrees. */
final class FileSearch {
    private static final int PAGE=4, BLUE=0xff375fb3, TILE=0xff253958, WHITE=0xfff3f7ff, LIGHT=0xffb8d2ed;
    private static final String[] MODES={"findBoth","findName","findText"};
    private static final String[] SORT={"A → Z","Z → A","findSize"};
    record Hit(Drive.Entry item,String path,String excerpt) {}
    final List<Hit> hits=new ArrayList<>();
    private final App app;
    private Drive drive;
    String query="";
    boolean open,replace;
    int mode,sort,index,offset;

    FileSearch(App app) { this.app=app; }
    void open(Drive volume) {
        drive=volume;
        open=true;
        filter("");
    }
    void close() {
        open=replace=false;
        drive=null;
        hits.clear();
        query="";
        mode=sort=index=offset=0;
    }
    private static int find(String text,String term) {
        for (int i=0;i<=text.length()-term.length();i++)
            if (text.regionMatches(true,i,term,0,term.length())) return i;
        return -1;
    }
    private void walk(int dir,String path) {
        for (Drive.Entry entry:drive.list(dir)) {
            boolean name=mode!=2 && find(entry.name(),query)>=0;
            int pos=mode==1 || entry.folder()?-1:find(entry.body(),query);
            if (name || pos>=0) {
                String excerpt="";
                if (pos>=0 && !query.isEmpty()) {
                    int start=Math.max(0,pos-6);
                    if (start>0 && Character.isLowSurrogate(entry.body().charAt(start))) start--;
                    excerpt=(start>0?"…":"")+entry.body().substring(start).replace('\n',' ');
                }
                hits.add(new Hit(entry,path,excerpt));
            }
            if (entry.folder()) walk(entry.id(),path+entry.name()+"/");
        }
    }
    void filter(String value) {
        query=value;
        replace=false;
        hits.clear();
        walk(0,"/");
        Comparator<Hit> byName=Comparator.comparing(h->h.item.name(),String.CASE_INSENSITIVE_ORDER);
        Comparator<Hit> order=switch (sort) {
            case 1 -> byName.reversed();
            case 2 -> Comparator.<Hit>comparingInt(h->h.item.body().length()).reversed().thenComparing(byName);
            default -> byName;
        };
        hits.sort(order.thenComparing(Hit::path,String.CASE_INSENSITIVE_ORDER));
        index=offset=0;
    }
    void refresh() {
        if (!open) return;
        int selected=hits.isEmpty()?-1:hits.get(index).item.id();
        filter(query);
        for (int i=0;i<hits.size();i++) if (hits.get(i).item.id()==selected) { move(i); break; }
    }
    void move(int delta) {
        if (hits.isEmpty()) return;
        index=Math.clamp(index+delta,0,hits.size()-1);
        offset=Math.clamp(offset,Math.max(0,index-PAGE+1),index);
    }
    void scroll(double delta) {
        offset=Math.clamp(offset-(int)Math.signum(delta),0,Math.max(0,hits.size()-PAGE));
        index=Math.clamp(index,offset,offset+PAGE-1);
    }
    void choose(boolean locate) {
        if (hits.isEmpty()) return;
        Drive.Entry item=hits.get(index).item;
        if (!item.equals(drive.get(item.id())) || drive.trashed(item.id())) { refresh(); return; }
        app.openResult(item,locate);
    }
    void click(int x,int y) {
        if (y>=26 && y<44) {
            if (x>=350 && x<410) close();
            else if (x>=320 && x<346) filter("");
            else if (x>=70 && x<320) replace=true;
        } else if (y>=48 && y<66) {
            if (x>=70 && x<307) mode=(x-70)/79;
            else if (x>=310 && x<410) sort=(sort+1)%SORT.length;
            else return;
            filter(query);
        } else if (y>=71 && y<187 && x>=70 && x<410) {
            int i=offset+(y-71)/29;
            if (i>=hits.size()) return;
            index=i;
            choose(x>=374);
        } else if (y>=191 && y<210 && x>=352 && x<410) scroll(x<381?1:-1);
    }
    void draw(GuiGraphicsExtractor g,int mx,int my,String disk) {
        g.fill(64,21,416,214,0xff111b30);
        g.fill(70,26,319,44,replace?BLUE:0xff203453);
        g.fill(70,43,319,44,0xff61e0ca);
        app.label(g,query.isEmpty()?app.tr("findHint"):query+"_",75,31,239,query.isEmpty()?LIGHT:WHITE);
        app.button(g,320,26,26,"×",TILE,mx,my);
        app.button(g,350,26,60,app.tr("shareBack"),TILE,mx,my);
        for (int i=0;i<MODES.length;i++) app.button(g,70+i*79,48,76,app.tr(MODES[i]),mode==i?BLUE:TILE,mx,my);
        app.button(g,310,48,100,sort==2?app.tr(SORT[sort]):SORT[sort],0xff15625f,mx,my);
        if (hits.isEmpty()) app.label(g,app.tr("noResults"),86,108,303,LIGHT);
        for (int i=offset;i<Math.min(offset+PAGE,hits.size());i++) {
            var hit=hits.get(i);
            var item=hit.item;
            int y=71+29*(i-offset);
            boolean hot=mx>=70 && mx<410 && my>=y && my<y+28;
            g.fill(70,y,410,y+27,i==index?BLUE:hot?0xff334d76:TILE);
            g.fill(70,y,73,y+27,item.folder()?0xffffc157:0xff61e0ca);
            app.label(g,item.name(),79,y+4,244,WHITE);
            app.label(g,item.folder()?"/":String.valueOf(item.body().length()),332,y+4,38,LIGHT);
            String detail=hit.excerpt.isEmpty() || hot?hit.path:hit.excerpt;
            app.label(g,detail,79,y+15,287,LIGHT);
            app.button(g,374,y+4,31," ↗",0xff18304c,mx,my);
        }
        String count=hits.isEmpty()?"0":(index+1)+" / "+hits.size();
        app.label(g,count+"  ·  "+disk+"  ·  "+app.tr("findLocate"),73,196,274,LIGHT);
        app.button(g,352,191,27,"▲",TILE,mx,my);
        app.button(g,382,191,27,"▼",TILE,mx,my);
    }
}
