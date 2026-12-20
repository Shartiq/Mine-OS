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

public final class TvScreen extends Screen {
    private final UUID show,host;
    private final BlockPos pos;
    private final CameraFeeds feeds;
    private int tick,deadline=60;

    private TvScreen(Minecraft mc,UUID show,UUID host,BlockPos pos) {
        super(Component.translatable("block.pixelpc.television"));
        this.show=show;
        this.host=host;
        this.pos=pos;
        feeds=new CameraFeeds(mc);
    }
    public static void open(Minecraft mc,Control packet) {
        if (mc.level==null || mc.player==null) return;
        try {
            var fields=packet.value().split(" ",2);
            if (fields.length!=2) return;
            var pos=BlockPos.of(Long.parseLong(fields[0]));
            var host=UUID.fromString(fields[1]);
            if (!mc.isBlocked(host) && mc.player.isWithinBlockInteractionRange(pos,1.0)
                    && mc.level.getBlockState(pos).getBlock() instanceof TelevisionBlock)
                mc.setScreen(new TvScreen(mc,UUID.fromString(packet.target()),host,pos));
            else ClientPlayNetworking.send(new Control("tvLeave",packet.target(),""));
        } catch (IllegalArgumentException ignored) {}
    }
    public void end(String id) { if (show.toString().equals(id)) onClose(); }
    public void receive(VideoFrame frame) {
        if (!frame.sender().equals(show) || !frame.channel().equals("!tv") || frame.pixels().length!=VideoFrame.SIZE) return;
        feeds.add(frame,tick);
        deadline=tick+60;
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void tick() {
        if (++tick>=deadline || minecraft.player==null || minecraft.level==null || minecraft.isBlocked(host)
                || !minecraft.player.isWithinBlockInteractionRange(pos,1.0)
                || !(minecraft.level.getBlockState(pos).getBlock() instanceof TelevisionBlock)) onClose();
    }
    @Override public void removed() {
        feeds.clear();
        if (minecraft.getConnection()!=null && ClientPlayNetworking.canSend(Control.TYPE))
            ClientPlayNetworking.send(new Control("tvLeave",show.toString(),""));
        super.removed();
    }
    @Override public void extractRenderState(GuiGraphicsExtractor g,int mx,int my,float dt) {
        int scale=Math.max(1,Math.min((width-20)/16,(height-44)/9));
        int w=16*scale,h=9*scale,x=(width-w)/2,y=(height-h)/2;
        g.fill(0,0,width,height,0xff080c16);
        g.fill(x-2,y-2,x+w+2,y+h+2,0xff273044);
        g.fill(x,y,x+w,y+h,0xff000000);
        if (feeds.any()) feeds.drawTv(g,show,x,y,w,h);
        else g.text(font,title.getString(),x+8,y+8,0xffffffff,false);
        g.fill(x,y-13,x+5,y-8,0xffff526c);
        g.text(font,"LIVE   /   Minecord",x+10,y-14,0xffffffff,false);
        g.text(font,"Esc",x+w-18,y-14,0xffb3bfdc,false);
    }
}
