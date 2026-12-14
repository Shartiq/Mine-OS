package pixelpc.client.apps.steamine;

import pixelpc.steamine.Items;
import pixelpc.steamine.Profile;
import pixelpc.steamine.Wire;

import static pixelpc.client.apps.steamine.Ui.*;

import java.util.concurrent.CompletableFuture;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import pixelpc.client.apps.mine.MineStats;
import pixelpc.client.apps.minecord.ProfileTextures;

// "Edit profile" pages and the points shop. Changes stay in a draft until Save.
// The sidebar and the Save/Cancel bar are fixed; the section content scrolls.
final class Editor {
    static final int BASIC=0, AVATAR=1, FRAME=2, BACKGROUND=3, THEME=4, BADGE=5, SHOP=6;
    private static final String[] SECTIONS={"editBasic","editAvatar","editFrame","editBackground","editTheme","editBadge"};
    static final int NONE=0, CLOSE=1;

    // Fixed parts.
    static final Box TO_PROFILE=new Box(34,74,126,86), SHOP_BUTTON=new Box(30,176,132,192),
        SAVE=new Box(326,184,394,198), CANCEL=new Box(256,184,322,198), VIEW=new Box(134,102,418,182);
    // Page coordinates inside the scrolling view.
    static final Box NICK=new Box(138,114,394,129), ABOUT=new Box(138,146,394,161),
        UPLOAD_AVATAR=new Box(270,104,394,119), UPLOAD_BG=new Box(290,74,394,88);

    static Box section(int i) { return new Box(30,90+i*13,132,103+i*13); }
    static Box face(int i) { return new Box(138+i*24,160,156+i*24,178); }
    static Box frameTile(int i) { return new Box(138+i%3*86,104+i/3*66,218+i%3*86,164+i/3*66); }
    static Box bgTile(int i) { return new Box(138+i%2*130,104+i/2*62,262+i%2*130,148+i/2*62); }
    static Box themeTile(int i) { return new Box(138+i%2*130,104+i/2*44,262+i%2*130,140+i/2*44); }
    static Box badgeTile(int i) { return new Box(138,104+i*22,394,124+i*22); }
    static Box shopTile(int i) { return new Box(138+i%2*130,104+i/2*48,262+i%2*130,148+i/2*48); }

    private final App app;
    private final Account profile;
    final Scroll scroll=new Scroll();
    int section;
    String nick, about, avatar, bgImage;
    int face, frame, bg, theme, badge;
    int focus=-1;
    private CompletableFuture<String> picker;
    private boolean pickingAvatar;
    String message="";
    boolean failed;

    Editor(App app,int section) {
        this.app=app;
        this.profile=app.profile;
        this.section=section;
        Profile.Card c=profile.card();
        nick=c.nick().isBlank()?c.name():c.nick();
        about=c.about();
        avatar=c.avatar();
        face=c.face();
        frame=c.frame();
        bg=c.bg();
        bgImage=c.bgImage();
        theme=c.theme();
        badge=c.badge();
    }

    Profile.Card draft() {
        Profile.Card c=profile.card();
        return new Profile.Card(c.name(),nick,about,avatar,face,frame,bg,bgImage,theme,badge,c.play(),c.games(),c.items(),c.medals());
    }

    private void note(String key,boolean error) { message=key; failed=error; }

    private void open(int next) {
        section=next;
        focus=-1;
        scroll.reset();
    }

    static Wire.Msg look(String nick,String about,String avatar,int face,int frame,int bg,String bgImage,int theme,int badge) {
        return Wire.msg().put("nick",nick).put("about",about).put("avatar",avatar).put("face",face).put("frame",frame)
            .put("bg",bg).put("bgimg",bgImage).put("theme",theme).put("badge",badge);
    }

    void save() {
        note("saving",false);
        app.send("customize",look(nick,about,avatar,face,frame,bg,bgImage,theme,badge));
    }

    // Server confirmed the save: show the cleaned name and bio it stored.
    void saved() {
        Profile.Card c=profile.card();
        nick=c.nick().isBlank()?c.name():c.nick();
        about=c.about();
        note("saved",false);
    }

    void bought(boolean ok) { note(ok?"bought":"noPoints",!ok); }
    void failed(String code) { note(code,true); }

    private void pick(boolean face) {
        if (picker!=null) return;
        pickingAvatar=face;
        try {
            picker=pixelpc.client.apps.minecord.ProfileCard.chooseImage(face);
            note("",false);
        } catch (LinkageError | RuntimeException e) { note("imageError",true); }
    }

    void tick() {
        if (picker==null || !picker.isDone()) return;
        try {
            String result=picker.join();
            if (result!=null) {
                if (pickingAvatar) avatar=result;
                else { bgImage=result; bg=Items.CUSTOM_BACKGROUND; }
            }
        } catch (RuntimeException e) { note("imageError",true); }
        picker=null;
    }

    boolean busy() { return picker!=null; }

    boolean wheel(double x,double y,double delta) {
        return VIEW.contains(x,y) && scroll.wheel(VIEW,delta);
    }

    // ---------------------------------------------------------------- input

    int click(double x,double y,int medals,MineStats stats) {
        if (TO_PROFILE.contains(x,y)) return CLOSE;
        for (int i=0;i<SECTIONS.length;i++) if (section(i).contains(x,y)) { open(i); note("",false); return NONE; }
        if (SHOP_BUTTON.contains(x,y)) { open(SHOP); note("",false); return NONE; }
        if (section!=SHOP) {
            if (CANCEL.contains(x,y)) return CLOSE;
            if (SAVE.contains(x,y)) { focus=-1; save(); return NONE; }
        }
        if (section==BACKGROUND && UPLOAD_BG.contains(x,y)) { pick(false); return NONE; }
        if (!VIEW.contains(x,y)) { focus=-1; return NONE; }
        double py=scroll.page(y);
        if (focus>=0 && !NICK.contains(x,py) && !ABOUT.contains(x,py)) focus=-1;
        switch (section) {
            case BASIC -> {
                if (NICK.contains(x,py)) focus=0;
                else if (ABOUT.contains(x,py)) focus=1;
            }
            case AVATAR -> {
                if (UPLOAD_AVATAR.contains(x,py)) pick(true);
                for (int i=0;i<Looks.AVATARS;i++) if (face(i).contains(x,py)) { face=i; avatar=""; }
            }
            case FRAME -> {
                for (int i=0;i<Items.FRAMES;i++) if (frameTile(i).contains(x,py)) {
                    if (profile.owns(Items.frame(i))) frame=i;
                    else { open(SHOP); note("locked",true); }
                }
            }
            case BACKGROUND -> {
                for (int i=0;i<Items.BACKGROUNDS;i++) if (bgTile(i).contains(x,py)) {
                    if (i==Items.CUSTOM_BACKGROUND && bgImage.isEmpty()) pick(false);
                    else if (profile.owns(Items.background(i))) bg=i;
                    else { open(SHOP); note("locked",true); }
                }
            }
            case THEME -> {
                for (int i=0;i<Looks.THEMES;i++) if (themeTile(i).contains(x,py)) theme=i;
            }
            case BADGE -> {
                for (int i=0;i<7;i++) if (badgeTile(i).contains(x,py)) {
                    int medal=i-1;
                    if (medal<0 || (stats!=null && stats.earned(MineStats.Medal.values()[medal]))) badge=medal;
                    else note("badgeLocked",true);
                }
            }
            case SHOP -> {
                for (int i=0;i<Items.SHOP.length;i++) if (shopTile(i).contains(x,py)) buy(Items.SHOP[i],medals);
            }
            default -> {}
        }
        return NONE;
    }

    private void buy(Items.Item item,int medals) {
        if (profile.owns(item)) {
            if (item.kind()==Items.Kind.FRAME) { frame=item.index(); open(FRAME); }
            else { bg=item.index(); open(BACKGROUND); }
            note("",false);
            return;
        }
        if (profile.points(medals)<item.cost()) { note("noPoints",true); return; }
        app.send("buy",Wire.msg().put("item",item.id()).put("medals",medals));
    }

    boolean type(String input) {
        if (focus<0) return false;
        String current=focus==0?nick:about;
        int limit=focus==0?Profile.NICK:Profile.ABOUT;
        int space=limit-current.codePointCount(0,current.length());
        StringBuilder text=new StringBuilder(current);
        input.codePoints().filter(cp->!Character.isISOControl(cp) && cp!='§').limit(Math.max(0,space)).forEach(text::appendCodePoint);
        if (focus==0) nick=text.toString(); else about=text.toString();
        return true;
    }

    // Returns true when the key was used by a text field.
    boolean key(int key) {
        if (focus<0) return false;
        switch (key) {
            case 259 -> {
                String s=focus==0?nick:about;
                if (!s.isEmpty()) s=s.substring(0,s.offsetByCodePoints(s.length(),-1));
                if (focus==0) nick=s; else about=s;
            }
            case 258 -> focus=1-focus;
            case 256 -> focus=-1;
            case 257, 335 -> { focus=-1; save(); }
            default -> {}
        }
        return true;
    }

    // ---------------------------------------------------------------- drawing

    void render(GuiGraphicsExtractor g,int mx,int my,int medals,MineStats stats,ProfileTextures textures) {
        Profile.Card d=draft();
        g.fill(6,44,418,200,0xff1b1e24);

        int py=scroll.mouse(VIEW,mx,my);
        scroll.begin(g,VIEW);
        String title=section==SHOP?"pointsShop":SECTIONS[section];
        int bottom=switch (section) {
            case BASIC -> basic(g);
            case AVATAR -> avatars(g,mx,py,textures);
            case FRAME -> frames(g,mx,py,textures);
            case BACKGROUND -> backgrounds(g,mx,py,textures);
            case THEME -> themes(g,mx,py);
            case BADGE -> badges(g,mx,py,stats);
            case SHOP -> shop(g,mx,py,medals,textures);
            default -> 104;
        };
        scroll.end(g,VIEW,bottom+6);

        // Fixed section title.
        g.fill(134,72,418,102,0xff1b1e24);
        scaled(g,label(title),138,76,1.25f,WHITE,false);
        if (section==SHOP) right(g,label("yourPoints")+" "+profile.points(medals),394,78,GOLD);
        if (section==BACKGROUND) greyButton(g,UPLOAD_BG,label("uploadBackground"),UPLOAD_BG.contains(mx,my));
        text(g,label(title+"Hint"),138,90,MUTED,256);

        // Fixed header band, sidebar and action bar, painted over the scrolled page.
        g.fill(6,44,418,72,0xff1b1e24);
        vertical(g,30,46,394,70,0xff2e3440,0xff262b33);
        Looks.avatar(g,textures,d.avatar(),d.face(),38,49,18);
        Looks.frame(g,d.frame(),38,49,18);
        String name=fit(d.display(),150);
        scaled(g,name,64,52,1.25f,WHITE,false);
        int after=64+(int)(font().width(name)*1.25f)+6;
        text(g,"» "+label("editProfile"),after,55,TEXT,388-after);

        g.fill(6,72,134,200,0xff1b1e24);
        String back="‹ "+label("toProfile");
        boolean backHover=TO_PROFILE.contains(mx,my);
        g.text(font(),back,TO_PROFILE.left(),TO_PROFILE.top()+2,backHover?WHITE:LIGHT,false);
        g.fill(30,87,132,88,0xff3a404c);
        for (int i=0;i<SECTIONS.length;i++) {
            Box b=section(i);
            boolean active=section==i;
            if (active || b.contains(mx,my)) g.fill(b.left(),b.top(),b.right(),b.bottom(),active?0xff3d4450:0xff2a2f38);
            text(g,label(SECTIONS[i]),b.left()+5,b.top()+3,active?WHITE:TEXT,b.width()-8);
        }
        g.fill(30,171,132,172,0xff3a404c);
        boolean shopHover=SHOP_BUTTON.contains(mx,my);
        if (section==SHOP || shopHover) g.fill(SHOP_BUTTON.left(),SHOP_BUTTON.top(),SHOP_BUTTON.right(),SHOP_BUTTON.bottom(),0xff22384a);
        outline(g,SHOP_BUTTON.left(),SHOP_BUTTON.top(),SHOP_BUTTON.right(),SHOP_BUTTON.bottom(),LIGHT);
        centered(g,label("pointsShop"),SHOP_BUTTON,LIGHT);

        g.fill(134,182,418,200,0xff1b1e24);
        g.fill(138,182,394,183,0xff2a2f38);
        int room=section==SHOP?256:114;
        if (picker!=null) text(g,label("choosing"),138,188,LIGHT,room);
        else if (!message.isEmpty()) text(g,label(message),138,188,failed?RED:GREEN,room);
        else if (section==SHOP) text(g,label("pointsRule"),138,188,MUTED,room);
        if (section!=SHOP) {
            greyButton(g,CANCEL,label("cancel"),CANCEL.contains(mx,my));
            blueButton(g,SAVE,label("save"),SAVE.contains(mx,my));
        }
    }

    private int basic(GuiGraphicsExtractor g) {
        g.text(font(),caps(label("profileName")),138,104,TEXT,false);
        field(g,NICK,nick,"",focus==0);
        g.text(font(),caps(label("about")),138,136,TEXT,false);
        right(g,about.codePointCount(0,about.length())+" / "+Profile.ABOUT,394,136,MUTED);
        field(g,ABOUT,about,label("aboutHint"),focus==1);
        return ABOUT.bottom();
    }

    private int avatars(GuiGraphicsExtractor g,int mx,int my,ProfileTextures textures) {
        int[][] sizes={{138,104,40},{186,124,20},{214,134,10}};
        for (int[] s:sizes) {
            Looks.avatar(g,textures,avatar,face,s[0],s[1],s[2]);
            Looks.frame(g,frame,s[0],s[1],s[2]);
        }
        greyButton(g,UPLOAD_AVATAR,label("uploadAvatar"),UPLOAD_AVATAR.contains(mx,my));
        wrap(g,label("uploadHint"),270,124,124,MUTED);
        g.text(font(),label("yourAvatars"),138,149,WHITE,false);
        for (int i=0;i<Looks.AVATARS;i++) {
            Box b=face(i);
            Looks.avatar(g,null,"",i,b.left(),b.top(),18);
            if (avatar.isEmpty() && face==i) outline(g,b.left()-2,b.top()-2,b.right()+2,b.bottom()+2,LIGHT);
            else if (b.contains(mx,my)) outline(g,b.left()-2,b.top()-2,b.right()+2,b.bottom()+2,MUTED);
        }
        return face(0).bottom()+2;
    }

    private int frames(GuiGraphicsExtractor g,int mx,int my,ProfileTextures textures) {
        int bottom=0;
        for (int i=0;i<Items.FRAMES;i++) {
            Box b=frameTile(i);
            Items.Item item=Items.frame(i);
            boolean owned=profile.owns(item);
            g.fill(b.left(),b.top(),b.right(),b.bottom(),frame==i?0xff2a3a4a:b.contains(mx,my)?0xff262b33:0xff20242a);
            if (frame==i) outline(g,b.left(),b.top(),b.right(),b.bottom(),LIGHT);
            Looks.avatar(g,textures,avatar,face,b.left()+26,b.top()+7,28);
            Looks.frame(g,i,b.left()+26,b.top()+7,28);
            if (!owned) lock(g,b.left()+36,b.top()+16);
            int cx=(b.left()+b.right())/2;
            centered(g,fit(label(item.key()),b.width()-6),cx,b.top()+40,owned?TEXT:MUTED);
            if (!owned) centered(g,"● "+item.cost(),cx,b.top()+50,GOLD);
            bottom=b.bottom();
        }
        return bottom;
    }

    private int backgrounds(GuiGraphicsExtractor g,int mx,int my,ProfileTextures textures) {
        int bottom=0;
        for (int i=0;i<Items.BACKGROUNDS;i++) {
            Box b=bgTile(i);
            Items.Item item=Items.background(i);
            boolean owned=profile.owns(item);
            Looks.background(g,textures,i,bgImage,b.left(),b.top(),b.width(),b.bottom()-b.top());
            if (i==Items.CUSTOM_BACKGROUND && bgImage.isEmpty()) centered(g,"+",b,TEXT);
            if (!owned) { g.fill(b.left(),b.top(),b.right(),b.bottom(),0x80000000); lock(g,(b.left()+b.right())/2-4,b.top()+17); }
            if (bg==i) outline(g,b.left()-1,b.top()-1,b.right()+1,b.bottom()+1,LIGHT);
            else if (b.contains(mx,my)) outline(g,b.left()-1,b.top()-1,b.right()+1,b.bottom()+1,MUTED);
            text(g,label(item.key()),b.left(),b.bottom()+3,bg==i?LIGHT:owned?TEXT:MUTED,owned?b.width():b.width()-34);
            if (!owned) right(g,"● "+item.cost(),b.right(),b.bottom()+3,GOLD);
            bottom=b.bottom()+12;
        }
        return bottom;
    }

    private int themes(GuiGraphicsExtractor g,int mx,int my) {
        int bottom=0;
        for (int i=0;i<Looks.THEMES;i++) {
            Box b=themeTile(i);
            Looks.Theme t=Looks.theme(i);
            boolean active=theme==i;
            g.fill(b.left(),b.top(),b.right(),b.bottom(),active?0xff2a3a4a:b.contains(mx,my)?0xff262b33:0xff20242a);
            if (active) outline(g,b.left(),b.top(),b.right(),b.bottom(),LIGHT);
            int cx=b.left()+18, cy=b.top()+18;
            disc(g,cx,cy,13,t.swatch());
            disc(g,cx-4,cy-4,4,alpha(0xffffff,0x30));
            text(g,label(t.key()),b.left()+38,b.top()+14,active?WHITE:TEXT,b.width()-42);
            bottom=b.bottom();
        }
        return bottom;
    }

    private static void disc(GuiGraphicsExtractor g,int cx,int cy,int r,int color) {
        for (int dy=-r;dy<=r;dy++) {
            int half=(int)Math.round(Math.sqrt(r*r-dy*dy));
            g.fill(cx-half,cy+dy,cx+half,cy+dy+1,color);
        }
    }

    private int badges(GuiGraphicsExtractor g,int mx,int my,MineStats stats) {
        var medals=MineStats.Medal.values();
        int bottom=0;
        for (int i=0;i<7;i++) {
            Box b=badgeTile(i);
            int medal=i-1;
            boolean earned=medal<0 || (stats!=null && stats.earned(medals[medal]));
            g.fill(b.left(),b.top(),b.right(),b.bottom(),badge==medal?0xff2a3a4a:b.contains(mx,my)?0xff262b33:0xff20242a);
            if (badge==medal) outline(g,b.left(),b.top(),b.right(),b.bottom(),LIGHT);
            if (medal>=0) trophy(g,b.left()+5,b.top()+5,earned);
            String name=medal<0?label("noBadge"):label(medals[medal].key);
            text(g,name,b.left()+(medal<0?6:20),b.top()+6,earned?TEXT:MUTED,b.width()-90);
            if (medal>=0 && !earned) right(g,label("notEarned"),b.right()-6,b.top()+6,MUTED);
            bottom=b.bottom();
        }
        if (stats==null) bottom=bottom+6+10*wrap(g,label("openProfile"),138,bottom+6,256,MUTED);
        return bottom;
    }

    private int shop(GuiGraphicsExtractor g,int mx,int my,int medals,ProfileTextures textures) {
        int bottom=0;
        for (int i=0;i<Items.SHOP.length;i++) {
            Items.Item item=Items.SHOP[i];
            Box b=shopTile(i);
            boolean owned=profile.owns(item);
            g.fill(b.left(),b.top(),b.right(),b.bottom(),b.contains(mx,my)?0xff2c3440:0xff22272f);
            if (item.kind()==Items.Kind.FRAME) {
                Looks.avatar(g,textures,avatar,face,b.left()+7,b.top()+9,26);
                Looks.frame(g,item.index(),b.left()+7,b.top()+9,26);
            } else Looks.background(g,textures,item.index(),"",b.left()+4,b.top()+8,34,28);
            int x=b.left()+44, w=b.right()-x-4;
            text(g,label(item.key()),x,b.top()+6,WHITE,w);
            text(g,label(item.kind()==Items.Kind.FRAME?"kindFrame":"kindBackground"),x,b.top()+17,MUTED,w);
            if (owned) text(g,"✔ "+label("ownedItem"),x,b.top()+30,GREEN,w);
            else text(g,"● "+item.cost(),x,b.top()+30,profile.points(medals)>=item.cost()?GOLD:RED,w);
            bottom=b.bottom();
        }
        return bottom;
    }
}
