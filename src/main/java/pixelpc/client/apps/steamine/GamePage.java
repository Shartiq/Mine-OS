package pixelpc.client.apps.steamine;

import static pixelpc.client.apps.steamine.Ui.*;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import pixelpc.steamine.Profile;
import pixelpc.steamine.Wire;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import pixelpc.client.apps.mine.MineStats.Medal;

// Store page of one game, laid out like a store app page: media and summary, purchase box,
// "About this game", system requirements, features, achievements, details and user reviews.
// Every clickable box has a fixed page position so clicks work without a font.
final class GamePage {
    static final Box VIEW=new Box(6,44,418,200);
    static final Box BACK=new Box(12,48,70,58), STAR=new Box(12,250,112,265), MEDALS=new Box(116,250,216,265),
        BUY=new Box(296,294,406,310), OWNED=new Box(16,294,150,310), ALL_MEDALS=new Box(374,414,406,436),
        REVIEW=new Box(16,628,406,643), UP=new Box(16,648,120,663), DOWN=new Box(124,648,240,663),
        POST=new Box(316,648,406,663);
    private static final int ABOUT=330, REQS=414, SIDE=330, REVIEWS=570;
    private static final DateTimeFormatter WHEN=DateTimeFormatter.ofPattern("dd.MM.yyyy").withZone(ZoneId.systemDefault());

    private final App app;
    final Catalog.Entry game;
    final Scroll scroll=new Scroll();
    List<Profile.Review> reviews=List.of();
    String draft="";
    boolean writing;
    int vote;           // 1 recommend, -1 not recommend, 0 not chosen
    String message="";

    GamePage(App app,Catalog.Entry game) {
        this.app=app;
        this.game=game;
    }

    private boolean posting;

    void reload() { app.send("reviews",Wire.msg().put("game",game.id())); }

    // Reviews from the server. After our own post, also confirms it.
    void update(List<Profile.Review> list) {
        reviews=list;
        if (posting) {
            posting=false;
            draft="";
            vote=0;
            writing=false;
            message="reviewPosted";
        }
    }

    int reviewsTop() { return REVIEWS; }
    boolean canReview() { return app.owns(game); }

    // ---------------------------------------------------------------- input

    // Returns false when the page should close.
    boolean click(double x,double y) {
        boolean typing=writing;
        writing=false;
        if (!VIEW.contains(x,y)) return true;
        double py=scroll.page(y);
        if (BACK.contains(x,py)) return false;
        if (STAR.contains(x,py)) app.toggleFavorite(game);
        else if (game.medals() && (MEDALS.contains(x,py) || ALL_MEDALS.contains(x,py))) app.page(App.PROFILE_TAB);
        else if (!app.owns(game) && BUY.contains(x,py)) app.buyFlow(game);
        else if (app.owns(game) && OWNED.contains(x,py)) app.buyFlow(game);
        else if (canReview()) {
            if (REVIEW.contains(x,py)) writing=true;
            else if (UP.contains(x,py)) { vote=1; writing=typing; }
            else if (DOWN.contains(x,py)) { vote=-1; writing=typing; }
            else if (POST.contains(x,py)) post();
        }
        return true;
    }

    void post() {
        if (vote==0) { message="reviewVote"; return; }
        if (draft.isBlank()) { message="reviewEmpty"; return; }
        posting=true;
        app.send("review",Wire.msg().put("game",game.id()).put("positive",vote>0?"1":"0").put("text",draft));
    }

    boolean type(String input) {
        if (!writing) return false;
        int space=Profile.REVIEW-draft.codePointCount(0,draft.length());
        StringBuilder text=new StringBuilder(draft);
        input.codePoints().filter(cp->!Character.isISOControl(cp) && cp!='§').limit(Math.max(0,space)).forEach(text::appendCodePoint);
        draft=text.toString();
        return true;
    }

    boolean key(int key) {
        if (!writing) return false;
        switch (key) {
            case 259 -> { if (!draft.isEmpty()) draft=draft.substring(0,draft.offsetByCodePoints(draft.length(),-1)); }
            case 256 -> writing=false;
            case 257, 335 -> post();
            default -> {}
        }
        return true;
    }

    // ---------------------------------------------------------------- summary

    // Key for the review score label and its colour.
    String summaryKey() {
        if (reviews.isEmpty()) return "scoreNone";
        long up=reviews.stream().filter(Profile.Review::positive).count();
        int percent=(int)(up*100/reviews.size());
        return percent>=80?"scoreVeryPositive":percent>=70?"scorePositive":percent>=40?"scoreMixed":"scoreNegative";
    }

    static int summaryColor(String key) {
        return switch (key) {
            case "scoreVeryPositive", "scorePositive" -> LIGHT;
            case "scoreMixed" -> 0xffb9a074;
            case "scoreNegative" -> 0xffa34c25;
            default -> MUTED;
        };
    }

    // ---------------------------------------------------------------- drawing

    private static void heading(GuiGraphicsExtractor g,String text,int x,int y,int right) {
        g.text(font(),caps(text),x,y,WHITE,false);
        horizontal(g,x,y+10,right,y+11,0xff3d6c8d,BODY);
    }

    private static void thumb(GuiGraphicsExtractor g,int x,int y,boolean up) {
        g.fill(x,y,x+14,y+14,up?0xff3a5f1a:0xff6b2222);
        int c=up?0xffa4d007:0xffff8a75;
        for (int i=0;i<5;i++) {
            int w=1+i;
            int row=up?y+3+i:y+10-i;
            g.fill(x+7-w,row,x+7+w,row+1,c);
        }
        g.fill(x+6,up?y+8:y+3,x+8,up?y+12:y+6,c);
    }

    void render(GuiGraphicsExtractor g,int mx,int my) {
        vertical(g,6,44,418,200,0xff1f3a52,BODY);
        int py=scroll.mouse(VIEW,mx,my);
        scroll.begin(g,VIEW);

        // Breadcrumb and title.
        String all=label(game.kind()==Catalog.Kind.APP?"programs":"allGames");
        g.text(font(),all,BACK.left(),BACK.top(),BACK.contains(mx,py)?WHITE:MUTED,false);
        g.text(font()," › "+label(game.kind()==Catalog.Kind.GAME?"kindGame":"kindApp")+" › "+game.name(),
            BACK.left()+font().width(all),BACK.top(),MUTED,false);
        scaled(g,game.name(),12,61,1.5f,WHITE,false);

        // Media: large cover on a cave backdrop and four screenshots.
        vertical(g,12,76,262,216,0xff0c1a2b,0xff19324b);
        for (int i=0;i<14;i++) {
            int w=8+(i*17)%30;
            g.fill(12,76+i*10,12+w,86+i*10,0xff1b3550);
            g.fill(262-w,80+i*10,262,90+i*10,0xff18304a);
        }
        Covers.cover(g,game.id(),67,77,1.42f);
        int[][] crops={{-4,-6},{-40,-30},{-8,-48},{-36,-56}};
        for (int i=0;i<4;i++) {
            int x=12+i*63, y=220;
            g.fill(x,y,x+59,y+24,0xff0e1c2b);
            g.enableScissor(x,y,x+59,y+24);
            Covers.cover(g,game.id(),x+crops[i][0],y+crops[i][1],1f);
            g.disableScissor();
            outline(g,x,y,x+59,y+24,i==0?LIGHT:0x40ffffff);
        }

        // Summary column.
        g.fill(268,76,410,128,0xff0f1e32);
        g.enableScissor(268,76,410,128);
        Covers.cover(g,game.id(),268+(142-117)/2,66,1f);
        g.disableScissor();
        String summary=label(game.about()[0]);
        int lines=Math.min(3,Ui.lines(summary,140));
        var split=font().split(net.minecraft.network.chat.FormattedText.of(summary),140);
        for (int i=0;i<lines;i++) g.text(font(),split.get(i),268,133+i*10,TEXT,false);
        String score=summaryKey();
        int y=168;
        g.text(font(),caps(label("reviewsShort"))+":",268,y,MUTED,false);
        text(g,label(score)+(reviews.isEmpty()?"":" ("+reviews.size()+")"),268,y+10,summaryColor(score),142);
        g.text(font(),caps(label("releaseDate"))+":",268,y+24,MUTED,false);
        right(g,game.release(),410,y+24,TEXT);
        g.text(font(),caps(label("developer"))+":",268,y+36,MUTED,false);
        text(g,game.developer(),340,y+36,LIGHT,70);
        g.text(font(),caps(label("publisher"))+":",268,y+48,MUTED,false);
        text(g,game.publisher(),340,y+48,LIGHT,70);
        int tx=268;
        for (String tag:game.tags()) {
            String t=label(tag);
            int w=font().width(t)+8;
            if (tx+w>410) break;
            g.fill(tx,236,tx+w,247,0xff2a475e);
            g.text(font(),t,tx+4,238,LIGHT,false);
            tx+=w+3;
        }

        // Wishlist and achievements buttons.
        boolean star=app.fav(game);
        darkButton(g,STAR,(star?"★ ":"☆ ")+label(star?"unstar":"star"),STAR.contains(mx,py),star?GOLD:LIGHT);
        if (game.medals()) darkButton(g,MEDALS,label("medals")+" ›",MEDALS.contains(mx,py),LIGHT);

        // Purchase box or "in library" banner.
        if (app.owns(game)) {
            g.fill(12,272,410,288,0xff4c6b22);
            String tag="■ "+caps(label("inLibraryTag"));
            int tw=font().width(tag)+6;
            g.fill(14,275,14+tw,285,0xffa4d007);
            g.text(font(),tag,17,277,0xff1b2838,false);
            text(g,label("inLibraryText",game.name()),20+tw,277,0xffd2efa9,386-tw);
            g.fill(12,288,410,316,0xff2a3f52);
            blueButton(g,OWNED,label("view"),OWNED.contains(mx,py));
            if (game.medals()) right(g,label("hoursTotal",hours(app.playTicks())),406,299,TEXT);
            else right(g,label("record")+": "+app.records.getOrDefault(game.id(),"—"),406,299,TEXT);
        } else {
            vertical(g,12,272,410,316,0xff2a475e,0xff1f3346);
            scaled(g,label("buyTitle")+" «"+game.name()+"»",18,278,1.25f,WHITE,false);
            String price=Catalog.price(game.price());
            int pw=font().width(price)+14;
            g.fill(BUY.left()-pw,BUY.top(),BUY.left(),BUY.bottom(),0xff000000);
            centered(g,price,new Box(BUY.left()-pw,BUY.top(),BUY.left(),BUY.bottom()),WHITE);
            greenButton(g,BUY,label(game.price()==0?"add":"confirm"),BUY.contains(mx,py));
            if (!app.missing(game).isEmpty()) text(g,app.missing(game),18,298,0xffffad86,BUY.left()-pw-23);
        }

        // About this game.
        heading(g,label(game.kind()==Catalog.Kind.APP?"aboutProgram":"aboutGame"),12,ABOUT,262);
        String[] about=game.about();
        for (int i=0;i<about.length;i++) text(g,label(about[i]),12,ABOUT+16+i*12,i==0?WHITE:TEXT,250);

        // System requirements.
        if (game.requirements().length>0) {
            heading(g,label("requirements"),12,REQS,262);
            g.fill(12,REQS+15,62,REQS+27,0xff2a475e);
            g.text(font(),"Mine-OS",16,REQS+17,LIGHT,false);
            g.text(font(),caps(label("reqMin"))+":",12,REQS+32,WHITE,false);
            g.text(font(),caps(label("reqRec"))+":",140,REQS+32,WHITE,false);
            var needs=pixelpc.Edition.software(game.id());
            var reqs=game.requirements();
            for (int i=0;i<reqs.length;i++) {
                int ry=REQS+44+i*21;
                String name=caps(label(reqs[i].name()))+":";
                g.text(font(),name,12,ry,MUTED,false);
                String value=needs.value(i);
                boolean ok=app.specs==null || needs.meets(app.specs,i);
                text(g,value.isEmpty()?"—":value,12,ry+10,ok?0xff9fd566:0xffff9276,122);
                g.text(font(),name,140,ry,MUTED,false);
                String recommended=switch(i) {
                    case 0 -> game.kind()==Catalog.Kind.APP?"Pro":"Standard+";
                    case 1 -> "M2+";
                    case 2 -> "16 GB";
                    case 3 -> "G8+";
                    default -> "SSD";
                };
                text(g,recommended,140,ry+10,TEXT,122);
            }
        }

        // Right column: features, achievements, details.
        int sy=SIDE;
        g.fill(268,sy,410,sy+game.features().length*14+4,0x40000000);
        for (int i=0;i<game.features().length;i++) {
            int fy=sy+3+i*14;
            g.fill(272,fy+2,280,fy+10,LIGHT);
            text(g,label(game.features()[i]),284,fy+2,LIGHT,122);
        }
        int ay=sy+game.features().length*14+10;
        g.fill(268,ay,410,ay+48,0x40000000);
        if (game.medals()) {
            g.text(font(),label("steamineMedals"),272,ay+4,TEXT,false);
            for (int i=0;i<4;i++) {
                int x=272+i*25;
                g.fill(x,ay+18,x+22,ay+40,0xff2a3f52);
                Medal m=Medal.values()[i];
                trophy(g,x+6,ay+24,app.snapshot!=null && app.snapshot.earned(m));
            }
            g.fill(ALL_MEDALS.left(),ALL_MEDALS.top(),ALL_MEDALS.right(),ALL_MEDALS.bottom(),ALL_MEDALS.contains(mx,py)?0xff3d5a73:0xff2a3f52);
            centered(g,"+"+(Medal.values().length-4),ALL_MEDALS,TEXT);
        } else {
            g.text(font(),label("record"),272,ay+4,TEXT,false);
            scaled(g,app.records.getOrDefault(game.id(),"—"),272,ay+20,1.5f,GOLD,false);
        }
        int iy=ay+54;
        g.fill(268,iy,410,iy+66,0x40000000);
        String[][] info={{"infoName",game.name()},{"infoGenre",label(game.genre())},{"developer",game.developer()},
            {"publisher",game.publisher()},{"releaseDate",game.release()}};
        for (int i=0;i<info.length;i++) {
            String k=caps(label(info[i][0]))+": ";
            g.text(font(),k,272,iy+4+i*12,MUTED,false);
            text(g,info[i][1],272+font().width(k),iy+4+i*12,i==0?TEXT:LIGHT,134-font().width(k));
        }

        // User reviews.
        int ry=REVIEWS;
        heading(g,label("userReviews")+": "+game.name(),12,ry,410);
        g.fill(12,ry+16,200,ry+48,0xff2a475e);
        centered(g,caps(label("reviewsShort"))+":",106,ry+19,MUTED);
        centered(g,label(score),106,ry+29,summaryColor(score));
        centered(g,label("reviewCount",reviews.size()),106,ry+39,MUTED);
        long up=reviews.stream().filter(Profile.Review::positive).count();
        text(g,label("recommendCount",up,reviews.size()),208,ry+28,TEXT,200);
        int list=ry+56;
        if (canReview()) {
            g.fill(12,ry+54,410,ry+97,0x40000000);
            field(g,REVIEW,draft,label("writeReview"),writing);
            boolean upOn=vote>0, downOn=vote<0;
            g.fill(UP.left(),UP.top(),UP.right(),UP.bottom(),upOn?0xff4c6b22:UP.contains(mx,py)?0xff3d5a73:0xff2a3f52);
            thumb(g,UP.left()+1,UP.top()+1,true);
            text(g,label("recommend"),UP.left()+18,UP.top()+4,upOn?0xffd2efa9:TEXT,UP.width()-20);
            g.fill(DOWN.left(),DOWN.top(),DOWN.right(),DOWN.bottom(),downOn?0xff6b2222:DOWN.contains(mx,py)?0xff3d5a73:0xff2a3f52);
            thumb(g,DOWN.left()+1,DOWN.top()+1,false);
            text(g,label("notRecommend"),DOWN.left()+18,DOWN.top()+4,downOn?0xffffc4b8:TEXT,DOWN.width()-20);
            blueButton(g,POST,label("publish"),POST.contains(mx,py));
            if (!message.isEmpty()) text(g,label(message),244,652,message.equals("reviewPosted")?GREEN:RED,70);
            list=ry+104;
        }
        if (reviews.isEmpty()) {
            text(g,label("noReviews"),12,list,MUTED,398);
            list+=14;
        }
        for (Profile.Review r:reviews) {
            Profile.Card author=app.cardOf(r.author());
            int top=list;
            g.fill(12,top,112,top+44,0x30000000);
            if (author!=null) Looks.avatar(g,app.textures,app.image(author,"av"),author.face(),16,top+4,16);
            else g.fill(16,top+4,32,top+20,0xff3a404c);
            text(g,author!=null?author.display():r.author(),36,top+5,LIGHT,74);
            int x=116;
            g.fill(x,top,410,top+20,0x50000000);
            thumb(g,x+3,top+3,r.positive());
            g.text(font(),label(r.positive()?"recommend":"notRecommend"),x+21,top+2,WHITE,false);
            g.text(font(),label("playedAtReview",hours(r.play())),x+21,top+11,MUTED,false);
            text(g,caps(label("posted"))+": "+WHEN.format(Instant.ofEpochSecond(r.time())),x+4,top+24,MUTED,290);
            int n=wrap(g,r.text(),x+4,top+36,288,TEXT);
            list=top+Math.max(48,40+n*10)+6;
        }
        scroll.end(g,VIEW,list+6);
    }
}
