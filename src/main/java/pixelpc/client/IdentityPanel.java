package pixelpc.client;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.KeyEvent;
import pixelpc.MineIdRequest;
import pixelpc.client.apps.minecord.ProfileCard;
import static pixelpc.client.LoginPanel.tr;

final class IdentityPanel {
    private record Device(String id,String title) {}
    private static final int WHITE=0xfff1f4ff,MUTED=0xffbac6e0,MINT=0xff78ffd1;
    private final List<Device> devices=new ArrayList<>();
    private final Font font;
    private final LoginPanel login;
    private final String current;
    private final LoginForm fields=new LoginForm();
    private CompletableFuture<String> picker;
    private int page,offset,wait;
    private String pixels="",notice="",repeat="";
    String name="";
    boolean open;
    private boolean hereSaved;

    IdentityPanel(Font font,LoginPanel login,UUID device) {
        this.font=font;
        this.login=login;
        current=device.toString();
    }

    void receive(String value) {
        String[] parts=value.split("\\|",-1);
        wait=0;
        fields.clearSecrets();
        repeat="";
        if (parts.length<3 || !parts[0].equals("ok")) {
            notice=parts[0];
            fields.field=page==1?0:1;
            return;
        }
        name=parts[1];
        pixels=parts[2];
        hereSaved=false;
        devices.clear();
        devices.add(new Device(current,tr("here")));
        for (int i=3;i<parts.length;i++) {
            int colon=parts[i].indexOf(':');
            if (colon<1) continue;
            String id=parts[i].substring(0,colon);
            if (id.equals(current)) { hereSaved=true; devices.set(0,new Device(id,tr("hereSaved"))); }
            else devices.add(new Device(id,parts[i].substring(colon+1)));
        }
        offset=Math.clamp(offset,0,Math.max(0,devices.size()-5));
        if (open) notice="done";
    }

    private void select(int next) {
        page=next;
        fields.mode(false);
        fields.name=next==1?name:"";
        fields.field=next==1?0:1;
        repeat=notice="";
        offset=0;
    }
    void show() { open=true; select(0); }
    void hide() { open=false; picker=null; select(0); }
    void tick() {
        if (wait>0 && --wait==0) notice="timeout";
        if (picker!=null && picker.isDone()) {
            try {
                String image=picker.join();
                if (image!=null) send("avatar",image);
            } catch (RuntimeException e) { notice="pictureError"; }
            picker=null;
        }
    }
    private void send(String action,String value) {
        if (wait>0) return;
        ClientPlayNetworking.send(new MineIdRequest(login.token,action,fields.name,fields.pin,value));
        fields.clearSecrets();
        repeat="";
        wait=400;
        notice="waiting";
    }
    private void submit() {
        if (fields.pin.length()<4) { notice="pin"; return; }
        if (page==1) {
            if (fields.name.length()<3) { notice="name"; return; }
            send("rename","");
        } else if (page==2) {
            if (fields.confirm.length()<4) { notice="pin"; return; }
            if (!fields.confirm.equals(repeat)) { notice="mismatch"; return; }
            send("pin",fields.confirm);
        }
    }
    void type(String input) {
        if (wait>0 || page<1 || page>2) return;
        notice="";
        if (fields.field==3) {
            if (input.matches("[0-9]") && repeat.length()<8) repeat+=input;
            else notice="pin";
        } else {
            fields.type(input);
            notice=fields.error;
        }
    }
    void key(KeyEvent key) {
        if (wait>0 || page<1 || page>2) return;
        int first=page-1,last=page==1?1:3;
        if (key.key()==259) {
            if (fields.field==3) repeat=repeat.substring(0,Math.max(0,repeat.length()-1));
            else fields.erase();
            notice="";
        } else if (key.key()==258) {
            fields.field=first+Math.floorMod(fields.field-first+((key.modifiers()&1)==0?1:-1),last-first+1);
        } else if (key.key()==257 || key.key()==335) {
            if (fields.field<last) fields.field++;
            else submit();
        }
    }
    void scroll(double delta) {
        if (page==3) offset=Math.clamp(offset-(int)Math.signum(delta),0,Math.max(0,devices.size()-5));
    }
    void click(double x,double y) {
        if (x>=343 && x<362 && y>=19 && y<38) { hide(); return; }
        if (wait>0 || picker!=null) return;
        if (x>=65 && x<151 && y>=51 && y<155) {
            select((int)(y-51)/26);
            return;
        }
        if (page==0 && x>=180 && x<341) {
            if (y>=118 && y<139) picker=ProfileCard.chooseImage(true);
            else if (y>=144 && y<165) send("avatar","");
        } else if ((page==1 || page==2) && x>=169 && x<350) {
            int row=(int)((y-46)/34);
            if (y>=46 && y<46+(page+1)*34) fields.field=row+page-1;
            else if (y>=153 && y<174) submit();
        } else if (page==3) {
            if (y>=46 && y<156 && x>=288 && x<353) {
                int row=offset+(int)(y-46)/22;
                if (row<devices.size() && (row>0 || hereSaved)) send("revoke",devices.get(row).id);
            }
            if (y>=160 && y<180 && x>=168 && x<353) scroll(x<260?1:-1);
        }
    }
    private void text(GuiGraphicsExtractor g,String s,int x,int y,int width,int color) {
        g.text(font,font.plainSubstrByWidth(s,width),x,y,color,false);
    }
    private void button(GuiGraphicsExtractor g,String label,int x,int y,int w,int mx,int my) {
        g.fill(x,y,x+w,y+21,mx>=x && mx<x+w && my>=y && my<y+21?0xff6571e3:0xff364477);
        text(g,label,x+5,y+6,w-9,WHITE);
    }
    void render(GuiGraphicsExtractor g,int mx,int my) {
        g.fill(0,0,424,220,0x66050b17);
        g.fill(58,16,366,204,0xff151b2d);
        g.fill(58,16,366,40,0xff283351);
        text(g,"MineID   /   "+name,69,24,264,MINT);
        text(g,"x",349,24,12,WHITE);
        String[] pages={"avatar","rename","changePin","devices"};
        for (int i=0;i<4;i++) {
            int y=51+i*26;
            button(g,tr(pages[i]),65,y,86,mx,my);
            if (page==i) g.fill(65,y,67,y+21,MINT);
        }
        if (page==0) {
            if (!name.isEmpty()) login.avatar(g,name,pixels,232,53,56);
            button(g,tr("choose"),180,118,161,mx,my);
            button(g,tr("reset"),180,144,161,mx,my);
        } else if (page==3) {
            for (int i=0;i<5 && i+offset<devices.size();i++) {
                int y=46+i*22;
                var d=devices.get(offset+i);
                boolean here=d.id.equals(current);
                text(g,d.title,168,y+6,here && !hereSaved?182:117,here?MINT:WHITE);
                if (!here || hereSaved) button(g,tr("revoke"),288,y,65,mx,my);
            }
            if (devices.size()>5) {
                button(g,"<",168,160,90,mx,my);
                button(g,">",263,160,90,mx,my);
            }
        } else {
            String[] labels={"username","currentPin","newPin","repeat"};
            String[] values={fields.name,fields.pin,fields.confirm,repeat};
            for (int i=0;i<page+1;i++) {
                int y=46+i*34, n=i+page-1;
                boolean active=fields.field==n;
                g.fill(169,y,350,y+30,active?0xff344371:0xff232c48);
                text(g,tr(labels[n]),175,y+4,166,active?MINT:MUTED);
                text(g,(n==0?values[n]:"*".repeat(values[n].length()))+(active?"_":""),175,y+17,166,WHITE);
            }
            button(g,tr("save"),169,153,181,mx,my);
        }
        text(g,notice.isEmpty()?tr(page==3?"savedOnly":"hint"):tr(notice),67,187,289,
            notice.isEmpty()?MUTED:notice.equals("done")?MINT:0xffffbbac);
    }
}
