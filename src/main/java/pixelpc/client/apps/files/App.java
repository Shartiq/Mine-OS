package pixelpc.client.apps.files;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.Component;
import pixelpc.client.TextApp;
import pixelpc.Drive;
import pixelpc.CloudPlan;
import java.util.function.Consumer;

public final class App extends TextApp {
    private static final int WHITE=0xfff3f6ff, MUTED=0xffacbdd6, BLUE=0xff405fbb, ROWS=7;
    private Drive drive;
    final FileSearch search=new FileSearch(this);
    void openResult(Drive.Entry item,boolean locate) {
        visit(item.parent());
        selected=item.id();
        reveal();
        if (!locate) launch();
    }
    final Sharing shares=new Sharing(this);
    private java.util.UUID shareToken;
    public void sharing(java.util.UUID token,Consumer<String> send) {
        shareToken=token;
        shares.send=send;
    }
    public void receive(net.minecraft.network.protocol.common.custom.CustomPacketPayload packet) {
        if (shareToken!=null && packet instanceof pixelpc.Control cmd && cmd.action().equals("mineDisk")
                && shareToken.toString().equals(cmd.target())) shares.receive(cmd.value());
    }
    private boolean canShare() { return shareToken!=null && drive.plan()!=null && !bin() && error.isEmpty() && cut==0 && copying==0 && !drive.failed(); }
    String saveCopy(Drive.Entry entry) {
        if (!canShare() || drive.readOnly()) return "readonly";
        String result=drive.copy(dir,entry);
        if (result.isEmpty()) {
            selected=drive.list(dir).stream().mapToInt(Drive.Entry::id).max().orElse(0);
            reveal();
        }
        return result;
    }
    private Runnable editor,toggle;
    private Drive next;
    private Consumer<CloudPlan> checkout;
    private CloudPlan offer;
    private boolean plans;
    private pixelpc.client.apps.mine.App mine;
    private Drive.Entry restore;
    public void backups(pixelpc.client.apps.mine.App mine) { this.mine=mine; }
    private void backup() {
        try {
            String name="Mine-"+System.currentTimeMillis()+".txt";
            error=drive.copy(dir,new Drive.Entry(0,0,name,false,mine.exportSave()));
            if (error.isEmpty()) {
                selected=drive.list(dir).stream().filter(e->e.name().equals(name)).findFirst().orElseThrow().id();
                reveal();
            }
        } catch (java.io.IOException bad) { error="error"; }
    }
    public void cloudCheckout(Consumer<CloudPlan> checkout) { this.checkout=checkout; }
    public void switcher(Consumer<Drive> select,Drive target) {
        next=target;
        toggle=()->select.accept(target);
    }
    private Drive.Entry clipboard;
    private pixelpc.PcSpecs specs;
    private int copying,copyTotal;
    private Runnable gallery;
    public void gallery(Runnable show) { gallery=show; }
    public boolean copying() { return copying>0; }
    public void hardware(pixelpc.PcSpecs specs) { this.specs=specs; }
    public void tick(boolean visible) {
        shares.tick();
        if (copying>0 && --copying==0) completeCopy();
    }
    private java.util.function.Consumer<String> notice;
    public void onNotice(java.util.function.Consumer<String> send) { notice=send; }
    private void completeCopy() {
        error=drive.copy(dir,clipboard);
        if (notice!=null) notice.accept(tr(error.isEmpty()?"copyDone":error)+" · "+clipboard.name());
        if (error.isEmpty()) {
            selected=drive.list(dir).stream().mapToInt(Drive.Entry::id).max().orElse(0);
            clipboard=null;
            reveal();
        }
    }
    public void volume(Drive disk,Runnable toggle,Drive next) {
        this.next=next;
        this.toggle=toggle;
        this.drive=disk;
        cut=0;
        visit(0);
    }
    public void sharedChanged() {
        search.refresh();
        if (cut!=0 && (drive.get(cut)==null || drive.trashed(cut))) cut=0;
        if (dir>0 && (drive.get(dir)==null || drive.trashed(dir))) visit(0);
        var rows=drive.list(dir);
        if (rows.stream().noneMatch(e->e.id()==selected)) selected=0;
        offset=Math.min(offset,Math.max(0,rows.size()-ROWS));
    }
    public boolean diskReady() {
        return copying==0 && cut==0 && dialog.isEmpty() && !plans && !search.open && !shares.open;
    }
    public void openDisk() {
        if (!diskReady()) return;
        visit(0);
        if (canShare()) shares.open(drive,null);
    }
    public boolean hasPaste(Drive target) { return clipboard!=null || target==drive && cut!=0; }
    public String[] context(double x,double y) {
        if (plans || shares.open || search.open || !dialog.isEmpty() || copying>0 ||
                x<162 || x>=409 || y<50 || y>=190) return new String[0];
        var list=drive.list(dir);
        int index=offset+(int)(y-50)/20;
        selected=index<list.size()?list.get(index).id():0;
        var e=drive.get(selected);
        var items=new java.util.ArrayList<String>();
        if (bin()) {
            if (!drive.readOnly()) {
                if (e!=null) items.addAll(java.util.List.of("restore","delete"));
                if (!list.isEmpty()) items.add("clear");
            }
        } else if (e!=null) {
            items.add("open");
            if (!e.folder()) {
                items.add("copy");
                if (canShare()) items.add("share");
            }
            if (!drive.readOnly()) items.addAll(java.util.List.of("cut","rename","delete"));
        } else {
            if (!drive.readOnly()) {
                items.add("file");
                items.add("folder");
                if (hasPaste(drive)) items.add("paste");
            }
            items.add("search");
            items.add("bin");
        }
        return items.toArray(String[]::new);
    }
    public void invokeContext(String key) {
        if (key.equals("search")) search.open(drive);
        else if (key.equals("share")) {
            if (canShare()) shares.open(drive,drive.get(selected));
        } else action(key);
    }
    public void desktopAction(int id,String key) {
        visit(0);
        selected=id;
        if (id!=0) reveal();
        action(key);
    }
    private boolean bin() { return dir==Drive.BIN; }
    private boolean confirm() { return dialog.equals("delete") || dialog.equals("clear"); }
    private void up() { visit(bin()?0:drive.get(dir).parent()); }
    public void folder(int id) { visit(id); }
    public void create(boolean folder) { visit(0); action(folder?"folder":"file"); }
    private int dir,selected,cut,offset;
    private String dialog="",input="",error="";
    private boolean replace;
    public App(Context c) { super(c); }
    public void bind(Drive drive,Runnable editor) { this.drive=drive; this.editor=editor; }
    String tr(String key) { return Component.translatable("gui.pixelpc.fs."+key).getString(); }
    public String title() { return tr("title"); }
    public int order() { return 15; }
    public int background() { return 0xff111b30; }
    public void open() { drive.load(); }
    public void focus(boolean visible) { if (visible) { drive.load(); search.refresh(); } }
    public void close() { reset(); cut=0; }
    protected String text() { return search.open?search.query:shares.open?shares.recipient:input; }
    protected int limit() { return 32; }
    protected void update(String value) { if (search.open) { search.filter(value); return; } if (shares.open) { shares.edit(value); return; } input=value; error=""; }
    public boolean type(String s) {
        if (search.open) {
            if (search.replace) search.filter("");
            return super.type(s);
        }
        if (shares.open) return shares.editable() && super.type(s);
        if (plans || dialog.isEmpty() || confirm()) return false;
        if (replace) { input=""; replace=false; }
        return super.type(s);
    }
    private void reset() { search.close(); shares.close(); copying=0; plans=false; offer=null; restore=null; dialog=input=error=""; replace=false; }
    private void visit(int folder) { dir=folder; selected=offset=0; reset(); }
    private void launch() {
        var e=drive.get(selected);
        if (e==null) return;
        if (bin()) { action("restore"); return; }
        if (e.folder()) visit(selected);
        else { drive.select(selected); editor.run(); }
    }
    private void action(String key) {
        var e=drive.get(selected);
        reset();
        if (key.equals("bin")) { visit(Drive.BIN); return; }
        if (bin() && !key.equals("restore") && !key.equals("clear") && !key.equals("delete")) return;
        if (key.equals("copy")) {
            if (e!=null && !e.folder()) { clipboard=e; cut=0; }
            else error="selectFile";
            return;
        }
        if (drive.readOnly() && !key.equals("open")) { error="readonly"; return; }
        switch (key) {
            case "restore" -> {
                if (e==null || !bin()) return;
                error=drive.restore(selected);
                if (error.isEmpty()) {
                    int id=selected;
                    visit(drive.get(id).parent());
                    selected=id;
                    reveal();
                }
            }
            case "clear" -> {
                if (!bin() || drive.list(dir).isEmpty()) return;
                dialog="clear";
                input=Integer.toString(drive.list(dir).size());
            }
            case "file","folder" -> dialog=key;
            case "paste" -> {
                if (clipboard!=null) {
                    if (specs==null) completeCopy();
                    else copying=copyTotal=specs.copyTicks(clipboard.body().length());
                    return;
                }
                var item=drive.get(cut);
                if (item==null) return;
                error=drive.put(cut,dir,item.name(),item.folder());
                if (error.isEmpty()) { selected=cut; cut=0; reveal(); }
            }
            case "cut" -> { if (e!=null) { cut=selected; clipboard=null; } }
            case "open" -> launch();
            case "rename","delete" -> {
                if (e==null) return;
                dialog=key;
                input=e.name();
                if (!e.folder() && key.equals("rename")) input=input.substring(0,input.length()-4);
                replace=true;
            }
        }
    }
    private void reveal() {
        var list=drive.list(dir);
        int index=list.indexOf(drive.get(selected));
        offset=Math.clamp(index-ROWS+1,0,Math.max(0,list.size()-ROWS));
    }
    protected void enter() {
        if (dialog.isEmpty()) { launch(); return; }
        boolean rename=dialog.equals("rename"), delete=confirm();
        boolean folder=rename?drive.get(selected).folder():dialog.equals("folder");
        if (dialog.equals("clear")) error=drive.emptyBin();
        else if (delete) error=bin()?drive.purge(selected):drive.trash(selected);
        else error=drive.put(rename?selected:0,dir,input,folder);
        if (!error.isEmpty()) return;
        if (delete) {
            cut=0;
            selected=0;
        } else if (!rename) {
            selected=drive.list(dir).stream().mapToInt(Drive.Entry::id).max().orElse(0);
        }
        reset();
        reveal();
    }
    public boolean key(KeyEvent e) {
        int k=e.key();
        boolean ctrl=(e.modifiers()&2)!=0;
        if (search.open) {
            if (k==256) search.close();
            else if (k==257 || k==335) search.choose(ctrl);
            else if (k==264 || k==265) search.move(k==264?1:-1);
            else if (k==266 || k==267) search.move(k==266?-4:4);
            else if (ctrl && (k==65 || k==70)) search.replace=true;
            else if (k==259 && search.replace) search.filter("");
            else super.key(e);
            return true;
        }
        if (shares.open) {
            if (k==256) shares.close();
            else if (k==257 || k==335) shares.submit();
            else if (shares.editable()) super.key(e);
            else if (k==264 || k==265) shares.scroll(k==264?-1:1);
            return true;
        }
        if (copying>0 || plans) {
            if (k==256) reset();
            return true;
        }
        if (ctrl && k==70 && dialog.isEmpty()) { search.open(drive); return true; }
        if (k==256) {
            if (!dialog.isEmpty()) reset();
            else if (cut!=0) cut=0;
            else if (clipboard!=null) clipboard=null;
            else return false;
            return true;
        }
        if (k==257 || k==335) { enter(); return true; }
        if (!dialog.isEmpty()) {
            if (confirm()) return true;
            if (k==259 && replace) { input=""; replace=false; return true; }
            if (k==259) replace=false;
            if ((e.modifiers()&2)!=0 && k==65) { replace=true; return true; }
            return super.key(e);
        }
        if ((e.modifiers()&2)!=0) {
            if (k==67) action("copy");
            else if (k==88) action("cut");
            else if (k==86) action("paste");
            else if (k==78) action((e.modifiers()&1)!=0?"folder":"file");
            else return false;
        } else if (k==259 && dir!=0) up();
        else if (k==291) action("rename");
        else if (k==261) action("delete");
        else if (k==264 || k==265) {
            var list=drive.list(dir);
            if (!list.isEmpty()) {
                int i=list.indexOf(drive.get(selected));
                selected=list.get(Math.clamp(i+(k==264?1:-1),0,list.size()-1)).id();
                if (i<0 || list.indexOf(drive.get(selected))<offset) offset=Math.max(0,i-1);
                else if (i+1>=offset+ROWS) reveal();
            }
        } else return false;
        return true;
    }
    public boolean scroll(double x,double y,double delta) {
        if (search.open) { search.scroll(delta); return true; }
        if (shares.open) { shares.scroll(delta); return true; }
        if (!plans && dialog.isEmpty()) offset=Math.clamp(offset-(int)Math.signum(delta)*2,0,Math.max(0,drive.list(dir).size()-ROWS));
        return true;
    }
    private static final String[] BUTTONS={"file","folder","open","rename","cut","paste","delete"};
    private static final String[] BIN_BUTTONS={"restore","delete","clear"};
    public void click(double x,double y) {
        if (search.open) { search.click((int)x,(int)y); return; }
        if (shares.open) { shares.click((int)x,(int)y); return; }
        if (copying>0) return;
        if (canShare() && !plans && dialog.isEmpty() && x>=249 && x<325 && y>=194 && y<212) {
            shares.open(drive,drive.get(selected));
            return;
        }
        if (plans) {
            if (restore!=null) {
                var source=restore;
                reset();
                if (x>=246 && x<347 && y>=132 && y<150) {
                    try { mine.importSave(source.body()); error="loadedMine"; }
                    catch (java.io.IOException bad) { error="badSave"; }
                }
            } else if (offer==null && mine!=null && !bin() && y>=159 && y<177 && x>=133 && x<347) {
                if (x<239) { reset(); backup(); }
                else if (drive.get(selected)!=null && !drive.get(selected).folder()) restore=drive.get(selected);
                else { reset(); error="selectSave"; }
            } else if (offer==null && x>=133 && x<347 && y>=85 && y<157) {
                var tier=CloudPlan.of(1+(int)(y-85)/24);
                if (tier.capacity>drive.capacity()) offer=tier;
            } else {
                var selectedPlan=offer;
                reset();
                if (selectedPlan!=null && selectedPlan.capacity>drive.capacity()
                    && x>=246 && x<347 && y>=132 && y<150) checkout.accept(selectedPlan);
            }
            return;
        }
        if (dialog.isEmpty() && drive.plan()!=null && checkout!=null && !drive.readOnly()
                && x>=329 && x<411 && y>=194 && y<212) {
            plans=true;
            return;
        }
        if (!dialog.isEmpty()) {
            if (y>=137 && y<155) {
                if (x>=253 && x<340) enter();
                if (x>=160 && x<247) reset();
            }
            return;
        }
        error="";
        if (y>=26 && y<44) {
            if (gallery!=null && x>=213 && x<238) { gallery.run(); return; }
            if (x>=240 && x<266) { search.open(drive); return; }
            if (x>=70 && x<153) visit(0);
            if (x>=333 && x<409) visit(Drive.BIN);
            if (x>=269 && x<329 && !bin()) action("copy");
            if (x>=162 && x<184 && dir!=0) up();
        } else if (toggle!=null && x>=68 && x<156 && y>=194 && y<213) {
            toggle.run();
        } else if (x>=70 && x<153 && y>=50 && y<190) {
            var actions=bin()?BIN_BUTTONS:BUTTONS;
            int i=(int)(y-50)/20;
            if (i<actions.length && (y-50)%20<18) action(actions[i]);
        } else if (x>=162 && x<409 && y>=50 && y<190) {
            var list=drive.list(dir);
            int index=offset+(int)(y-50)/20;
            if (index>=list.size()) { selected=0; return; }
            int id=list.get(index).id();
            if (selected==id) launch(); else selected=id;
        }
    }
    private void folder(GuiGraphicsExtractor g,int x,int y,int w,int h) {
        g.fill(x,y,x+w/2,y+5,0xfff5a630);
        g.fill(x,y+3,x+w,y+h,0xffe89130);
        g.fill(x+1,y+4,x+w-1,y+h-1,0xffffd66b);
    }
    public void icon(GuiGraphicsExtractor g) { folder(g,0,2,22,18); }
    void label(GuiGraphicsExtractor g,String s,int x,int y,int width,int color) {
        g.text(mc.font,mc.font.plainSubstrByWidth(s,width),x,y,color,false);
    }
    void button(GuiGraphicsExtractor g,int x,int y,int w,String s,int color,int mx,int my) {
        boolean over=mx>=x && mx<x+w && my>=y && my<y+18;
        g.fill(x,y,x+w,y+18,over?0xff506db2:color);
        label(g,s,x+5,y+5,w-9,WHITE);
    }
    private String diskLabel(Drive disk) {
        if (disk.plan()!=null) return "MineCloud";
        if (disk.medium()!=null) return disk.medium().label();
        return tr(disk.temporary()?"guest":disk.shared()?"shared":"private");
    }
    public void render(GuiGraphicsExtractor g,int mx,int my) {
        if (search.open) { search.draw(g,mx,my,diskLabel(drive)); return; }
        if (shares.open) { shares.draw(g,mx,my); return; }
        int px=dialog.isEmpty()?mx:-1;
        g.fill(64,21,158,193,0xff1a2842);
        button(g,70,26,83,diskLabel(drive),0xff34496c,px,my);
        button(g,162,26,22," ↑",0xff273957,px,my);
        button(g,333,26,76,tr("bin")+" "+drive.list(Drive.BIN).size(),bin()?BLUE:0xff334967,px,my);
        String path=bin()?tr("bin"):"";
        for (int id=dir;id>0;id=drive.get(id).parent()) path="/"+drive.get(id).name()+path;
        if (path.isEmpty()) path="/";
        int pathWidth=gallery==null?46:20;
        if (gallery!=null) {
            g.fill(213,26,238,44,px>=213 && px<238 && my>=26 && my<44?0xff5677aa:0xff314872);
            g.fill(218,29,233,41,0xffbde2ff);
            g.fill(228,31,231,34,0xffffaf39);
            for (int i=0;i<7;i++) g.fill(225-i,34+i,226+i,35+i,0xff207760);
        }
        g.fill(240,26,266,44,px>=240 && px<266 && my>=26 && my<44?0xff506db2:0xff273957);
        g.fill(247,30,255,38,WHITE);
        g.fill(248,31,254,37,0xff273957);
        for (int i=0;i<4;i++) g.fill(254+i,37+i,256+i,38+i,WHITE);
        while (mc.font.width(path)>pathWidth) path=path.substring(path.offsetByCodePoints(0,1));
        label(g,path,191,31,pathWidth,WHITE);
        if (!bin()) button(g,269,26,60,tr("copy"),0xff226b69,px,my);
        var actions=bin()?BIN_BUTTONS:BUTTONS;
        for (int i=0;i<actions.length;i++) {
            boolean enabled=bin()?i==2?!drive.list(dir).isEmpty():selected!=0:i<2 || (i==5?cut!=0 || clipboard!=null:selected!=0);
            if (drive.readOnly() && !actions[i].equals("open")) enabled=false;
            int y=50+i*20;
            if (enabled) button(g,70,y,83,tr(actions[i]),(i==6 || bin() && i>0)?0xff813852:i<2?BLUE:0xff2c405e,px,my);
            else label(g,tr(actions[i]),75,y+5,75,0xff8090aa);
        }
        var list=drive.list(dir);
        offset=Math.min(offset,Math.max(0,list.size()-ROWS));
        if (list.isEmpty()) label(g,tr("empty"),178,105,220,MUTED);
        for (int i=offset;i<Math.min(list.size(),offset+ROWS);i++) {
            var e=list.get(i);
            int y=50+20*(i-offset);
            boolean hover=px>=162 && px<409 && my>=y && my<y+20;
            g.fill(162,y,409,y+19,e.id()==selected?BLUE:hover?0xff31496c:0xff1c2b44);
            if (e.folder()) folder(g,167,y+3,14,12);
            else {
                g.fill(169,y+3,179,y+16,0xffdaebff);
                for (int j=6;j<14;j+=3) g.fill(171,y+j,177,y+j+1,0xff476ca0);
            }
            label(g,e.name(),187,y+6,178,e.id()==cut?0xffffd66b:WHITE);
            String stat=e.folder()?">":e.body().length()+"";
            label(g,stat,401-mc.font.width(stat),y+6,35,MUTED);
        }
        if (list.size()>ROWS) {
            int top=50+140*offset/list.size();
            g.fill(411,top,414,top+140*ROWS/list.size(),0xff79a9ff);
        }
        g.fill(64,193,416,214,0xff243650);
        String msg=cut!=0?tr("cut")+" · "+drive.get(cut).name():tr(drive.temporary()?"temporary":"hint");
        if (drive.capacity()>0 && cut==0) {
            int used=drive.used(),capacity=drive.capacity();
            msg=used+" / "+capacity+" GB"+(drive.pending()?" …":"");
            g.fill(162,190,409,193,0xff516486);
            g.fill(162,190,162+247*used/capacity,193,used==capacity?0xffff806c:0xff65e9c0);
        }
        if (bin() && drive.capacity()==0) msg=tr("binHint");
        if (drive.readOnly()) msg=tr("readonly");
        if (clipboard!=null && !bin() && drive.plan()==null) msg="Ctrl+V · "+clipboard.name();
        if (copying>0) {
            int percent=100-100*copying/copyTotal;
            msg=tr("copy")+"  "+percent+"%  ·  Esc";
            g.fill(162,190,409,193,0xff516486);
            g.fill(162,190,162+247*percent/100,193,0xff73e3ff);
        }
        if (drive.failed() && error.isEmpty()) msg=tr("error");
        boolean showShares=canShare();
        if (showShares) button(g,249,194,76,"MineDisk",0xff27669b,px,my);
        if (toggle!=null) button(g,69,194,86,diskLabel(next),0xff405fbb,px,my);
        label(g,error.isEmpty()?msg:tr(error),toggle==null?72:162,199,showShares?85:drive.plan()!=null?162:toggle==null?297:210,error.equals("loadedMine")?0xff88f1cb:drive.failed() || !error.isEmpty()?0xffffaaa3:MUTED);
        if (drive.plan()!=null && checkout!=null && !drive.readOnly())
            button(g,329,194,82,tr("plans"),0xff087968,px,my);
        else label(g,"Σ "+list.size(),376,199,38,WHITE);
        if (plans) {
            g.fill(64,21,416,214,0xaa081022);
            g.fill(121,44,359,204,0xff172c48);
            g.fill(121,44,359,46,0xff65e9c0);
            label(g,"MineCloud  /  "+drive.plan().label(),133,56,214,WHITE);
            label(g,tr(restore!=null?"mineBackup":"once"),133,71,214,MUTED);
            if (restore!=null) {
                label(g,restore.name(),133,91,214,WHITE);
                label(g,tr("replaceMine"),133,107,214,0xffffcc88);
                button(g,133,132,101,tr("cancel"),0xff374d70,mx,my);
                button(g,246,132,101,tr("loadMine"),0xff964660,mx,my);
            } else if (offer==null) {
                for (int i=1;i<=3;i++) {
                    var tier=CloudPlan.of(i);
                    int diff=tier.price-drive.plan().price;
                    int y=85+(i-1)*24;
                    if (diff>0) button(g,133,y,214,tier.label()+"   +"+diff/100+" Ɛ",0xff246579,mx,my);
                    else label(g,tier.label()+"  ✓",139,y+5,194,MUTED);
                }
                if (mine!=null && !bin()) {
                    button(g,133,159,104,tr("saveMine"),0xff405fbb,mx,my);
                    button(g,241,159,106,tr("loadMine"),0xff405fbb,mx,my);
                }
                button(g,133,181,214,tr("cancel"),0xff374d70,mx,my);
            } else {
                label(g,offer.label(),133,93,214,WHITE);
                label(g,"MineBank   −"+(offer.price-drive.plan().price)/100+" Ɛ",133,109,214,0xff88f1cb);
                button(g,133,132,101,tr("cancel"),0xff374d70,mx,my);
                button(g,246,132,101,tr("payCloud"),0xff087968,mx,my);
            }
            return;
        }
        if (dialog.isEmpty()) return;
        boolean delete=confirm();
        g.fill(64,21,416,214,0xa0081022);
        g.fill(127,70,353,165,0xff273958);
        g.fill(127,70,353,72,delete?0xfffa7588:0xff77b8ff);
        label(g,tr(delete?dialog.equals("clear")?"clearConfirm":bin()?"purgeConfirm":"confirm":dialog),139,81,200,WHITE);
        g.fill(139,98,340,117,replace&&!delete?BLUE:0xff101b32);
        String shown=dialog.equals("clear")?tr("bin")+" · "+input:input+(delete || replace?"":"_");
        while (mc.font.width(shown)>190) shown=shown.substring(shown.offsetByCodePoints(0,1));
        label(g,shown,144,104,192,WHITE);
        if (!error.isEmpty()) label(g,tr(error),139,122,208,0xffffaaa3);
        button(g,160,137,87,tr("cancel"),0xff374d70,mx,my);
        button(g,253,137,87,tr(delete?"delete":"ok"),delete?0xffa43950:BLUE,mx,my);
    }
}
