package pixelpc.client;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.*;
import com.mojang.math.Axis;
import java.io.*;
import java.util.*;
import net.fabricmc.fabric.api.client.rendering.v1.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import pixelpc.*;

final class AssemblyRenderer extends PictureInPictureRenderer<AssemblyRenderer.Frame> {
    record Frame(int x0,int y0,int x1,int y1,float scale,float yaw,float pitch,
                 BlockState model,int chassis,int fans,float lift) implements PictureInPictureRenderState {
        public ScreenRectangle scissorArea() { return null; }
        public ScreenRectangle bounds() { return new ScreenRectangle(x0,y0,x1-x0,y1-y0); }
    }

    static void register() {
        PictureInPictureRendererRegistry.register(c->new AssemblyRenderer(c.bufferSource()));
        BlockEntityRendererRegistry.register(DriveBay.type(),ctx->new Installed());
    }
    private AssemblyRenderer(MultiBufferSource.BufferSource buffers) { super(buffers); }
    public Class<Frame> getRenderStateClass() { return Frame.class; }
    protected String getTextureLabel() { return "Mine-OS assembly"; }
    @Override protected float getTranslateY(int height,int scale) { return height*.5f; }

    private static QuadInstance light(int light) {
        var instance=new QuadInstance();
        instance.setColor(-1);
        instance.setLightCoords(light);
        instance.setOverlayCoords(OverlayTexture.NO_OVERLAY);
        return instance;
    }
    private void draw(PoseStack pose,List<BakedQuad> quads,QuadInstance instance) {
        if (quads.isEmpty()) return;
        var out=bufferSource.getBuffer(RenderTypes.entityCutout(quads.getFirst().materialInfo().sprite().atlasLocation()));
        for (var quad:quads) out.putBakedQuad(pose.last(),quad,instance);
    }
    @Override protected void renderToTexture(Frame frame,PoseStack pose) {
        var mc=Minecraft.getInstance();
        mc.gameRenderer.getLighting().setupFor(Lighting.Entry.ITEMS_3D);
        pose.pushPose();
        pose.scale(1,-1,-1);
        pose.translate(0,frame.lift,0);
        pose.mulPose(Axis.XP.rotation(frame.pitch));
        var parts=new ArrayList<BlockStateModelPart>();
        mc.getModelManager().getBlockStateModelSet().get(frame.model).collectParts(RandomSource.create(42),parts);
        var full=light(0xf000f0);
        // Keep the table facing the user. Drop it out of view for underside inspection.
        if (!parts.isEmpty() && frame.pitch>-.18f) {
            pose.pushPose();
            pose.translate(0,-.5f+Math.min(0,frame.pitch)*4,0);
            pose.mulPose(Axis.YP.rotation((float)Math.PI-.12f));
            pose.scale(1.78f,.78f,1.56f);
            pose.translate(-.5f,-13f/16,-.5f);
            var bench=parts.getFirst();
            draw(pose,bench.getQuads(null),full);
            for (Direction side:Direction.values()) draw(pose,bench.getQuads(side),full);
            pose.popPose();
        }
        pose.mulPose(Axis.YP.rotation(frame.yaw));
        pose.translate(-.5f,-.5f,-.5f);
        // Undo laid_flat() from the Blockbench exporter. Layer zero is the workbench.
        pose.pushPose();
        pose.scale(1/.47f,1/.86f,1/.86f);
        pose.mulPose(Axis.ZP.rotationDegrees(-90));
        pose.translate(-14.8f/16,-10.65f/16,-1.12f/16);
        for (int i=1;i<parts.size();i++) {
            var part=parts.get(i);
            draw(pose,part.getQuads(null),full);
            for (Direction side:Direction.values()) draw(pose,part.getQuads(side),full);
        }
        pose.popPose();
        for (int i=0;i<PARTS;i++) {
            int id=model(frame.fans,i);
            if (id==0) continue;
            var mesh=mesh(id);
            pose.pushPose();
            position(pose,frame.chassis,i);
            pose.translate(-.5f,-.5f,-.5f);
            draw(pose,mesh.frame,full);
            draw(pose,mesh.rotor,full);
            pose.popPose();
        }
        pose.popPose();
    }

    // The first six sockets contain fans, followed by the board and two DIMMs.
    private static final int PARTS=9;
    private static final String[] ITEMS={"board_mini","board_plus","board_pro","ram_8","ram_16","ram_32"};
    private static int model(int bits,int socket) {
        if (socket<=Fan.CPU) {
            int id=bits>>(3*socket)&7;
            return id>5?0:id;
        }
        int tier=bits>>(18+2*(socket-6))&3;
        return tier==0?0:(socket==6?5:8)+tier;
    }
    private static void position(PoseStack pose,int chassis,int socket) {
        boolean classic=chassis==1;
        float dy=chassis==0?-.55f:0,dz=chassis==0?-.86f:0;
        if (socket==6) {
            pose.translate((classic?5.85f:5.97f)/16,(classic?9.1f:9.48f+dy)/16,(classic?10.25f:11.15f+dz)/16);
            pose.mulPose(Axis.YP.rotationDegrees(90));
            pose.scale(.56f,.59f,.32f);
            return;
        }
        if (socket>6) {
            float z=classic?(socket==7?7.52f:8.5f):(socket==7?9.75f:9.06f)+dz;
            pose.translate(6.82f/16,(classic?10.67f:10.87f+dy)/16,z/16);
            pose.scale(.346f,.266f,.248f);
            return;
        }
        Fan.Mount mount=Fan.mount(chassis,socket);
        pose.translate(mount.x()/16,mount.y()/16,mount.z()/16);
        pose.mulPose(Axis.YP.rotationDegrees(mount.yaw()));
        pose.mulPose(Axis.XP.rotationDegrees(mount.pitch()));
        float s=mount.size()/12;
        // Keep the installed depth inside the chassis rails.
        pose.scale(s,s,s*.68f);
    }
    record Mesh(List<BakedQuad> frame,List<BakedQuad> rotor) {}
    private static final Map<Integer,Mesh> MESHES=new HashMap<>();
    private static Object models;
    private static Mesh mesh(int id) {
        var mc=Minecraft.getInstance();
        var set=mc.getModelManager().getBlockStateModelSet();
        if (set!=models) { MESHES.clear(); models=set; }
        return MESHES.computeIfAbsent(id,key->{
            class Capture extends ItemStackRenderState {
                LayerRenderState layer;
                @Override public LayerRenderState newLayer() { return layer=super.newLayer(); }
            }
            var capture=new Capture();
            mc.getItemModelResolver().updateForTopItem(capture,key<=5?Fan.stack(key):AssemblyScreen.item(ITEMS[key-6]),ItemDisplayContext.NONE,mc.level,null,0);
            var quads=capture.layer==null?List.<BakedQuad>of():capture.layer.prepareQuadList();
            if (key>5) return new Mesh(List.copyOf(quads),List.of());
            String path="/pixelpc/meshes/item/"+Fan.values()[key-1].name()+".rotor";
            try (var stream=AssemblyRenderer.class.getResourceAsStream(path)) {
                int cut=stream==null?quads.size():Math.min(quads.size(),new DataInputStream(stream).readInt());
                return new Mesh(List.copyOf(quads.subList(0,cut)),List.copyOf(quads.subList(cut,quads.size())));
            } catch (IOException e) { throw new UncheckedIOException(e); }
        });
    }
    // Resolve the original first so an atlas reload invalidates every detail level together.
    private static Mesh installedMesh(int id,int detail) {
        Mesh original=mesh(id);
        if (detail==0 || original.frame.isEmpty()) return original;
        return MESHES.computeIfAbsent(id+16*detail,key->InstalledDetail.reduce(id,original,detail==2));
    }
    static final class Fans extends BlockEntityRenderState {
        Mesh[] installed=new Mesh[PARTS];
        int chassis,rotation;
        boolean bench;
        float angle,cpuAngle;
    }
    private static final class Installed implements BlockEntityRenderer<DriveBay,Fans> {
        public Fans createRenderState() { return new Fans(); }
        @Override public boolean shouldRender(DriveBay bay,Vec3 camera) {
            return bay.visuals()!=0 && bay.getBlockState().hasProperty(BlockStateProperties.HORIZONTAL_FACING) && camera.closerThan(Vec3.atCenterOf(bay.getBlockPos()),36);
        }
        public void extractRenderState(DriveBay bay,Fans out,float dt,Vec3 camera,ModelFeatureRenderer.CrumblingOverlay overlay) {
            BlockEntityRenderState.extractBase(bay,out,overlay);
            var block=bay.getBlockState();
            out.bench=Assembly.bench(block);
            out.chassis=Assembly.chassis(block);
            out.rotation=switch(block.getValue(BlockStateProperties.HORIZONTAL_FACING)) {
                case EAST -> -90; case WEST -> 90; case SOUTH -> 180; default -> 0;
            };
            boolean on=!out.bench && block.getValue(BlockStateProperties.LIT);
            out.angle=on?bay.spin(false,dt):0;
            out.cpuAngle=on?bay.spin(true,dt):0;
            double distanceSq=camera.distanceToSqr(Vec3.atCenterOf(bay.getBlockPos()));
            int detail=distanceSq<2.5*2.5?0:distanceSq<8*8?1:2;
            for (int i=0;i<PARTS;i++) {
                int id=i<Fan.CPU && i>=Fan.count(out.chassis)?0:model(bay.visuals(),i);
                out.installed[i]=id==0?null:installedMesh(id,detail);
            }
        }
        public void submit(Fans s,PoseStack pose,SubmitNodeCollector sink,CameraRenderState camera) {
            pose.pushPose();
            pose.translate(.5f,0,.5f);
            pose.mulPose(Axis.YP.rotationDegrees(s.rotation));
            pose.translate(-.5f,0,-.5f);
            if (s.bench) {
                pose.translate(14.8f/16,10.65f/16,1.12f/16);
                pose.mulPose(Axis.ZP.rotationDegrees(90));
                pose.scale(.47f,.86f,.86f);
            }
            for (int i=0;i<PARTS;i++) {
                Mesh mesh=s.installed[i];
                if (mesh==null) continue;
                pose.pushPose();
                position(pose,s.chassis,i);
                submitPart(pose,sink,mesh.frame,s.lightCoords);
                if (!mesh.rotor.isEmpty()) {
                    pose.mulPose(Axis.ZP.rotationDegrees(i==Fan.CPU?s.cpuAngle:s.angle));
                    submitPart(pose,sink,mesh.rotor,s.lightCoords);
                }
                pose.popPose();
            }
            pose.popPose();
        }
        private static void submitPart(PoseStack pose,SubmitNodeCollector sink,List<BakedQuad> quads,int light) {
            if (quads.isEmpty()) return;
            pose.pushPose();
            pose.translate(-.5f,-.5f,-.5f);
            var type=RenderTypes.entityCutout(quads.getFirst().materialInfo().sprite().atlasLocation());
            sink.submitCustomGeometry(pose,type,(p,out)->{
                var info=light(light);
                for (var q:quads) out.putBakedQuad(p,q,info);
            });
            pose.popPose();
        }
    }
}
