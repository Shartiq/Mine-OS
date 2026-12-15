package pixelpc.client.apps.mine;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Locale;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

final class MinePanel {
    private static final int INK=0xff111726, WHITE=0xfff5f6ff, GREY=0xffadbbd2, GOLD=0xffffce60, MINT=0xff62f4ca;
    private static final int[] ORES={0xffa1acbb,0xfff19069,GOLD,0xff54edef,0xffc694ff};
    private static final String[] ROCK={"iron","copper","gold","diamond","amethyst"};
    private static final String[] TOOLS={"pick","cart","drill","rig"};
    private static final String[] UNITS={"","K","M","B","T","Q"};
    private final Minecraft mc;
    private final Font font;
    private final Path path;
    private Mine game;
    private MedalNotices medals;
    private int ticks, hit, notice, confirm, bought=-1, glow;
    private long lastHit, offline;
    private boolean failed;
    private int restoredTicks;

    MinePanel(Minecraft client) {
        mc=client;
        font=mc.font;
        path=FabricLoader.getInstance().getConfigDir().resolve("mine-os-shaft.properties");
    }

    MineStats stats() {
        if (game!=null) return game.stats();
        try { return Mine.load(path,System.currentTimeMillis()).stats(); }
        catch (IOException e) { return null; }
    }

    String exportSave() throws IOException {
        return (game!=null?game:Mine.load(path,System.currentTimeMillis())).exportSave();
    }

    void importSave(String text) throws IOException {
        long now=System.currentTimeMillis();
        Mine incoming=Mine.importSave(text,now);
        Mine previous=game!=null?game:Mine.load(path,now);
        previous.save(path.resolveSibling("mine-before-cloud-"+now+".properties"));
        incoming.save(path);
        game=incoming;
        medals=new MedalNotices(game.stats());
        confirm=hit=notice=glow=0;
        restoredTicks=80;
        failed=false;
    }

    void open() {
        long now=System.currentTimeMillis();
        try {
            if (game==null) {
                game=Mine.load(path,now);
                if (game.recovered()) restoredTicks=80;
                medals=new MedalNotices(game.stats());
            }
            offline=game.advance(now);
            medals.update(game.stats());
            notice=offline>0?70:0;
            confirm=hit=0;
            save();
        } catch (IOException e) { failed=true; }
    }

    void save() {
        if (game==null) return;
        medals.update(game.stats());
        try { game.save(path); failed=false; }
        catch (IOException e) { failed=true; }
    }

    void tick(boolean visible) {
        if (game==null) return;
        ticks++;
        medals.tick(visible);
        game.advance(System.currentTimeMillis());
        if (hit>0) hit--;
        if (notice>0 && visible) notice--;
        else if (visible && restoredTicks>0 && confirm==0) restoredTicks--;
        if (confirm>0) confirm--;
        if (glow>0) glow--;
        if (medals.update(game.stats()) || ticks%200==0) save();
    }

    private static String tr(String key) { return Component.translatable("gui.pixelpc.mine."+key).getString(); }

    private static String number(long value) {
        if (value<1000) return Long.toString(value);
        double n=value;
        int i=0;
        while (n>=999.95 && i<UNITS.length-1) { n/=1000; i++; }
        return String.format(Locale.ROOT,"%.1f%s",n,UNITS[i]);
    }

    private void sound(float pitch) {
        mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_CHIME.value(),pitch,0.23F));
    }

    void click(double x,double y) {
        if (game==null) return;
        game.advance(System.currentTimeMillis());
        if (x>=69 && x<178 && y>=49 && y<178) {
            int layer=game.layer();
            lastHit=game.strike();
            if (medals.update(game.stats())) save();
            notice=confirm=0;
            hit=12;
            if (game.layer()!=layer || game.streak()==0) sound(1.6F);
            else mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.STONE_HIT,1.3F,0.18F));
        } else if (x>=182 && x<307 && y>=49 && y<177 && (y-49)%32<29) {
            confirm=0;
            int i=(int)(y-49)/32;
            if (game.buy(i)) {
                bought=i;
                glow=6;
                sound(1.1F);
                save();
            }
        } else if (x>=69 && x<307 && y>=182 && y<207 && game.total()>=game.goal() && game.shaft()<Mine.MAX_SHAFT) {
            notice=0;
            if (confirm==0) confirm=80;
            else if (game.descend()) {
                confirm=notice=hit=0;
                sound(1.9F);
                save();
            }
        }
    }

    private void centered(GuiGraphicsExtractor g,String text,int cx,int y,int max,int color) {
        String value=font.plainSubstrByWidth(text,max);
        g.text(font,value,cx-font.width(value)/2,y,color,false);
    }

    static void icon(GuiGraphicsExtractor g,int x,int y) {
        g.fill(x,y,x+22,y+21,0xff192438);
        for(int i=0;i<7;i++) g.fill(x+3+i*2,y+15-i*2,x+6+i*2,y+19-i*2,0xffc48755);
        g.fill(x+6,y+3,x+16,y+6,MINT);
        g.fill(x+13,y+5,x+18,y+9,0xffa6ffed);
        g.fill(x+16,y+8,x+19,y+15,MINT);
    }

    // Pixel-art cross section of the shaft with timber supports and a hanging lantern.
    private void cavern(GuiGraphicsExtractor g,int color,boolean hover) {
        g.fill(69,49,178,178,0xff202c42);
        for(int i=0;i<8;i++) {
            int y=51+i*14;
            g.fill(70,y,177,y+13,i%2==0?0xff152039:0xff19253b);
            for(int x=77+(i%2)*13;x<174;x+=29) g.fill(x,y,x+2,y+13,0xff233249);
        }
        for(int x:new int[]{73,167}) {
            g.fill(x,53,x+7,149,0xff6e443a);
            g.fill(x,53,x+2,149,0xffa66b44);
            for(int y=65;y<149;y+=37) g.fill(x-1,y,x+8,y+4,0xff435165);
        }
        g.fill(70,51,177,58,0xff996044);
        g.fill(70,51,177,53,0xffcb9357);
        g.fill(85,58,87,68,0xff8191a2);
        g.fill(82,66,90,76,0xffd78235);
        g.fill(83,68,89,74,ticks%30<23?GOLD:WHITE);
        g.fill(94,137,153,142,0xff0b1223);
        int x=99, y=85+(hit>8?3:0)+(int)Math.round(Math.sin(ticks*.1)*1.5);
        g.fill(x-2,y-2,x+50,y+50,hover?color:INK);
        g.fill(x,y,x+48,y+48,0xff536480);
        g.fill(x,y,x+48,y+4,0xff94a1b8);
        g.fill(x+44,y+4,x+48,y+48,0xff394760);
        g.fill(x,y+44,x+48,y+48,0xff36425b);
        for(int i=0;i<7;i++) {
            int u=x+5+(i*17)%33,v=y+6+(i*11)%31;
            g.fill(u-2,v,u+6,v+7,0xff273750);
            g.fill(u,v,u+6,v+5,color);
            g.fill(u,v,u+3,v+2,WHITE);
        }
        if (hit>0) {
            int t=12-hit;
            for(int i=0;i<6;i++) {
                int u=123+(i%2==0?1:-1)*(24+t*(1+i%3)/2);
                int v=99+i*5-t*2+t*t/6;
                g.fill(u,v,u+3,v+3,color);
            }
            centered(g,"+"+number(lastHit),123,76-t,82,game.streak()==0?GOLD:WHITE);
        } else centered(g,tr(ROCK[game.layer()]),125,65,65,color);
        for(int i=0;i<10;i++) g.fill(74+10*i,150,82+10*i,154,i<game.streak()?GOLD:0xff46526d);
        g.fill(69,157,178,178,hover?0xff287675:0xff234953);
        centered(g,tr("dig")+" +"+number(game.perClick()*(game.streak()==9?5:1)),123,163,105,MINT);
    }

    void render(GuiGraphicsExtractor g,int mx,int my) {
        g.fill(64,25,311,211,INK);
        if (game==null) { centered(g,tr("error"),187,105,232,WHITE); return; }
        g.fill(69,29,307,45,0xff202c43);
        g.fill(74,33,82,41,GOLD);
        g.fill(75,34,79,36,WHITE);
        g.text(font,number(game.balance()),87,33,GOLD,false);
        var medal=medals.current();
        if (medal==null) {
            centered(g,"+"+number(game.perSecond())+"/s",185,33,85,MINT);
            centered(g,"x"+number(game.multiplier()),270,33,70,WHITE);
        } else {
            // Reserve the balance and leave all clickable areas unobstructed.
            g.fill(142,29,307,45,0xff153e40);
            g.fill(147,32,156,37,GOLD);
            g.fill(149,37,154,39,GOLD);
            g.fill(151,39,152,41,GOLD);
            g.fill(148,41,155,42,GOLD);
            String name=Component.translatable("gui.pixelpc.steamine."+medal.key).getString();
            centered(g,name,231,33,143,MINT);
            g.fill(142,43,142+165*medals.remaining()/MedalNotices.DURATION,45,GOLD);
        }
        cavern(g,ORES[game.layer()],mx>=69 && mx<178 && my>=49 && my<178);
        for(int i=0;i<4;i++) {
            int y=49+32*i;
            boolean hover=mx>=182 && mx<307 && my>=y && my<y+29;
            boolean full=game.level(i)>=Mine.MAX_LEVEL;
            boolean can=!full && game.balance()>=game.price(i);
            g.fill(182,y,307,y+29,glow>0 && bought==i?0xff337769:hover?0xff324361:0xff212e45);
            g.fill(182,y,185,y+29,can?MINT:0xff475474);
            g.text(font,font.plainSubstrByWidth(tr(TOOLS[i]),82),190,y+5,WHITE,false);
            g.text(font,"Lv"+game.level(i),276,y+5,GREY,false);
            String price=full?"MAX":number(game.price(i));
            String gain=full?"":"+"+number(game.gain(i))+(i==0?"":"/s");
            g.text(font,gain,190,y+17,MINT,false);
            g.text(font,price,302-font.width(price),y+17,can?GOLD:GREY,false);
        }
        boolean ready=game.total()>=game.goal() && game.shaft()<Mine.MAX_SHAFT;
        g.fill(69,182,307,207,ready?0xff51438b:0xff222e47);
        int progress=(int)(238*Math.min(1,game.total()/(double)game.goal()));
        g.fill(69,204,69+progress,207,ready?GOLD:0xff8871ff);
        String status=tr("shaft")+" "+(game.shaft()+1)+"    "+number(game.total())+" / "+number(game.goal());
        if (game.shaft()==Mine.MAX_SHAFT) status=tr("max");
        if (ready) status=tr(confirm>0?"confirm":"next");
        if (notice>0) status=tr("offline")+" +"+number(offline);
        if (restoredTicks>0 && notice==0 && confirm==0) status=tr("restored");
        if (failed) status=tr("error");
        centered(g,status,188,189,230,failed?0xffff9087:WHITE);
    }
}
