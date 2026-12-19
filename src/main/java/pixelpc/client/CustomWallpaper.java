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
    static synchronized String chooseFolder() {
        return TinyFileDialogs.tinyfd_selectFolderDialog("Mine-OS - PNG / JPEG","");
    }
    static synchronized String choose(boolean multiple) {
        try (var stack=MemoryStack.stackPush()) {
            var filters=stack.pointers(stack.UTF8("*.png"),stack.UTF8("*.jpg"),stack.UTF8("*.jpeg"));
            return TinyFileDialogs.tinyfd_openFileDialog("Mine-OS - PNG / JPEG","",filters,"PNG / JPEG",multiple);
        }
    }
    void load(DesktopPreferences prefs,boolean pick) {
        load(prefs,pick,null);
    }
    void load(DesktopPreferences prefs,boolean pick,Path selected) {
        if (busy()) return;
        failed=false;
        var cache=prefs.imagePath();
        pending=CompletableFuture.supplyAsync(()->{
            try {
                Path source=selected;
                if (!pick) source=cache;
                else if (source==null) {
                    String choice=choose(false);
                    if (choice!=null) source=Path.of(choice);
                }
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
            upload(KEY,image);
            loaded=true;
            if (!prefs.custom) { prefs.custom=true; prefs.save(); }
        } catch (CompletionException ex) {
            failed=true;
            if (!loaded && prefs.custom) { prefs.custom=false; prefs.save(); }
        } finally { pending=null; }
    }
    static void upload(Identifier key,BufferedImage image) {
        int w=image.getWidth(),h=image.getHeight();
        var pixels=new NativeImage(w,h,false);
        for (int y=0;y<h;y++) for (int x=0;x<w;x++) pixels.setPixel(x,y,image.getRGB(x,y));
        Minecraft.getInstance().getTextureManager().register(key,new DynamicTexture(()->"Mine-OS image",pixels));
    }
    void close() {
        pending=null;
        if (loaded) Minecraft.getInstance().getTextureManager().release(KEY);
        loaded=failed=false;
    }
}
