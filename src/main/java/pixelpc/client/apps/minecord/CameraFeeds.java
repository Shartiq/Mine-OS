package pixelpc.client.apps.minecord;

import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import pixelpc.VideoFrame;

final class CameraFeeds {
    private final Minecraft mc;
    private final Map<UUID,Feed> streams=new LinkedHashMap<>();
    private boolean hidden;
    private UUID pinned;

    CameraFeeds(Minecraft mc) { this.mc=mc; }

    private final class Feed {
        final Identifier texture;
        DynamicTexture image;
        byte[] latest;
        int expires;
        Feed(UUID player) {
            texture=Identifier.fromNamespaceAndPath("pixelpc","call/"+player);
        }
        void draw(GuiGraphicsExtractor g,int x,int y,int w,int h) {
            if (image==null) {
                image=new DynamicTexture("Minecord video",VideoFrame.WIDTH,VideoFrame.HEIGHT,false);
                mc.getTextureManager().register(texture,image);
            }
            if (latest!=null) {
                var pixels=image.getPixels();
                for (int i=0;i<VideoFrame.WIDTH*VideoFrame.HEIGHT;i++)
                    pixels.setPixel(i%VideoFrame.WIDTH,i/VideoFrame.WIDTH,ProfileImages.argb(latest,i));
                image.upload();
                latest=null;
            }
            g.blit(RenderPipelines.GUI_TEXTURED,texture,x,y,0f,0f,w,h,w,h);
        }
    }

    void add(VideoFrame packet,int tick) {
        if (streams.size()>=4 && !streams.containsKey(packet.sender())) return;
        var feed=streams.computeIfAbsent(packet.sender(),Feed::new);
        feed.latest=packet.pixels();
        feed.expires=tick+24;
    }
    void remove(UUID id) {
        var feed=streams.remove(id);
        if (feed!=null && feed.image!=null) mc.getTextureManager().release(feed.texture);
        if (id.equals(pinned)) pinned=null;
        if (streams.isEmpty()) hidden=false;
    }
    void clear() {
        for (var id:List.copyOf(streams.keySet())) remove(id);
    }
    void expire(int tick) {
        for (var id:List.copyOf(streams.keySet())) if (streams.get(id).expires<=tick) remove(id);
    }
    boolean any() { return !streams.isEmpty(); }
    boolean showing() { return any() && !hidden; }
    void toggle() { hidden=!hidden; }
    void reveal() { hidden=false; pinned=null; }

    void drawTv(GuiGraphicsExtractor g,UUID show,int x,int y,int width,int height) {
        var feed=streams.get(show);
        if (feed!=null) feed.draw(g,x,y,width,height);
    }

    void corner(GuiGraphicsExtractor g,UUID self,int x,int y) {
        if (streams.isEmpty()) return;
        UUID primary=pinned;
        if (primary==null) {
            for (var id:streams.keySet()) if (!id.equals(self)) { primary=id; break; }
            if (primary==null) primary=self;
        }
        streams.get(primary).draw(g,x,y,96,54);
        if (streams.containsKey(self)) {
            if (!self.equals(primary)) {
                g.fill(x+61,y+33,x+95,y+53,0xff121929);
                streams.get(self).draw(g,x+62,y+34,32,18);
            }
            g.fill(x+3,y+3,x+8,y+8,0xffff526c);
        }
    }

    private record Tile(int x,int y,int w,int h) {}
    private Tile tile(int n) {
        if (pinned!=null || streams.size()==1) return new Tile(171,45,228,129);
        return new Tile(170+n%2*117,(streams.size()==2?78:45)+n/2*65,114,64);
    }
    void click(double x,double y) {
        if (pinned!=null || streams.size()==1) { pinned=null; return; }
        int i=0;
        for (var id:streams.keySet()) {
            var t=tile(i++);
            if (x>=t.x && x<t.x+t.w && y>=t.y && y<t.y+t.h) { pinned=id; return; }
        }
    }
    void render(GuiGraphicsExtractor g, java.util.function.BiFunction<UUID,String,String> display) {
        g.fill(151,44,420,176,0xff101420);
        int i=0;
        for (var entry:streams.entrySet()) {
            UUID id=entry.getKey();
            if (pinned!=null && !pinned.equals(id)) continue;
            var t=tile(i++);
            entry.getValue().draw(g,t.x,t.y,t.w,t.h);
            var info=mc.getConnection().getPlayerInfo(id);
            String name=info==null?"...":display.apply(id,info.getProfile().name());
            boolean self=id.equals(mc.player.getUUID());
            int y=t.y+t.h-11;
            g.fill(t.x,y,t.x+t.w,y+11,0xca101420);
            g.fill(t.x+3,y+3,t.x+8,y+8,self?0xffff526c:0xff53edb9);
            g.text(mc.font,mc.font.plainSubstrByWidth(name,t.w-13),t.x+11,y+1,0xffffffff,false);
        }
    }
}
