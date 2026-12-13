package pixelpc.client.apps.minecord;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import pixelpc.MineProfile;

public final class ProfileTextures {
    private final Map<String,Identifier> textures=new LinkedHashMap<>(32,.75f,true);
    private static int next;

    public void draw(GuiGraphicsExtractor g,String pixels,int x,int y,int w,int h) {
        if (pixels.isEmpty()) return;
        var key=textures.get(pixels);
        if (key==null) {
            byte[] data=Base64.getDecoder().decode(pixels);
            int width=data.length/(2*MineProfile.HEIGHT);
            var image=new NativeImage(width,MineProfile.HEIGHT,false);
            for (int j=0;j<MineProfile.HEIGHT;j++) for (int i=0;i<width;i++)
                image.setPixel(i,j,ProfileImages.argb(data,j*width+i));
            key=Identifier.fromNamespaceAndPath("pixelpc","profile/"+next++);
            Minecraft.getInstance().getTextureManager().register(key,new DynamicTexture(()->"Minecord",image));
            textures.put(pixels,key);
        }
        g.blit(RenderPipelines.GUI_TEXTURED,key,x,y,0f,0f,w,h,w,h);
    }

    public void trim(int limit) {
        var it=textures.values().iterator();
        while (textures.size()>limit) {
            Minecraft.getInstance().getTextureManager().release(it.next());
            it.remove();
        }
    }
}
