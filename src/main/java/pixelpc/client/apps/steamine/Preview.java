package pixelpc.client.apps.steamine;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import pixelpc.client.DesktopApp;
import pixelpc.client.apps.mine.MineStats;

// Automatic screenshot tour of Steamine, started with -Dpixelpc.preview=<folder>.
// Draws the app inside a monitor frame like the desktop, walks through the pages,
// writes one PNG per step and closes the game. Uses its own data folder.
public final class Preview extends Screen {
    private static final int W=424, H=240;
    private record Step(String name,Runnable action,BooleanSupplier ready,int frames) {}

    private final Path out, data;
    private final App app;
    private final List<Step> steps=new ArrayList<>();
    private final List<String> written=new ArrayList<>();
    private int index=-1, wait, timeout, frames, shownAt;
    private boolean capturing;

    public static boolean enabled() { return System.getProperty("pixelpc.preview")!=null; }

    public Preview() {
        super(Component.literal("Steamine preview"));
        out=Path.of(System.getProperty("pixelpc.preview")).toAbsolutePath();
        data=out.resolve("data");
        UUID device=UUID.nameUUIDFromBytes("preview-device".getBytes());
        app=new App(new DesktopApp.Context(Minecraft.getInstance(),BlockPos.ZERO,device,device));
        app.useRoot(data);
        app.bindMine(()->{},()->new MineStats(150,12345,4,1),()->false);
        try { seed(device); } catch (Exception e) { throw new IllegalStateException("Preview data",e); }
        script();
    }

    private static void clean(Path dir) throws IOException {
        if (!Files.isDirectory(dir)) return;
        try (var files=Files.walk(dir)) {
            for (Path p:files.sorted(java.util.Comparator.reverseOrder()).toList()) if (!p.equals(dir)) Files.delete(p);
        }
    }

    // A second player with a decorated profile and a comment for the first one.
    private void seed(UUID device) throws Exception {
        // Only the preview's own account folder is reset; screenshots are replaced one by one.
        Files.createDirectories(data);
        clean(data);
        Profile friend=Profile.access(data,device,"Friend","654321",true);
        friend.purchase();
        friend.addPlay(72000L*3);
        friend.buy(Looks.frame(3),4);
        friend.customize(new Profile.Look("Кирка","Люблю копать алмазы","",4,3,1,"",2,0));
        Profile.access(data,device,"Preview","123456",true);
        friend.review(data,"mine",true,"Залипательный кликер: начал на пять минут, очнулся через три часа. Улучшения ощущаются, спуски радуют.");
        Profile.comment(data,"Preview","Friend","Привет! Заходи в Шахту, там уже 13 уровней. Длинный комментарий проверяет перенос строк.");
    }

    private void add(String name,Runnable action) { steps.add(new Step(name,action,()->true,6)); }

    private void script() {
        add("01-login",()->{});
        steps.add(new Step("02-store",()->{
            app.click(192,74); app.type("Preview");
            app.click(192,105); app.type("123456");
            app.click(222,170);
        },app::signedIn,8));
        add("03-details",()->app.click(100,120));
        add("04-confirm",()->{ app.click(30,53); app.click(330,185); });
        add("05-library-download",()->{ app.click(250,135); app.click(150,136); for (int i=0;i<40;i++) app.tick(true); });
        steps.add(new Step("06-library",()->{},()->!app.downloading(),6));
        add("07-profile-top",()->{
            try {
                Profile me=app.profile();
                me.addPlay(72000L*2+36000);
                me.buy(Looks.frame(2),4);
                me.buy(Looks.background(3),4);
                me.customize(new Profile.Look("Loudnessy","Копаю руду и собираю кубки","",0,2,3,"",0,3));
                Profile.comment(data,"Preview","Preview","Спасибо, уже играю!");
                me.review(data,"mine",true,"Лучший кликер на Mine-OS!");
            } catch (Exception e) { throw new IllegalStateException(e); }
            app.click(240,30);
        });
        add("08-profile-middle",()->app.pageScroll().offset=150);
        add("09-profile-bottom",()->app.pageScroll().offset=100000);
        add("10-community",()->app.click(190,30));
        add("11-friend-profile",()->app.click(120,78));
        add("12-friend-bottom",()->app.pageScroll().offset=100000);
        add("13-edit-basic",()->{ app.click(240,30); app.click(300,88); });
        String[] sections={"14-edit-avatar","15-edit-frame","16-edit-background","17-edit-theme","18-edit-badge"};
        for (int i=0;i<sections.length;i++) {
            int y=Editor.section(i+1).top()+5;
            add(sections[i],()->app.click(60,y));
        }
        add("19-edit-background-scrolled",()->{ app.click(60,Editor.section(3).top()+5); app.editor().scroll.offset=1000; });
        add("20-shop",()->app.click(80,184));
        add("21-shop-scrolled",()->app.editor().scroll.offset=1000);
        add("22-account-menu",()->app.click(350,32));
        add("23-game-top",()->{ app.click(0,0); app.click(40,30); app.click(100,120); });
        int[][] game={{24,190},{25,290},{26,400},{27,520},{28,100000}};
        String[] names={"purchase","about","requirements","reviews","reviews-list"};
        for (int i=0;i<game.length;i++) {
            int offset=game[i][1];
            add(game[i][0]+"-game-"+names[i],()->app.game.scroll.offset=offset);
        }
        add("29-profile-games",()->{ app.click(240,30); app.openSub(ProfilePages.GAMES,0); });
        add("30-profile-inventory",()->{ app.click(240,30); app.openSub(ProfilePages.INVENTORY,1); });
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void tick() {
        app.tick(true);
        if (capturing) return;
        if (index>=0 && wait>0) { wait--; return; }
        if (index>=0 && wait==0) {
            Step step=steps.get(index);
            if (!step.ready().getAsBoolean() && ++timeout<400) return;
            // A hidden window draws slowly: wait for frames painted after the step finished.
            if (shownAt<0) shownAt=frames;
            if (frames-shownAt<3 && ++timeout<600) return;
            capture(step.name());
            return;
        }
        next();
    }

    private void next() {
        index++;
        if (index>=steps.size()) { finish(); return; }
        Step step=steps.get(index);
        timeout=0;
        shownAt=-1;
        try { step.action().run(); }
        catch (RuntimeException e) { written.add(step.name()+" FAILED: "+e); }
        wait=step.frames();
    }

    private void capture(String name) {
        capturing=true;
        Path file=out.resolve(name+".png");
        Screenshot.takeScreenshot(minecraft.getMainRenderTarget(),(NativeImage image)->{
            try (image) {
                image.writeToFile(file);
                written.add(name+".png");
            } catch (IOException e) { written.add(name+" FAILED: "+e); }
            capturing=false;
            next();
        });
    }

    private void finish() {
        try { Files.write(out.resolve("done.txt"),written); } catch (IOException ignored) {}
        minecraft.stop();
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g,int mx,int my,float dt) {
        g.fill(0,0,width,height,0xff0b0f18);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g,int mx,int my,float dt) {
        frames++;
        float s=Math.min(width/(W+12f),height/(H+12f));
        g.pose().pushMatrix();
        g.pose().translate((width-W*s)/2,(height-H*s)/2).scale(s,s);
        g.fill(-5,-5,W+5,H+6,0xff252933);
        g.fill(-4,-4,W+4,H+4,0xff545967);
        g.fill(-2,-2,W+2,H+2,0xff111521);
        g.fill(0,0,W,H,0xff1d2a44);
        int l=app.window().left, r=app.window().right;
        g.fill(l,4,r,216,0xff121624);
        g.pose().pushMatrix();
        g.pose().translate(l+12,7);
        g.pose().scale(.52f,.52f);
        app.icon(g);
        g.pose().popMatrix();
        g.text(font,app.title(),l+24,9,0xffffffff,false);
        g.fill(r-34,14,r-26,15,0xffbac3dd);
        g.text(font,"x",r-13,8,0xffffffff,false);
        g.fill(l+2,21,r-2,214,app.background());
        app.render(g,-1,-1);
        g.fill(0,H-20,W,H,0xff161b2b);
        g.text(font,"Steamine preview",8,H-14,0xff8f98a0,false);
        g.pose().popMatrix();
    }
}
