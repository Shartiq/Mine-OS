package pixelpc.client;

import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import pixelpc.MineProfile;

final class ProfileCard {
    static final int[] COLORS={0xffadacff,0xff71d6ff,0xff54e7bc,0xffffce70,0xffff8c9d,0xffe198ff};
    private static final int WHITE=0xfff5f7ff, GREY=0xffb6bfd9, DARK=0xff151829;
    private final Font font;
    private final Consumer<String> submit;
    private String account,name,bio;
    private int color, field, timeout;
    private boolean edit,failed;
    UUID id;

    ProfileCard(Font font,Consumer<String> submit) {
        this.font=font;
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
        field=timeout=0;
        failed=false;
    }
    boolean open() { return id!=null; }
    void close() { id=null; timeout=0; }
    void error() { timeout=0; failed=true; }
    void tick() { if (timeout>0 && --timeout==0) error(); }
    String text() { return field==0?name:bio; }
    void text(String value) {
        if (!edit || timeout>0) return;
        if (field==0) name=value;
        else bio=value;
        failed=false;
    }
    int limit() { return field==0?MineProfile.NAME:MineProfile.BIO; }
    void next() { field=1-field; }
    void save() {
        if (!edit || timeout>0) return;
        failed=false;
        timeout=100;
        submit.accept(new MineProfile(name,bio,color).encode());
    }
    void click(double x,double y) {
        if (x<52 || x>=268 || y<30 || y>=207 || x>=246 && y<51) { close(); return; }
        if (!edit || timeout>0) return;
        if (y>=86 && y<105) field=0;
        else if (y>=117 && y<152) field=1;
        else if (y>=156 && y<174 && x>=64 && x<256) color=(int)(x-64)/32;
        else if (y>=179 && y<201 && x>=172 && x<256) save();
    }

    void render(GuiGraphicsExtractor g,int ticks) {
        g.fill(9,25,311,211,0xbb080b15);
        g.fill(52,30,268,207,0xff262b40);
        int accent=COLORS[color];
        g.fill(52,30,268,51,accent);
        g.fill(247,33,264,48,DARK);
        g.text(font,"x",253,36,WHITE,false);
        g.fill(62,38,97,73,0xff262b40);
        g.fill(65,41,94,70,accent);
        String display=name.isBlank()?account:name;
        if (display.isEmpty()) display="?";
        String initial=display.substring(0,display.offsetByCodePoints(0,1));
        g.pose().pushMatrix();
        g.pose().translate(79.5f-font.width(initial),47f).scale(2f,2f);
        g.text(font,initial,0,0,DARK,false);
        g.pose().popMatrix();
        g.text(font,font.plainSubstrByWidth(display,139),102,37,DARK,false);
        g.text(font,"@"+account,102,58,GREY,false);
        if (!edit) {
            g.text(font,label("bio"),64,89,accent,false);
            int y=106;
            for (var line:font.split(Component.literal(bio.isBlank()?"—":bio),190)) {
                g.text(font,line,64,y,WHITE,false);
                y+=11;
            }
            return;
        }
        String cursor=ticks%20<12?"_":" ";
        g.text(font,label("name"),64,76,GREY,false);
        g.fill(64,86,256,105,DARK);
        g.fill(64,104,256,105,field==0?accent:0xff42495d);
        g.text(font,font.plainSubstrByWidth(name+(field==0?cursor:""),182,true),69,91,WHITE,false);
        g.text(font,label("bio"),64,108,GREY,false);
        g.text(font,bio.length()+"/64",225,108,GREY,false);
        g.fill(64,118,256,152,DARK);
        g.fill(64,151,256,152,field==1?accent:0xff42495d);
        var lines=font.split(Component.literal(bio+(field==1?cursor:"")),182);
        int pos=121;
        for (int i=Math.max(0,lines.size()-3);i<lines.size();i++,pos+=10)
            g.text(font,lines.get(i),69,pos,WHITE,false);
        for (int i=0;i<COLORS.length;i++) {
            int x=64+i*32;
            g.fill(x,156,x+30,174,i==color?WHITE:DARK);
            g.fill(x+2,158,x+28,172,COLORS[i]);
            if (i==color) g.text(font,"+",x+12,161,DARK,false);
        }
        if (failed) g.text(font,label("error"),64,186,0xffff93a4,false);
        g.fill(172,179,256,201,accent);
        String save=timeout>0?"...":label("save");
        g.text(font,save,214-font.width(save)/2,186,DARK,false);
    }
}
