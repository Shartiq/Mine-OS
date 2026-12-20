package pixelpc.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.phys.Vec3;
import pixelpc.Control;
import pixelpc.TelevisionBlock;
import pixelpc.TvDisplay;
import pixelpc.TvTint;

final class TvGlowRenderer implements BlockEntityRenderer<TvDisplay,TvGlowRenderer.State> {
    static final class State extends BlockEntityRenderState {
        int dx,dz,rgb;
    }
    static void receive(Minecraft mc,Control packet) {
        if (mc.level==null) return;
        try {
            var pos=BlockPos.of(Long.parseLong(packet.target()));
            int rgb=Integer.parseInt(packet.value());
            if (rgb<0 || rgb>0xffffff || !mc.level.hasChunkAt(pos)) return;
            if (mc.level.getBlockEntity(pos) instanceof TvDisplay tv && TelevisionBlock.acceptsCamera(tv.getBlockState()))
                tv.tint.accept(rgb,mc.level.getGameTime());
        } catch (NumberFormatException ignored) {}
    }
    @Override public State createRenderState() { return new State(); }
    @Override public int getViewDistance() { return 24; }

    @Override public void extractRenderState(TvDisplay tv,State state,float partial,Vec3 eye,
            ModelFeatureRenderer.CrumblingOverlay overlay) {
        BlockEntityRenderer.super.extractRenderState(tv,state,partial,eye,overlay);
        state.rgb=0;
        var level=tv.getLevel();
        var block=tv.getBlockState();
        if (level==null || !TelevisionBlock.isOn(block)) return;
        var face=block.getValue(HorizontalDirectionalBlock.FACING);
        state.dx=face.getStepX();
        state.dz=face.getStepZ();
        var pos=tv.getBlockPos();
        double front=(eye.x-pos.getX()-.5)*state.dx+(eye.z-pos.getZ()-.5)*state.dz;
        if (front<.067) return;
        int channel=TelevisionBlock.channel(block);
        long now=level.getGameTime();
        state.rgb=channel==1?tv.tint.value(now+partial):TvTint.program(channel,now,level.isRaining());
    }

    @Override public void submit(State s,PoseStack stack,SubmitNodeCollector collector,CameraRenderState camera) {
        if (s.rgb==0) return;
        int dx=s.dx,dz=s.dz,rgb=s.rgb;
        collector.submitCustomGeometry(stack,RenderTypes.debugQuads(),(pose,vertices)->{
            // The front glass is at z=6.94/16 in the north-facing model.
            float w=.469f,h=.272f;
            quad(vertices,pose,dx,dz,-w,-h,w,h,rgb,158,158,116,116);
            float outerW=w+.13f,outerH=h+.13f;
            int edge=96;
            quad(vertices,pose,dx,dz,-w,h,w,outerH,rgb,edge,edge,0,0);
            quad(vertices,pose,dx,dz,-w,-outerH,w,-h,rgb,0,0,edge,edge);
            quad(vertices,pose,dx,dz,-outerW,-h,-w,h,rgb,0,edge,edge,0);
            quad(vertices,pose,dx,dz,w,-h,outerW,h,rgb,edge,0,0,edge);
            quad(vertices,pose,dx,dz,-outerW,h,-w,outerH,rgb,0,edge,0,0);
            quad(vertices,pose,dx,dz,w,h,outerW,outerH,rgb,edge,0,0,0);
            quad(vertices,pose,dx,dz,-outerW,-outerH,-w,-h,rgb,0,0,edge,0);
            quad(vertices,pose,dx,dz,w,-outerH,outerW,-h,rgb,0,0,0,edge);
        });
    }

    private static void quad(VertexConsumer v,PoseStack.Pose pose,int dx,int dz,float left,float bottom,
                             float right,float top,int rgb,int a,int b,int c,int d) {
        vertex(v,pose,dx,dz,left,bottom,rgb,a);
        vertex(v,pose,dx,dz,right,bottom,rgb,b);
        vertex(v,pose,dx,dz,right,top,rgb,c);
        vertex(v,pose,dx,dz,left,top,rgb,d);
    }
    private static void vertex(VertexConsumer v,PoseStack.Pose pose,int dx,int dz,float u,float y,int rgb,int alpha) {
        v.addVertex(pose,.5f+dx*.069f+dz*u,.509f+y,.5f+dz*.069f-dx*u).setColor(alpha<<24|rgb);
    }
}
