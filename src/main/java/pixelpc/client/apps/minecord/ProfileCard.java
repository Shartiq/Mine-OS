package pixelpc.client.apps.minecord;

import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;
import pixelpc.MineProfile;

public final class ProfileCard {
    static final int[] COLORS={0xffadacff,0xff71d6ff,0xff54e7bc,0xffffce70,0xffff8c9d,0xffe198ff};
    static final int[] DOT={0xff49db9b,0xffffc152,0xffff5876,0xff969eb3};
    private static final int WHITE=0xfff5f7ff, GREY=0xffb6bfd9, DARK=0xff151829, BG=0xff262b40;
    private final Font font;
    private final ProfileTextures textures;
    private final Consumer<String> submit;
    private String account,name,bio,status,avatar,banner,error="";
    private int color, field, timeout, presence, page;
    private boolean edit, pickingAvatar;
    private CompletableFuture<String> picker;
    UUID id;

    ProfileCard(Font font,ProfileTextures textures,Consumer<String> submit) {
        this.font=font;
        this.textures=textures;
        this.submit=submit;
    }
    static String label(String key) {
        return Component.translatable("gui.pixelpc.profile."+key).getString();
    }
    void show(UUID id,String account,MineProfile profile,boolean edit) {
        this.id=id;
        this.account=account;
        this.edit=edit;
        name=profile.name();
        bio=profile.bio();
        color=profile.color();
        status=profile.status();
        presence=profile.presence();
        avatar=profile.avatar();
        banner=profile.banner();
        field=timeout=page=0;
        error="";
    }
    void refresh(MineProfile profile) { show(id,account,profile,false); }
    boolean open() { return id!=null; }
    void close() { id=null; timeout=0; picker=null; }
    void error() { timeout=0; error=label("error"); }
    void tick() {
        if (timeout>0 && --timeout==0) error();
        if (picker!=null && picker.isDone()) {
            try {
                String result=picker.join();
                if (result!=null) {
                    if (pickingAvatar) avatar=result;
                    else banner=result;
                }
            } catch (RuntimeException e) { error=label("imageError"); }
            picker=null;
        }
    }
    private void pick(boolean face) {
        pickingAvatar=face;
        error="";
        picker=chooseImage(face);
    }
    public static CompletableFuture<String> chooseImage(boolean face) {
        return CompletableFuture.supplyAsync(()->{
            String path;
            try (var stack=MemoryStack.stackPush()) {
                var filters=stack.pointers(stack.UTF8("*.png"),stack.UTF8("*.jpg"),stack.UTF8("*.jpeg"));
                path=TinyFileDialogs.tinyfd_openFileDialog(face?"Mine-OS - Avatar":"Minecord - Banner",
                    "",filters,"PNG / JPEG",false);
            }
            if (path==null) return null;
            try { return ProfileImages.read(Path.of(path),face); }
            catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
        });
    }
    String text() { return page==2?status:field==0?name:bio; }
    void text(String value) {
        if (!edit || timeout>0 || picker!=null || page==1) return;
        if (page==2) status=value;
        else if (field==0) name=value;
        else bio=value;
        error="";
    }
    int limit() { return page==2?MineProfile.STATUS:field==0?MineProfile.NAME:MineProfile.BIO; }
    void next() { if (page==0) field=1-field; }
    void save() {
        if (!edit || timeout>0 || picker!=null) return;
        error="";
        timeout=100;
        submit.accept(new MineProfile(name,bio,color,presence,status,avatar,banner).encode());
    }
    void click(double x,double y) {
        if (picker!=null) return;
        if (x<40 || x>=280 || y<29 || y>=208 || x>=258 && y<49) { close(); return; }
        if (!edit || timeout>0) return;
        if (x>=50 && x<98 && y>=61 && y<109) { pick(true); return; }
        if (y<93) { pick(false); return; }
        if (y>=111 && y<127 && x>=46 && x<274) { page=(int)(x-46)/76; error=""; return; }
        if (y>=186 && y<205 && x>=193 && x<274) { save(); return; }
        if (page==0) {
            if (y>=129 && y<146) field=0;
            if (y>=148 && y<184) field=1;
        } else if (page==1 && x>=46 && x<274) {
            if (y>=131 && y<152) {
                int offset=(int)x-46;
                if (offset%114>=89) {
                    if (offset<114) avatar=""; else banner="";
                } else pick(offset<114);
            } else if (y>=159 && y<180) color=(int)(x-46)/38;
        } else if (page==2 && x>=46 && x<274 && y>=129 && y<163) {
            presence=(int)(x-46)/114+2*(((int)y-129)/17);
        }
    }

    private void line(GuiGraphicsExtractor g,String text,int x,int y,int w,int color) {
        g.text(font,font.plainSubstrByWidth(text,w),x,y,color,false);
    }
    private void button(GuiGraphicsExtractor g,String text,int x,int y,int w,int h,int bg,int fg) {
        g.fill(x,y,x+w,y+h,bg);
        String fit=font.plainSubstrByWidth(text,w-4);
        g.text(font,fit,x+(w-font.width(fit))/2,y+(h-8)/2,fg,false);
    }
    private void wrap(GuiGraphicsExtractor g,String text,int x,int y,int width,int count,int fg) {
        var lines=font.split(Component.literal(text),width);
        for (int i=Math.max(0,lines.size()-count);i<lines.size();i++,y+=10)
            g.text(font,lines.get(i),x,y,fg,false);
    }
    void render(GuiGraphicsExtractor g,int ticks) {

        g.fill(40,29,280,208,BG);
        int accent=COLORS[color];
        g.fill(40,29,280,93,accent);
        textures.draw(g,banner,40,29,240,64);
        button(g,"x",259,32,17,16,DARK,WHITE);
        g.fill(50,61,98,109,BG);
        g.fill(53,64,95,106,accent);
        String display=name.isBlank()?account:name;
        if (display.isEmpty()) display="?";
        if (avatar.isEmpty()) {
            String initial=display.substring(0,display.offsetByCodePoints(0,1));
            g.pose().pushMatrix();
            g.pose().translate(74f-font.width(initial),77f).scale(2f,2f);
            g.text(font,initial,0,0,DARK,false);
            g.pose().popMatrix();
        } else textures.draw(g,avatar,53,64,42,42);
        g.fill(84,95,98,109,BG);
        g.fill(87,98,95,106,DOT[presence]);
        g.fill(101,75,273,92,0xe8151829);
        line(g,display,106,80,161,WHITE);
        line(g,"@"+account,102,98,108,GREY);
        if (!edit) {
            line(g,label(presence==3?"offline":"state"+presence),51,116,215,DOT[presence]);
            wrap(g,status,51,128,218,3,WHITE);
            line(g,label("bio"),51,158,215,accent);
            wrap(g,bio.isEmpty()?"—":bio,51,170,218,3,WHITE);
            return;
        }
        String cursor=ticks%20<12?"_":" ";
        for (int i=0;i<3;i++)
            button(g,label(i==0?"title":i==1?"style":"presence"),46+i*76,111,74,16,
                i==page?accent:DARK,i==page?DARK:GREY);
        if (page==0) {
            line(g,label("name"),47,134,58,GREY);
            line(g,label("bio"),47,151,58,GREY);
            g.fill(107,129,274,146,DARK);
            g.fill(107,148,274,183,DARK);
            g.fill(107,field==0?145:182,274,field==0?146:183,accent);
            line(g,font.plainSubstrByWidth(name+(field==0?cursor:""),159,true),111,134,159,WHITE);
            wrap(g,bio+(field==1?cursor:""),111,151,159,3,WHITE);
        } else if (page==1) {
            for (int i=0;i<2;i++) {
                int x=46+114*i;
                button(g,label(i==0?"avatar":"banner"),x,131,87,21,DARK,WHITE);
                button(g,"x",x+89,131,22,21,0xff503044,0xffff97aa);
            }
            for (int i=0;i<COLORS.length;i++)
                button(g,i==color?"+":"",46+i*38,159,35,20,COLORS[i],DARK);
        } else {
            for (int i=0;i<4;i++) {
                int x=46+i%2*114,y=129+i/2*17;
                g.fill(x,y,x+112,y+16,i==presence?0xff475077:DARK);
                g.fill(x+5,y+5,x+11,y+11,DOT[i]);
                line(g,label("state"+i),x+15,y+4,95,WHITE);
            }
            g.fill(46,165,274,182,DARK);
            line(g,status.isEmpty()?label("custom")+cursor:font.plainSubstrByWidth(status+cursor,218,true),
                51,170,218,status.isEmpty()?GREY:WHITE);
        }
        line(g,!error.isEmpty()?error:picker!=null?"...":page==1?"PNG / JPG  ·  16 MB":label("state"+presence),
             48,191,142,error.isEmpty()?GREY:0xffff93a4);
        button(g,timeout>0?"...":label("save"),193,186,81,18,accent,DARK);
    }
}
