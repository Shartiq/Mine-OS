package pixelpc.client;

import com.mojang.blaze3d.platform.NativeImage;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;

final class CustomWallpaper {
    private static final Identifier KEY=Identifier.fromNamespaceAndPath("pixelpc","local/wallpaper");
    private CompletableFuture<BufferedImage> pending;
    private boolean loaded;
    boolean failed;

    Identifier background(Identifier fallback,DesktopPreferences prefs) {
        return loaded && prefs.custom?KEY:fallback;
    }
    boolean busy() { return pending!=null; }
    private static Path choose() {
        try (var stack=MemoryStack.stackPush()) {
            var filters=stack.pointers(stack.UTF8("*.png"),stack.UTF8("*.jpg"),stack.UTF8("*.jpeg"));
            String path=TinyFileDialogs.tinyfd_openFileDialog("Mine-OS - Wallpaper","",filters,"PNG / JPEG",false);
            return path==null?null:Path.of(path);
        }
    }
    void load(DesktopPreferences prefs,boolean pick) {
        if (busy()) return;
        failed=false;
        var cache=prefs.imagePath();
        pending=CompletableFuture.supplyAsync(()->{
            try {
                Path source=pick?choose():cache;
                if (source==null) return null;
                var image=WallpaperImage.read(source);
                if (pick) WallpaperImage.save(image,cache);
                return image;
            } catch (IOException e) { throw new CompletionException(e); }
        });
    }
    void tick(DesktopPreferences prefs) {
        if (!busy() || !pending.isDone()) return;
        try {
            var image=pending.join();
            if (image==null) return;
            int w=image.getWidth(),h=image.getHeight();
            var pixels=new NativeImage(w,h,false);
            for (int y=0;y<h;y++) for (int x=0;x<w;x++) pixels.setPixel(x,y,image.getRGB(x,y));
            Minecraft.getInstance().getTextureManager().register(KEY,new DynamicTexture(()->"Mine-OS wallpaper",pixels));
            loaded=true;
            if (!prefs.custom) { prefs.custom=true; prefs.save(); }
        } catch (CompletionException ex) {
            failed=true;
            if (!loaded && prefs.custom) { prefs.custom=false; prefs.save(); }
        } finally { pending=null; }
    }
    void close() {
        pending=null;
        if (loaded) Minecraft.getInstance().getTextureManager().release(KEY);
        loaded=failed=false;
    }
}
