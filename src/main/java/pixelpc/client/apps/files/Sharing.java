package pixelpc.client.apps.files;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import pixelpc.Drive;
import pixelpc.MineDisk;

/** Explorer panel. Lists carry names and opaque grant IDs, never file contents. */
final class Sharing {
    private static final int WHITE=0xffeff7ff, MUTED=0xffadc4de, TEAL=0xff137f76,
        BLUE=0xff395fc0, PANEL=0xff203353, RED=0xff963f58;
    private static final String[] TABS={"incoming","outgoing","share"};
    private record Row(String peer,String key,String file) {}
    private final List<Row> rows=new ArrayList<>();
    private final App app;
    Consumer<String> send;
    boolean open;
    String recipient="";
    private int serial,wait,tab,offset;
    private String status="",confirm="";
    private Drive drive;
    private Drive.Entry source;
    private boolean saving;

    Sharing(App app) { this.app=app; }
    void open(Drive drive,Drive.Entry selected) {
        this.drive=drive;
        source=selected!=null && !selected.folder()?selected:null;
        open=true;
        select(source==null?0:2);
    }
    void close() {
        open=saving=false;
        wait=offset=0;
        confirm=status=recipient="";
        rows.clear();
        source=null;
        drive=null;
    }
    private void select(int index) {
        if (wait!=0 || saving) return;
        tab=index;
        offset=0;
        status=confirm="";
        rows.clear();
        if (tab!=2) request(tab==0?"in":"out");
    }
    private void request(String action) {
        if (wait!=0 || saving) return;
        wait=160;
        status="shareWait";
        send.accept(++serial+" "+action);
    }
    void tick() {
        if (!open) return;
        if (wait>0 && --wait==0) status="shareTimeout";
        if (saving && (drive.failed() || !drive.pending())) {
            saving=false;
            status=drive.failed()?"error":"copySaved";
        }
    }
    boolean editable() { return tab==2 && source!=null && wait==0; }
    void edit(String text) { recipient=text; status=""; }
    void submit() {
        if (!editable()) return;
        if (drive.dirty || drive.pending()) { status="syncFirst"; return; }
        if (drive.failed() || !source.equals(drive.get(source.id())) || drive.trashed(source.id())) {
            status="outdated";
            return;
        }
        String to=recipient.strip();
        if (!to.matches("(?i)[a-z0-9_]{3,16}|[a-z0-9._-]{3,20}@minemail")) { status="unknownUser"; return; }
        request("share "+source.id()+" "+MineDisk.fingerprint(source)+" "+to);
    }
    void receive(String message) {
        if (!open || wait==0 || !message.startsWith(serial+" ")) return;
        wait=0;
        String body=message.substring(message.indexOf(' ')+1);
        if (body.startsWith("list\n")) {
            rows.clear();
            for (String line:body.substring(5).lines().toList()) {
                String[] v=line.split(" ",3);
                if (v.length==3) rows.add(new Row(v[0],v[1],v[2]));
            }
            status=rows.isEmpty()?"noShares":"";
        } else if (body.startsWith("file\n")) {
            String[] file=body.split("\n",3);
            if (file.length!=3) { status="error"; return; }
            status=app.saveCopy(new Drive.Entry(0,0,file[1],false,file[2]));
            if (status.isEmpty()) {
                saving=true;
                status="shareWait";
                tick();
            }
        } else if (body.equals("revoked")) {
            rows.removeIf(row->row.key.equals(confirm));
            scroll(0);
            status="revoked";
        } else {
            status=body;
            if (body.equals("sent")) recipient="";
        }
        confirm="";
    }
    void scroll(double delta) {
        if (wait==0) offset=Math.clamp(offset-(int)Math.signum(delta),0,Math.max(0,rows.size()-5));
    }
    void click(int x,int y) {
        if (y>=26 && y<44 && x>=345 && x<410) { close(); return; }
        if (wait!=0 || saving) return;
        if (y>=49 && y<67 && x>=70 && x<409) { select((x-70)/113); return; }
        if (tab==2) {
            if (y>=143 && y<161 && x>=262 && x<396) submit();
            return;
        }
        if (y>=26 && y<44 && x>=259 && x<341) { select(tab); return; }
        if (y>=190 && y<208 && x>=355 && x<410) { scroll(x<382?1:-1); return; }
        int i=offset+(y-73)/22;
        if (y<73 || y>=183 || i>=rows.size()) return;
        Row row=rows.get(i);
        if (x>=333 && x<408) {
            if (confirm.equals(row.key)) request("revoke "+row.key);
            else { confirm=row.key; status="confirmRemove"; }
        } else {
            confirm=status="";
            if (tab==0 && x>=251 && x<330) {
                if (drive.readOnly()) status="readonly";
                else if (drive.pending() || drive.dirty) status="syncFirst";
                else request("copy "+row.key);
            }
        }
    }
    void draw(GuiGraphicsExtractor g,int mx,int my) {
        g.fill(64,21,416,214,0xff111b30);
        app.label(g,"MineDisk   /   MineCloud",73,31,180,WHITE);
        app.button(g,345,26,65,app.tr("shareBack"),PANEL,mx,my);
        if (tab!=2) app.button(g,259,26,82,app.tr("reload"),PANEL,mx,my);
        for (int i=0;i<3;i++) app.button(g,70+i*113,49,111,app.tr(TABS[i]),tab==i?BLUE:PANEL,mx,my);
        String hover="";
        if (tab==2) {
            g.fill(70,74,409,184,0xff1b2a45);
            if (source==null) app.label(g,app.tr("selectFile"),82,100,308,MUTED);
            else {
                app.label(g,source.name(),82,82,307,WHITE);
                app.label(g,app.tr("recipient"),82,101,310,MUTED);
                g.fill(82,115,396,135,0xff101c32);
                app.label(g,recipient+"_",87,121,301,WHITE);
                app.button(g,262,143,134,app.tr("grant"),TEAL,mx,my);
                app.label(g,app.tr("versionOnly"),82,168,317,MUTED);
            }
        } else {
            for (int i=0;i<5 && offset+i<rows.size();i++) {
                Row row=rows.get(offset+i);
                int y=73+i*22;
                g.fill(70,y,410,y+20,i%2==0?0xff1b2a45:0xff223250);
                if (mx>=70 && mx<410 && my>=y && my<y+20) hover=row.peer+"  /  "+row.file;
                app.label(g,row.peer,75,y+6,88,0xff6ee0ca);
                app.label(g,row.file,165,y+6,tab==0?83:162,WHITE);
                if (tab==0) app.button(g,251,y+1,79,app.tr("saveCopy"),TEAL,mx,my);
                app.button(g,333,y+1,75,app.tr(confirm.equals(row.key)?"removeYes":tab==0?"dismiss":"revoke"),RED,mx,my);
            }
            app.button(g,355,190,25,"▲",PANEL,mx,my);
            app.button(g,383,190,25,"▼",PANEL,mx,my);
        }
        String hint=status.isEmpty()?(tab==2?"":(offset+1)+"–"+Math.min(offset+5,rows.size())+" / "+rows.size()+"  ·  "+app.tr(tab==0?"copyHere":"sentHint")):app.tr(status);
        if (status.isEmpty() && !hover.isEmpty()) hint=hover;
        app.label(g,hint,73,195,tab==2?333:279,status.isEmpty()?MUTED:
            status.equals("sent") || status.equals("copySaved") || status.equals("revoked")?0xff72edd3:0xffffd485);
    }
}
