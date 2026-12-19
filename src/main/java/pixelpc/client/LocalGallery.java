package pixelpc.client;

import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

// Files are chosen explicitly and never stored on MineDisk or sent to the server.
final class LocalGallery {
    private static final Identifier KEY=Identifier.fromNamespaceAndPath("pixelpc","local/gallery");
    private List<Path> files=List.of();
    private CompletableFuture<List<Path>> picker;
    private CompletableFuture<BufferedImage> pending;
    private int index,w,h;
    boolean open;
    private boolean failed,applied;

    private boolean busy() { return picker!=null || pending!=null; }
    private String tr(String key) { return Component.translatable("gui.pixelpc.fs."+key).getString(); }
    void step(int delta) {
        if (files.isEmpty() || busy()) return;
        index=Math.floorMod(index+delta,files.size());
        var path=files.get(index);
        applied=failed=false;
        pending=CompletableFuture.supplyAsync(()->{
            try { return WallpaperImage.read(path,false); }
            catch (java.io.IOException ex) { throw new CompletionException(ex); }
        });
    }
    void tick() {
        if (!open) return;
        try {
            if (picker!=null && picker.isDone()) {
                var paths=picker.join();
                picker=null;
                if (paths==null) return;
                files=paths;
                applied=failed=false;
                index=0;
                step(0);
            }
            if (pending!=null && pending.isDone()) {
                var image=pending.join();
                pending=null;
                CustomWallpaper.upload(KEY,image);
                w=image.getWidth();
                h=image.getHeight();
            }
        } catch (CompletionException | java.nio.file.InvalidPathException bad) {
            picker=null;
            pending=null;
            failed=true;
        }
    }
    void close() {
        if (w>0) Minecraft.getInstance().getTextureManager().release(KEY);
        w=h=index=0;
        picker=null;
        pending=null;
        files=List.of();
        open=failed=applied=false;
    }
    boolean click(int x,int y,DesktopPreferences prefs,CustomWallpaper photo) {
        if (x>=389 && x<410 && y>=9 && y<27) return true;
        if (busy()) return false;
        if (x>=15 && x<134 && y>=35 && y<55 && !photo.busy()) {
            boolean folder=x>=75;
            picker=CompletableFuture.supplyAsync(()->{
                String choice=folder?CustomWallpaper.chooseFolder():CustomWallpaper.choose(true);
                if (choice==null || choice.isBlank()) return null;
                if (!folder) return java.util.Arrays.stream(choice.split("\\|")).map(Path::of).toList();
                try { return WallpaperImage.folder(Path.of(choice)); }
                catch (java.io.IOException bad) { throw new CompletionException(bad); }
            });
        }
        if (y>=61 && y<201 && x>=15 && x<134) {
            int next=index/7*7+(y-61)/20;
            if (next<files.size()) step(next-index);
        }
        if (y>=187 && y<207) {
            if (x>=144 && x<168) step(-1);
            if (x>=170 && x<194) step(1);
            if (x>=279 && x<409 && w>0 && !failed && !photo.busy()) {
                photo.load(prefs,true,files.get(index));
                applied=true;
            }
        }
        return false;
    }
    void draw(GuiGraphicsExtractor g,Font font,DesktopPreferences prefs,int mx,int my,CustomWallpaper photo) {
        g.nextStratum();
        g.fill(8,5,416,213,0xff141c2f);
        g.fill(8,5,416,30,0xff23324f);
        g.text(font,tr("pictures"),16,14,prefs.color(),false);
        g.text(font,"x",396,14,0xffffffff,false);
        g.fill(15,35,134,55,0xff354e81);
        g.text(font,tr("pickImages"),21,41,0xffffffff,false);
        g.fill(74,35,134,55,0xff285853);
        g.text(font,tr("pickFolder"),80,41,0xffffffff,false);
        g.fill(144,35,409,182,0xff090e19);
        for (int i=index/7*7;i<Math.min(files.size(),index/7*7+7);i++) {
            int y=61+i%7*20;
            g.fill(15,y,134,y+18,i==index?0xff395a91:mx>=15 && mx<134 && my>=y && my<y+18?0xff304366:0xff202c45);
            g.text(font,font.plainSubstrByWidth(files.get(i).getFileName().toString(),108),20,y+5,0xffe1edff,false);
        }
        if (busy() || failed || files.isEmpty() || w==0) {
            String msg=busy()?"...":tr(failed?"photoError":"localImages");
            g.text(font,msg,276-font.width(msg)/2,104,failed?0xffff9fa1:0xffafbfdf,false);
        } else {
            double scale=Math.min(265.0/w,147.0/h);
            int dx=Math.max(1,(int)(w*scale)),dy=Math.max(1,(int)(h*scale));
            g.blit(RenderPipelines.GUI_TEXTURED,KEY,144+(265-dx)/2,35+(147-dy)/2,0f,0f,dx,dy,dx,dy);
        }
        if (files.isEmpty()) return;
        for (int i=0;i<2;i++) {
            int left=144+26*i;
            g.fill(left,187,left+24,207,0xff314160);
            g.text(font,i==0?"<":">",left+9,193,0xffffffff,false);
        }
        g.text(font,(index+1)+" / "+files.size(),201,193,0xffceddf6,false);
        if (!failed && !busy()) {
            g.fill(279,187,409,207,prefs.color());
            String caption=applied && photo.busy()?"...":tr(applied && !photo.failed && !prefs.saveFailed?"wallSet":"asWall");
            g.text(font,caption,344-font.width(caption)/2,193,0xff101c32,false);
            if (applied && (photo.failed || prefs.saveFailed)) g.text(font,tr("photoError"),146,14,0xffffaa99,false);
        }
    }
}
