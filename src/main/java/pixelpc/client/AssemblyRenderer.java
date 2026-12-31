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
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import pixelpc.*;

final class AssemblyRenderer extends PictureInPictureRenderer<AssemblyRenderer.Frame> {
    record Frame(int x0,int y0,int x1,int y1,float scale,float yaw,float pitch,
                 BlockState model,int chassis,int fans,int paste,float lift,float pan,int fanSlot,int cables,float panel,int psu) implements PictureInPictureRenderState {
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
        if (frame.psu!=0) {
            pose.mulPose(Axis.YP.rotationDegrees(-90));
            pose.translate(-.5f,-.5f,-.5f);
            draw(pose,mesh(frame.psu==450?12:13).frame,light(0xf000f0));
            pose.popPose();
            return;
        }
        if (frame.fanSlot>=0) {
            int slot=frame.fanSlot;
            var mesh=mesh(model(frame.fans,slot));
            if (Fan.intake(frame.chassis,slot,frame.fans>>>Rig.FLOW_SHIFT))
                pose.mulPose(Axis.YP.rotationDegrees(180));
            pose.translate(-.5f,-.5f,-.5f);
            var full=light(0xf000f0);
            draw(pose,mesh.frame,full);
            draw(pose,mesh.rotor,full);
            pose.popPose();
            return;
        }
        pose.translate(frame.pan,frame.lift,0);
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
        for (int i=0;i<9;i++) if ((frame.paste & (1<<i))!=0) {
            pastePose(pose,frame.chassis,i);
            decal(pose.last(),bufferSource.getBuffer(RenderTypes.entityCutout(PASTE)),0xf000f0,-1);
            pose.popPose();
        }
        if (frame.panel>=0) {
            var cover=panel(frame.chassis);
            if (cover!=null) {
                pose.pushPose();
                float slide=1-frame.panel;
                pose.translate(.38f*slide*slide,.07f*slide,.19f*slide);
                draw(pose,cover.getQuads(null),full);
                for (var side:Direction.values()) draw(pose,cover.getQuads(side),full);
                pose.popPose();
            }
        }
        if (frame.cables!=0 || frame.fans>>>Rig.SUPPLY_SHIFT!=0) CableMesh.draw(pose.last(),bufferSource.getBuffer(RenderTypes.entityCutout(WIRE)),
            0xf000f0,frame.chassis,frame.cables,frame.fans);
        for (int i=0;i<PARTS;i++) {
            int id=model(frame.fans,i);
            if (id==0) continue;
            var mesh=mesh(id);
            pose.pushPose();
            position(pose,frame.chassis,i,frame.fans);
            pose.translate(-.5f,-.5f,-.5f);
            draw(pose,mesh.frame,full);
            draw(pose,mesh.rotor,full);
            pose.popPose();
        }
        pose.popPose();
    }

    // The empty chassis has two multipart layers, shell then removable panel.
    private static BlockStateModelPart panel(int chassis) {
        var id=switch(chassis) { case 1 -> "tower_basic"; case 2 -> "tower_pro"; default -> "tower"; };
        var block=net.minecraft.core.registries.BuiltInRegistries.BLOCK.getValue(Identifier.fromNamespaceAndPath("pixelpc",id));
        var state=block.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING,Direction.NORTH);
        var parts=new ArrayList<BlockStateModelPart>();
        Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(state).collectParts(RandomSource.create(42),parts);
        return parts.size()>1?parts.get(1):null;
    }
    private static Identifier texture(String name) {
        return Identifier.fromNamespaceAndPath("pixelpc","textures/"+name+".png");
    }
    private static final Identifier WIRE=texture("block/ice");
    private static final Identifier PASTE=texture("paste_drop");
    private static final Identifier[] GRILLE={null,texture("dust_grille1"),texture("dust_grille2"),texture("dust_grille3")};
    private static final Identifier[] FAN={null,texture("dust_fan1"),texture("dust_fan2"),texture("dust_fan3")};
    private static void pastePose(PoseStack pose,int chassis,int point) {
        var cpu=Fan.mount(chassis,Fan.CPU);
        pose.pushPose();
        pose.translate(7.34f/16,cpu.y()/16,cpu.z()/16);
        pose.mulPose(Axis.YP.rotationDegrees(90));
        pose.translate((ThermalPaste.x(point)-18)*.004f,(18-ThermalPaste.y(point))*.004f,0);
        pose.scale(.036f,.036f,.036f);
    }
    private static final Identifier RING=texture("led_ring");
    private static final int[] COLORS={0x53dfff,0xae73ff,0xff537f,0xffac36,0x52ff9b,0xffffff};
    static int ledColor(int rgb,float time) {
        float intensity=rgb/6%4/3f;
        if (intensity==0) return 0;
        if (rgb/24==1) intensity*=.65f+.35f*(float)Math.sin(time*.13);
        int color=COLORS[rgb%6];
        if (rgb/24==2) color=net.minecraft.util.Mth.hsvToRgb((time/120+rgb%6/6f)%1,.8f,1);
        return 0xff000000|((int)((color>>16&255)*intensity)<<16)|((int)((color>>8&255)*intensity)<<8)|(int)((color&255)*intensity);
    }
    private static void decal(PoseStack.Pose pose,VertexConsumer out,int light,int color) {
        for (int i=0;i<4;i++) {
            float u=i==1 || i==2?1:0,v=i<2?1:0;
            out.addVertex(pose,u-.5f,.5f-v,0).setColor(color).setUv(u,v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose,0,0,1);
        }
    }
    private static void submitDecal(PoseStack pose,SubmitNodeCollector sink,Identifier texture,int light) {
        sink.submitCustomGeometry(pose,RenderTypes.entityCutout(texture),(p,out)->decal(p,out,light,-1));
    }

    // The first six sockets contain fans, followed by the board and two DIMMs.
    private static final int PARTS=9;
    private static final String[] ITEMS={"board_mini","board_plus","board_pro","ram_8","ram_16","ram_32","psu_450","psu_750"};
    private static int model(int bits,int socket) {
        if (socket<=Fan.CPU) {
            int id=bits>>(3*socket)&7;
            return id>5?0:id;
        }
        int tier=bits>>(18+2*(socket-6))&3;
        return tier==0?0:(socket==6?5:8)+tier;
    }
    private static void position(PoseStack pose,int chassis,int socket,int bits) {
        float dy=chassis!=2?-.55f:0,dz=chassis!=2?-.86f:0;
        if (socket==6) {
            pose.translate(5.97f/16,(9.48f+dy)/16,(11.15f+dz)/16);
            pose.mulPose(Axis.YP.rotationDegrees(90));
            pose.scale(.56f,.59f,.32f);
            return;
        }
        if (socket>6) {
            float z=(socket==7?9.75f:9.06f)+dz;
            pose.translate(6.82f/16,(10.87f+dy)/16,z/16);
            pose.scale(.346f,.266f,.248f);
            return;
        }
        Fan.Mount mount=Fan.mount(chassis,socket);
        pose.translate(mount.x()/16,mount.y()/16,mount.z()/16);
        pose.mulPose(Axis.YP.rotationDegrees(mount.yaw()));
        pose.mulPose(Axis.XP.rotationDegrees(mount.pitch()));
        if (socket<Fan.CPU && Fan.intake(chassis,socket,bits>>>Rig.FLOW_SHIFT))
            pose.mulPose(Axis.YP.rotationDegrees(180));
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
        int chassis,rotation,bits,cables,led;
        boolean bench;
        int paste;
        int dust;
        float angle,cpuAngle,slide;
    }
    private static final class Installed implements BlockEntityRenderer<DriveBay,Fans> {
        // Only animate a transition observed locally, never an already-open save.
        private final Map<DriveBay,Long> panels=new WeakHashMap<>();
        public Fans createRenderState() { return new Fans(); }
        @Override public boolean shouldRender(DriveBay bay,Vec3 camera) {
            return bay.visuals()!=0 && bay.getBlockState().hasProperty(BlockStateProperties.HORIZONTAL_FACING) && camera.closerThan(Vec3.atCenterOf(bay.getBlockPos()),36);
        }
        public void extractRenderState(DriveBay bay,Fans out,float dt,Vec3 camera,ModelFeatureRenderer.CrumblingOverlay overlay) {
            BlockEntityRenderState.extractBase(bay,out,overlay);
            var block=bay.getBlockState();
            out.bench=Assembly.bench(block);
            out.slide=-1;
            if (!out.bench) {
                if (!Hardware.panelOpen(block)) panels.put(bay,0L);
                else {
                    Long start=panels.get(bay);
                    if (start!=null) {
                        long now=System.nanoTime();
                        if (start==0) panels.put(bay,start=now);
                        float slide=(now-start)/300_000_000f;
                        if (slide<1) out.slide=slide;
                        else panels.remove(bay);
                    }
                }
            }
            out.paste=bay.pasteMask();
            out.dust=out.bench?0:Math.clamp(bay.dustStage(),0,3);
            out.chassis=Assembly.chassis(block);
            out.bits=bay.visuals();
            out.cables=bay.cables();
            out.rotation=switch(block.getValue(BlockStateProperties.HORIZONTAL_FACING)) {
                case EAST -> -90; case WEST -> 90; case SOUTH -> 180; default -> 0;
            };
            boolean on=!out.bench && block.getValue(BlockStateProperties.LIT);
            out.led=on?ledColor(bay.rgb(),bay.getLevel().getGameTime()%12000+dt):0;
            out.angle=on?bay.spin(false,dt):0;
            out.cpuAngle=on?bay.spin(true,dt):0;
            double distanceSq=camera.distanceToSqr(Vec3.atCenterOf(bay.getBlockPos()));
            int detail=distanceSq<2.5*2.5?0:distanceSq<8*8?1:2;
            for (int i=0;i<PARTS;i++) {
                int id=i<Fan.CPU && i>=Fan.count(out.chassis)?0:model(bay.visuals(),i);
                out.installed[i]=id==0?null:installedMesh(id,detail);
            }
        }
        private static void submitPanelFace(PoseStack pose,SubmitNodeCollector sink,List<BakedQuad> quads,int light) {
            if (quads.isEmpty()) return;
            var type=RenderTypes.entityCutout(quads.getFirst().materialInfo().sprite().atlasLocation());
            sink.submitCustomGeometry(pose,type,(p,out)->{
                var info=light(light);
                for (var q:quads) out.putBakedQuad(p,q,info);
            });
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
            if (s.slide>=0) {
                var cover=panel(s.chassis);
                if (cover!=null) {
                    pose.pushPose();
                    pose.translate(.38f*s.slide*s.slide,.07f*s.slide,.19f*s.slide);
                    submitPanelFace(pose,sink,cover.getQuads(null),s.lightCoords);
                    for (var side:Direction.values()) submitPanelFace(pose,sink,cover.getQuads(side),s.lightCoords);
                    pose.popPose();
                }
            }
            if (s.cables!=0 || s.bits>>>Rig.SUPPLY_SHIFT!=0) sink.submitCustomGeometry(pose,RenderTypes.entityCutout(WIRE),
                (p,out)->CableMesh.draw(p,out,s.lightCoords,s.chassis,s.cables,s.bits));
            for (int i=0;i<9;i++) if ((s.paste & (1<<i))!=0) {
                pastePose(pose,s.chassis,i);
                submitDecal(pose,sink,PASTE,s.lightCoords);
                pose.popPose();
            }
            if (s.dust>0) {
                pose.pushPose();
                // Front intake below the drive bays, or the top vent on Prism.
                if (s.chassis==2) {
                    pose.translate(.5f,16.015f/16,.59f);
                    pose.mulPose(Axis.XP.rotationDegrees(-90));
                    pose.scale(.28f,.5f,1);
                } else {
                    boolean basic=s.chassis==1;
                    pose.translate(.5f,(basic?3.54f:7.2f)/16,(basic?.89f:.79f)/16);
                    pose.mulPose(Axis.YP.rotationDegrees(180));
                    pose.scale(.28f,basic?.36f:.72f,1);
                }
                submitDecal(pose,sink,GRILLE[s.dust],s.lightCoords);
                pose.popPose();
            }
            for (int i=0;i<PARTS;i++) {
                Mesh mesh=s.installed[i];
                if (mesh==null) continue;
                pose.pushPose();
                position(pose,s.chassis,i,s.bits);
                submitPart(pose,sink,mesh.frame,s.lightCoords);
                if (i<=Fan.CPU && s.led!=0) {
                    int tint=s.led;
                    for (int side=0;side<2;side++) {
                        pose.pushPose();
                        if (side==1) pose.mulPose(Axis.YP.rotationDegrees(180));
                        pose.translate(0,0,.098f);
                        pose.scale(.75f,.75f,1);
                        sink.submitCustomGeometry(pose,RenderTypes.entityCutout(RING),(p,out)->decal(p,out,0xf000f0,tint));
                        pose.popPose();
                    }
                }
                if (i<=Fan.CPU && s.dust>0) {
                    for (int side=0;side<2;side++) {
                        pose.pushPose();
                        if (side==1) pose.mulPose(Axis.YP.rotationDegrees(180));
                        pose.translate(0,0,.096f);
                        pose.scale(.75f,.75f,1);
                        submitDecal(pose,sink,FAN[s.dust],s.lightCoords);
                        pose.popPose();
                    }
                }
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
