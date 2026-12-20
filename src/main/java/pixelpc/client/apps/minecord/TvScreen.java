package pixelpc.client.apps.minecord;

import java.util.UUID;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import pixelpc.Control;
import pixelpc.TelevisionBlock;
import pixelpc.VideoFrame;
import pixelpc.TvTint;

public final class TvScreen extends Screen {
    private final UUID show,host;
    private final BlockPos pos;
    private final CameraFeeds feeds;
    private final TvSignal signal=new TvSignal();
    private int tick;
    private final TvTint.Fade tint=new TvTint.Fade();

    private TvScreen(Minecraft mc,UUID show,UUID host,BlockPos pos) {
        super(Component.translatable("block.pixelpc.television"));
        this.show=show;
        this.host=host;
        this.pos=pos;
        feeds=new CameraFeeds(mc);
        staticFrame();
    }
    private void staticFrame() {
        feeds.add(new VideoFrame(show,"!tv",signal.noise()),tick);
    }
    public static void open(Minecraft mc,Control packet) {
        if (mc.level==null || mc.player==null) return;
        try {
            if (packet.action().equals("tvIdle")) {
                var pos=BlockPos.of(Long.parseLong(packet.value()));
                if ((mc.player.isWithinBlockInteractionRange(pos,1.0) || pixelpc.TvRemote.aimed(mc.player,pos)) && TelevisionBlock.acceptsCamera(mc.level.getBlockState(pos)))
                    mc.setScreen(new TvScreen(mc,UUID.randomUUID(),null,pos));
                return;
            }
            var fields=packet.value().split(" ",2);
            if (fields.length!=2) return;
            var pos=BlockPos.of(Long.parseLong(fields[0]));
            var host=UUID.fromString(fields[1]);
            if (!mc.isBlocked(host) && (mc.player.isWithinBlockInteractionRange(pos,1.0) || pixelpc.TvRemote.aimed(mc.player,pos))
                    && TelevisionBlock.acceptsCamera(mc.level.getBlockState(pos)))
                mc.setScreen(new TvScreen(mc,UUID.fromString(packet.target()),host,pos));
            else ClientPlayNetworking.send(new Control("tvLeave",packet.target(),""));
        } catch (IllegalArgumentException ignored) {}
    }
    public void end(String id) { if (show.toString().equals(id)) onClose(); }
    public void receive(VideoFrame frame) {
        if (host==null || !frame.sender().equals(show) || !frame.channel().equals("!tv") || frame.pixels().length!=VideoFrame.SIZE) return;
        feeds.add(frame,tick);
        tint.accept(TvTint.average(frame.pixels()),tick);
        signal.received();
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void tick() {
        tick++;
        boolean wasLost=signal.lost();
        signal.tick();
        if (minecraft.player==null || minecraft.level==null || host!=null && (signal.expired() || minecraft.isBlocked(host))
                || !(minecraft.player.isWithinBlockInteractionRange(pos,1.0) || pixelpc.TvRemote.aimed(minecraft.player,pos))
                || !TelevisionBlock.acceptsCamera(minecraft.level.getBlockState(pos))) {
            onClose();
            return;
        }
        if (signal.lost() && (!wasLost || tick%2==0)) staticFrame();
    }
    @Override public void removed() {
        feeds.clear();
        if (host!=null && minecraft.getConnection()!=null && ClientPlayNetworking.canSend(Control.TYPE))
            ClientPlayNetworking.send(new Control("tvLeave",show.toString(),""));
        super.removed();
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g,int mx,int my,float dt) {
        int scale=Math.max(1,Math.min((width-20)/16,(height-44)/9));
        int w=16*scale,h=9*scale,x=(width-w)/2,y=(height-h)/2;
        g.fill(0,0,width,height,0xff080c16);
        int rgb=tint.value(tick);
        for (int i=10;i>1;i--) {
            int color=(11-i)*10<<24|rgb;
            g.fill(x-i,y-i,x+w+i,y-i+1,color);
            g.fill(x-i,y+h+i-1,x+w+i,y+h+i,color);
            g.fill(x-i,y-i+1,x-i+1,y+h+i-1,color);
            g.fill(x+w+i-1,y-i+1,x+w+i,y+h+i-1,color);
        }
        g.fill(x-2,y-2,x+w+2,y+h+2,0xff000000|TvTint.mix(0x273044,rgb,.72));
        g.fill(x,y,x+w,y+h,0xff000000);
        if (feeds.any()) feeds.drawTv(g,show,x,y,w,h);
        else g.text(font,title.getString(),x+8,y+8,0xffffffff,false);
        if (signal.lost()) {
            String label=Component.translatable("gui.pixelpc.tvIdle").getString();
            int left=(width-font.width(label))/2;
            g.fill(left-8,height/2-9,width-left+8,height/2+9,0xee0b1220);
            g.text(font,label,left,height/2-4,0xffe1e9fa,false);
        }
        g.fill(x,y-13,x+5,y-8,signal.lost()?0xffdcb16b:0xffff526c);
        g.text(font,signal.lost()?title.getString():"LIVE   /   Minecord",x+10,y-14,0xffffffff,false);
        g.text(font,"Esc",x+w-18,y-14,0xffb3bfdc,false);
    }
}
