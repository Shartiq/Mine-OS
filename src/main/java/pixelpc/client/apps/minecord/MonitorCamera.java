package pixelpc.client.apps.minecord;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import static pixelpc.VideoFrame.*;

final class MonitorCamera {
    final CameraLook look=new CameraLook();
    private final CameraRaster raster;
    private Vec3 lens;
    private final Vec3 selfieOffset;
    private final Minecraft mc;
    private final Map<BlockState,int[]> surfaces=new HashMap<>();
    private Identifier skinId;
    private int[] skin;
    private int row;

    MonitorCamera(Minecraft mc,BlockPos monitor,boolean phone) {
        this.mc=mc;
        if (phone) {
            double yaw=Math.toRadians(mc.player.yBodyRot);
            double fx=Math.sin(yaw),fz=-Math.cos(yaw);
            selfieOffset=new Vec3(-fx*.91,.06,-fz*.91);
            lens=mc.player.getEyePosition().add(selfieOffset);
            raster=new CameraRaster(fx,fz,.22);
            return;
        }
        selfieOffset=null;
        var facing=mc.level.getBlockState(monitor).getValue(BlockStateProperties.HORIZONTAL_FACING);
        int fx=facing.getStepX(),fz=facing.getStepZ();
        // The laptop lens sits on the tilted lid, just ahead of its collision shape.
        boolean laptop=pixelpc.CallHardware.camera(mc.level.getBlockState(monitor))!=null;
        lens=laptop?monitor.getCenter().add(-fx*.29,2.1/16,-fz*.29)
            :monitor.getCenter().add(fx*.13,(pixelpc.Hardware.MONITOR_TOP+.6-8)/16,fz*.13);
        double distance=Math.max(.4,(mc.player.getX()-lens.x)*fx+(mc.player.getZ()-lens.z)*fz);
        double tilt=Math.atan2(lens.y-mc.player.getEyeY()+.14,distance);
        raster=new CameraRaster(fx,fz,Math.clamp(tilt,-.25,.95));
    }

    private static int[] sample(NativeImage image,int size) {
        int[] pixels=new int[size*size];
        int w=image.getWidth(),h=Math.min(w,image.getHeight());
        for (int y=0;y<size;y++) for (int x=0;x<size;x++)
            pixels[y*size+x]=image.getPixel(x*w/size,y*h/size);
        return pixels;
    }

    private int[] resource(Identifier id,int size) {
        try (var input=mc.getResourceManager().open(id); var image=NativeImage.read(input)) {
            return sample(image,size);
        } catch (IOException | RuntimeException e) { return null; }
    }

    private int[] surface(BlockState state) {
        var material=mc.getModelManager().getBlockStateModelSet().getParticleMaterial(state);
        var sprite=material.sprite().contents().name();
        int[] pixels=resource(sprite.withPath("textures/"+sprite.getPath()+".png"),16);
        return pixels==null?new int[0]:pixels;
    }

    // Spread room sampling across ticks. Only world blocks are sampled, never the framebuffer.
    void scan(CameraRaster.Quality quality) {
        look.tick();
        if (selfieOffset!=null) {
            var eye=mc.player.getEyePosition();
            var hit=mc.level.clip(new ClipContext(eye,eye.add(selfieOffset),
                ClipContext.Block.COLLIDER,ClipContext.Fluid.NONE,mc.player));
            lens=hit.getType()==HitResult.Type.BLOCK?hit.getLocation().subtract(selfieOffset.scale(.04)):eye.add(selfieOffset);
        }
        // Fill the initial preview in six ticks, then progressively refine the background.
        boolean warming=row<HEIGHT;
        int step=warming?Math.max(2,quality.step):quality.step;
        int lines=warming?12:quality.lines;
        for (int j=0;j<lines;j+=step) {
            int y=row%HEIGHT;
            row+=step;
            for (int x=0;x<WIDTH;x+=step) {
                int i=y*WIDTH+x;
                int last=i+(step-1)*(WIDTH+1);
                var dir=new Vec3((raster.dx[i]+raster.dx[last])*.5,
                    (raster.dy[i]+raster.dy[last])*.5,(raster.dz[i]+raster.dz[last])*.5);
                var hit=mc.level.clip(new ClipContext(lens,lens.add(dir.scale(12)),
                    ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,mc.player));
                int rgb=0x8cbcea;
                double distance=12;
                if (hit.getType()==HitResult.Type.BLOCK) {
                    var pos=hit.getBlockPos();
                    var state=mc.level.getBlockState(pos);
                    var point=hit.getLocation();
                    distance=point.distanceTo(lens)/dir.length();
                    var axis=hit.getDirection().getAxis();
                    int u=(int)Math.floor((axis==Direction.Axis.X?point.z:point.x)*16)&15;
                    int v=(int)Math.floor((axis==Direction.Axis.Y?point.z:-point.y)*16)&15;
                    if (surfaces.size()>256) surfaces.clear();
                    int[] texture=surfaces.computeIfAbsent(state,this::surface);
                    rgb=texture.length==0?state.getMapColor(mc.level,pos).col:texture[v*16+u];
                    int light=mc.level.getMaxLocalRawBrightness(pos.relative(hit.getDirection()));
                    rgb=CameraRaster.shade(rgb,Math.min(245,85+light*9+(axis==Direction.Axis.Y?25:0)));
                }
                raster.sampleRoom(i,step,rgb,distance);
            }
        }
    }

    boolean ready() { return row>=HEIGHT; }

    void restartScan() {
        // Keep the last complete background while realigning to a new tile size.
        if (ready()) row=HEIGHT;
    }

    private void part(LocalPlayer p,PlayerModelPart layer,int u,int v,int outerU,int outerV,
                      int w,int h,int d,double yaw,double pitch,double x,double y,double z,double ox,double oy) {
        raster.part(skin,u,v,w,h,d,0,x,y,z,yaw,pitch,ox,oy);
        if (p.isModelPartShown(layer))
            raster.part(skin,outerU,outerV,w,h,d,layer==PlayerModelPart.HAT?.5:.25,x,y,z,yaw,pitch,ox,oy);
    }

    byte[] capture(boolean chromaKey) {
        var p=mc.player;
        var appearance=p.getSkin();
        Identifier id=appearance.body().texturePath();
        if (!id.equals(skinId)) {
            var texture=mc.getTextureManager().getTexture(id);
            skin=texture instanceof DynamicTexture dynamic && dynamic.getPixels()!=null
                ?sample(dynamic.getPixels(),64):resource(id,64);
            if (skin==null) skin=resource(DefaultPlayerSkin.get(p.getUUID()).body().texturePath(),64);
            if (skin==null) throw new IllegalStateException("Missing player skin");
            skinId=id;
        }
        raster.begin(chromaKey);
        if (p.isInvisible()) return raster.frame();
        double x=p.getX()-lens.x,z=p.getZ()-lens.z,neck=p.getEyeY()-lens.y-.17;
        double body=Math.toRadians(p.yBodyRot),head=Math.toRadians(p.getYHeadRot());
        double pitch=Math.toRadians(p.getXRot());
        double stride=Math.cos(p.walkAnimation.position()*.6662)*Math.min(1,p.walkAnimation.speed());
        double swing=Math.sin(p.getAttackAnim(1)*Math.PI);
        double lean=p.isCrouching()?.45:0;
        int arm=appearance.model()==PlayerModelType.SLIM?3:4;
        part(p,PlayerModelPart.JACKET,16,16,16,32,8,12,4,body,lean,x,neck,z,0,-6);
        for (int side:new int[]{-1,1}) {
            boolean left=side>0;
            double armPitch=(p.isPassenger()?-.63:side*stride)-(!left?swing*1.45:0);
            double legPitch=p.isPassenger()?-1.45:-side*stride;
            part(p,left?PlayerModelPart.LEFT_SLEEVE:PlayerModelPart.RIGHT_SLEEVE,
                left?32:40,left?48:16,left?48:40,left?48:32,arm,12,4,
                body,armPitch,x,neck-.125,z,side*(4+arm*.5),-4);
            part(p,left?PlayerModelPart.LEFT_PANTS_LEG:PlayerModelPart.RIGHT_PANTS_LEG,
                left?16:0,left?48:16,0,left?48:32,4,12,4,
                body,legPitch,x,neck-.75,z,side*2,-6);
        }
        double relative=Math.atan2(Math.sin(head-body),Math.cos(head-body));
        double limit=Math.toRadians(80);
        head=body+Math.clamp(relative+look.yaw,-limit,limit);
        pitch=Math.clamp(pitch+look.pitch,-Math.PI/2,Math.PI/2);
        part(p,PlayerModelPart.HAT,0,0,32,0,8,8,8,head,pitch,x,neck,z,0,4);
        return raster.frame();
    }
}
