package pixelpc.client.cinema;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.OrderedSubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import pixelpc.cinema.CinemaState;
import pixelpc.cinema.ProjectorBlock;
import pixelpc.cinema.ScreenArea;

// Draws the picture as one rectangle over all panels, the light around it and the beam. Only the
// game's own render types are used, so nothing depends on shader packs and nothing breaks them.
final class CinemaRenderer {
    private static final Identifier WHITE=Identifier.fromNamespaceAndPath("pixelpc","textures/misc/cinema_white.png");
    private static final int FULL=0xf000f0;
    // The dark frame of the outer panels covers one pixel on every side.
    static final double BORDER=1.0/16;
    private final CinemaClient client;
    static long nanos;
    static int frames;

    private CinemaRenderer(CinemaClient client) { this.client=client; }
    static void register(CinemaClient client) {
        var renderer=new CinemaRenderer(client);
        LevelRenderEvents.COLLECT_SUBMITS.register(renderer::draw);
    }

    // A rectangle on the cloth in blocks, u to the right and v up, slightly in front of the panels.
    private record Plane(ScreenArea area,Vec3 eye,double lift) {
        Vector3f at(double u,double v,double layer) {
            var p=area.point(u+BORDER,v+BORDER);
            double d=lift*(1+layer);
            return new Vector3f((float)(p.x-eye.x+area.facing().getStepX()*d),(float)(p.y-eye.y),(float)(p.z-eye.z+area.facing().getStepZ()*d));
        }
    }

    private void draw(LevelRenderContext context) {
        if (client.screens().isEmpty()) return;
        long begin=System.nanoTime();
        var mc=Minecraft.getInstance();
        var camera=context.levelState().cameraRenderState;
        for (var s:client.screens()) {
            var area=s.area();
            if (area==null || !s.projector.on() && s.power<=0) { s.fade(begin); continue; }
            if (s.state().stream==0 && covered(s)) { s.fade(begin); continue; }
            var center=area.center();
            double distance=center.distanceTo(camera.pos);
            if (distance>client.prefs().distance+area.width()) { s.fade(begin); continue; }
            boolean front=area.inFront(camera.pos) && camera.cullFrustum.isVisible(area.bounds());
            // A picture behind the player is not even uploaded.
            if (front && s.visible) s.see();
            if (front) {
                s.update(client,begin);
                if (s.power>0) picture(context,s,area,camera,distance);
            } else s.fade(begin);
            if (s.power>0 && s.state().beam && client.prefs().beam) beam(mc,context,s,area,camera);
            else if (s.power>0) lens(context,s,area,camera);
        }
        nanos+=System.nanoTime()-begin;
        frames++;
    }

    // Another projector runs a show on the same cloth.
    private boolean covered(Screening s) {
        for (var o:client.screens()) if (o!=s && o.state().stream!=0 && s.area().equals(o.area())) return true;
        return false;
    }

    private static void quad(VertexConsumer v,PoseStack.Pose pose,Vector3f a,Vector3f b,Vector3f c,Vector3f d,int ca,int cb,int cc,int cd,float u0,float v0,float u1,float v1,Vector3f n) {
        vertex(v,pose,a,ca,u0,v1,n);
        vertex(v,pose,b,cb,u1,v1,n);
        vertex(v,pose,c,cc,u1,v0,n);
        vertex(v,pose,d,cd,u0,v0,n);
    }
    private static void vertex(VertexConsumer v,PoseStack.Pose pose,Vector3f p,int color,float u,float w,Vector3f n) {
        v.addVertex(pose,p.x,p.y,p.z).setColor(color).setUv(u,w).setOverlay(net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY).setLight(FULL).setNormal(pose,n.x,n.y,n.z);
    }
    private static int gray(float x) { int c=Math.clamp((int)(x*255),0,255); return 0xff000000|c<<16|c<<8|c; }
    private static int rgb(float r,float g,float b,float a) {
        return Math.clamp((int)(a*255),0,255)<<24|Math.clamp((int)(r*255),0,255)<<16|Math.clamp((int)(g*255),0,255)<<8|Math.clamp((int)(b*255),0,255);
    }

    // The part of the screen covered by the picture and the part of the picture that is shown.
    record Fitted(double u0,double v0,double u1,double v1,float s0,float t0,float s1,float t1) {}
    static Fitted fit(CinemaState.Fit fit,double w,double h,double pictureAspect) {
        double screen=w/h;
        if (fit==CinemaState.Fit.STRETCH || Math.abs(screen/pictureAspect-1)<.004) return new Fitted(0,0,w,h,0,0,1,1);
        if (fit==CinemaState.Fit.FILL) {
            if (screen>pictureAspect) { float cut=(float)(1-pictureAspect/screen)/2; return new Fitted(0,0,w,h,0,cut,1,1-cut); }
            float cut=(float)(1-screen/pictureAspect)/2;
            return new Fitted(0,0,w,h,cut,0,1-cut,1);
        }
        if (screen>pictureAspect) { double side=(w-h*pictureAspect)/2; return new Fitted(side,0,w-side,h,0,0,1,1); }
        double side=(h-w/pictureAspect)/2;
        return new Fitted(0,side,w,h-side,0,0,1,1);
    }

    private void picture(LevelRenderContext context,Screening s,ScreenArea area,CameraRenderState camera,double distance) {
        // Farther away the depth buffer is less exact, so the picture stands off a little more.
        var plane=new Plane(area,camera.pos,.004+distance*.0005);
        var normal=new Vector3f(area.facing().getStepX(),0,area.facing().getStepZ());
        double w=area.width()-2*BORDER,h=area.height()-2*BORDER;
        float power=s.power*s.power*(3-2*s.power);
        var collector=context.submitNodeCollector();
        var texture=s.texture();
        boolean shown=s.notice==Screening.Notice.NONE && texture!=null && texture.ready();
        // Unlit parts of the cloth: a projector cannot make real black, but nearly.
        int top=shown?gray(.022f*power):rgb(.045f*power,.075f*power,.14f*power,1),low=shown?top:rgb(.02f*power,.03f*power,.065f*power,1);
        float open=Math.min(1,power*1.15f);
        // At power-on the light grows from the middle like an opening shutter.
        double cut=(1-open)*h*.5;
        collector.submitCustomGeometry(context.poseStack(),RenderTypes.beaconBeam(WHITE,false),(pose,v)->
            quad(v,pose,plane.at(0,cut,0),plane.at(w,cut,0),plane.at(w,h-cut,0),plane.at(0,h-cut,0),low,low,top,top,0,0,1,1,normal));
        if (shown) {
            var f=fit(s.state().fit,w,h,texture.width()/(double)texture.height());
            int color=gray(power);
            double y0=Math.max(f.v0,cut),y1=Math.min(f.v1,h-cut);
            float t1=(float)(f.t1-(y0-f.v0)/(f.v1-f.v0)*(f.t1-f.t0)),t0=(float)(f.t0+(f.v1-y1)/(f.v1-f.v0)*(f.t1-f.t0));
            if (y1>y0) collector.submitCustomGeometry(context.poseStack(),texture.type(),(pose,v)->
                quad(v,pose,plane.at(f.u0,y0,1),plane.at(f.u1,y0,1),plane.at(f.u1,y1,1),plane.at(f.u0,y1,1),color,color,color,color,f.s0,t0,f.s1,t1,normal));
            pointer(context,s,plane,f,normal,power,collector);
        } else notice(context,s,plane,area,power,collector);
        if (client.prefs().glow) glow(context,s,plane,w,h,power,collector);
    }

    private void pointer(LevelRenderContext context,Screening s,Plane plane,Fitted f,Vector3f normal,float power,OrderedSubmitNodeCollector collector) {
        double x,y;
        var host=client.hostAt(s.pos);
        var viewer=client.viewer(s.state().stream);
        if (host!=null) { x=host.pointerX(); y=host.pointerY(); }
        else if (viewer!=null) { x=viewer.pointerX; y=viewer.pointerY; }
        else return;
        if (x<0) return;
        double u=f.u0+(x-f.s0)/(f.s1-f.s0)*(f.u1-f.u0),v=f.v1-(y-f.t0)/(f.t1-f.t0)*(f.v1-f.v0),size=(f.v1-f.v0)/26;
        if (u<0 || v<size*.3 || u>plane.area.width()-2*BORDER-size*.3 || v>plane.area.height()-2*BORDER) return;
        collector.submitCustomGeometry(context.poseStack(),RenderTypes.beaconBeam(WHITE,false),(pose,out)->{
            arrow(out,pose,plane,u-size*.06,v+size*.12,size*1.22,2,gray(.05f*power),normal);
            arrow(out,pose,plane,u,v,size,3,gray(power),normal);
        });
    }
    private static void arrow(VertexConsumer out,PoseStack.Pose pose,Plane p,double u,double v,double s,double layer,int c,Vector3f n) {
        // Head of the arrow as two triangles, each a quad with a doubled corner, and the shaft.
        quad(out,pose,p.at(u,v-s,layer),p.at(u+s*.28,v-s*.72,layer),p.at(u,v,layer),p.at(u,v,layer),c,c,c,c,0,0,1,1,n);
        quad(out,pose,p.at(u+s*.28,v-s*.72,layer),p.at(u+s*.7,v-s*.7,layer),p.at(u,v,layer),p.at(u,v,layer),c,c,c,c,0,0,1,1,n);
        quad(out,pose,p.at(u+s*.34,v-s*1.12,layer),p.at(u+s*.52,v-s*1.04,layer),p.at(u+s*.36,v-s*.66,layer),p.at(u+s*.2,v-s*.72,layer),c,c,c,c,0,0,1,1,n);
    }

    private void notice(LevelRenderContext context,Screening s,Plane plane,ScreenArea area,float power,OrderedSubmitNodeCollector collector) {
        if (power<.35f) return;
        var font=Minecraft.getInstance().font;
        var lines=Notices.lines(s,client);
        var pose=context.poseStack();
        double w=area.width()-2*BORDER,h=area.height()-2*BORDER;
        // The text fits the screen whatever its size.
        int wide=1;
        for (var line:lines) wide=Math.max(wide,font.width(line));
        float scale=(float)Math.min(w*.84/wide,h*.62/(lines.size()*13));
        scale=Math.min(scale,(float)(h/46));
        int alpha=Math.clamp((int)((power-.35f)/.65f*255),8,255);
        for (int i=0;i<lines.size();i++) {
            var line=lines.get(i);
            float size=scale;
            double y=h/2+((lines.size()-1)/2.0-i)*13*scale+4.5*size;
            var at=plane.at(w/2,y,2);
            pose.pushPose();
            pose.translate(at.x,at.y,at.z);
            var right=ScreenArea.right(area.facing());
            pose.mulPose(new Matrix4f(right.getStepX(),0,right.getStepZ(),0, 0,1,0,0, area.facing().getStepX(),0,area.facing().getStepZ(),0, 0,0,0,1));
            pose.scale(size,-size,size);
            int color=(i==0?0xffffff:0x9fb8dd)|alpha<<24;
            collector.submitText(pose,-font.width(line)/2f,0,net.minecraft.util.FormattedCharSequence.forward(line,net.minecraft.network.chat.Style.EMPTY),false,
                Font.DisplayMode.POLYGON_OFFSET,FULL,color,0,0);
            pose.popPose();
        }
        // A thin line runs while something is loading.
        float share=s.notice==Screening.Notice.MODULE?MediaRuntime.progress():s.notice==Screening.Notice.CONNECTING || s.notice==Screening.Notice.STARTING?-1:-2;
        if (share<-1) return;
        double bar=w*.4,from=(w-bar)/2,y=h/2-(lines.size()/2.0+.6)*13*scale,thick=scale*2;
        double a=share<0?(Clock.now()%1600)/1600.0*1.3-.3:0,b=share<0?a+.3:share;
        var normal=new Vector3f(area.facing().getStepX(),0,area.facing().getStepZ());
        collector.submitCustomGeometry(pose,RenderTypes.beaconBeam(WHITE,false),(p,v)->{
            quad(v,p,plane.at(from,y,1),plane.at(from+bar,y,1),plane.at(from+bar,y+thick,1),plane.at(from,y+thick,1),0xff1d2c4a,0xff1d2c4a,0xff1d2c4a,0xff1d2c4a,0,0,1,1,normal);
            double x0=from+bar*Math.clamp(a,0,1),x1=from+bar*Math.clamp(b,0,1);
            if (x1>x0) quad(v,p,plane.at(x0,y,2),plane.at(x1,y,2),plane.at(x1,y+thick,2),plane.at(x0,y+thick,2),0xff6fb7ff,0xff6fb7ff,0xff6fb7ff,0xff6fb7ff,0,0,1,1,normal);
        });
    }

    // Light that spills onto the wall next to the screen, in the average color of the picture.
    private void glow(LevelRenderContext context,Screening s,Plane plane,double w,double h,float power,OrderedSubmitNodeCollector collector) {
        var t=s.texture();
        boolean shown=s.notice==Screening.Notice.NONE && t!=null;
        float r=shown?t.red:.1f,g=shown?t.green:.16f,b=shown?t.blue:.3f,a=.34f*power;
        if (r+g+b<.03f) return;
        double e=Math.clamp(h*.16,.4,1.6);
        int near=rgb(r,g,b,a),none=near&0xffffff;
        collector.submitCustomGeometry(context.poseStack(),RenderTypes.lightning(),(pose,v)->{
            strip(v,pose,plane,-e,0,0,h,none,near,near,none);
            strip(v,pose,plane,w,0,w+e,h,near,none,none,near);
            strip(v,pose,plane,0,h,w,h+e,near,near,none,none);
            strip(v,pose,plane,0,-e,w,0,none,none,near,near);
            strip(v,pose,plane,-e,h,0,h+e,none,near,none,none);
            strip(v,pose,plane,w,h,w+e,h+e,near,none,none,none);
            strip(v,pose,plane,-e,-e,0,0,none,none,near,none);
            strip(v,pose,plane,w,-e,w+e,0,none,none,none,near);
        });
    }
    private static void strip(VertexConsumer v,PoseStack.Pose pose,Plane p,double u0,double v0,double u1,double v1,int a,int b,int c,int d) {
        point(v,pose,p.at(u0,v0,0),a);
        point(v,pose,p.at(u1,v0,0),b);
        point(v,pose,p.at(u1,v1,0),c);
        point(v,pose,p.at(u0,v1,0),d);
    }
    private static void point(VertexConsumer v,PoseStack.Pose pose,Vector3f p,int color) { v.addVertex(pose,p.x,p.y,p.z).setColor(color); }

    // The beam is a few nested pyramids of faint light with drifting dust. No texture, no shader,
    // about three hundred vertices.
    private static final int LAYERS=9;
    private void beam(Minecraft mc,LevelRenderContext context,Screening s,ScreenArea area,CameraRenderState camera) {
        var from=ProjectorBlock.lens(s.pos,s.projector.getBlockState());
        if (from.distanceTo(camera.pos)>72 && area.center().distanceTo(camera.pos)>72 || !area.inFront(from)) return;
        var box=new AABB(from,from).minmax(area.bounds());
        if (!camera.cullFrustum.isVisible(box)) return;
        var t=s.texture();
        boolean shown=s.notice==Screening.Notice.NONE && t!=null && t.ready();
        double w=area.width()-2*BORDER,h=area.height()-2*BORDER;
        var f=shown?fit(s.state().fit,w,h,t.width()/(double)t.height()):new Fitted(0,0,w,h,0,0,1,1);
        float r=shown?.35f+.65f*t.red:.35f,g=shown?.35f+.65f*t.green:.45f,b=shown?.35f+.65f*t.blue:.7f;
        // In daylight a real beam is hardly visible.
        var middle=net.minecraft.core.BlockPos.containing(from.lerp(area.center(),.4));
        int sky=mc.level.getBrightness(LightLayer.SKY,middle)-mc.level.getSkyDarken(),lamp=mc.level.getBrightness(LightLayer.BLOCK,middle);
        float dark=1-Math.clamp(Math.max(sky,lamp*.8f)/15f,0f,1f);
        float strength=s.power*s.state().brightness/100f*(.12f+.88f*dark*dark)*(shown?.55f+.45f*(t.red+t.green+t.blue)/3:.55f);
        var eye=camera.pos;
        var o=new Vector3f((float)(from.x-eye.x),(float)(from.y-eye.y),(float)(from.z-eye.z));
        var plane=new Plane(area,eye,.03);
        double cu=(f.u0+f.u1)/2,cv=(f.v0+f.v1)/2,hu=(f.u1-f.u0)/2,hv=(f.v1-f.v0)/2;
        var side=ScreenArea.right(area.facing());
        context.submitNodeCollector().submitCustomGeometry(context.poseStack(),RenderTypes.lightning(),(pose,v)->{
            for (int layer=0;layer<LAYERS;layer++) {
                float k=1-layer*.9f/LAYERS;
                var c=new Vector3f[]{plane.at(cu-hu*k,cv-hv*k,0),plane.at(cu+hu*k,cv-hv*k,0),plane.at(cu+hu*k,cv+hv*k,0),plane.at(cu-hu*k,cv+hv*k,0)};
                int near=rgb(r,g,b,.5f/LAYERS*strength),far=near&0xffffff;
                float mouth=.05f*k;
                var m=new Vector3f[4];
                for (int i=0;i<4;i++) {
                    float x=(i==0 || i==3?-mouth:mouth),y=i<2?-mouth:mouth;
                    m[i]=new Vector3f(o.x+side.getStepX()*x,o.y+y,o.z+side.getStepZ()*x);
                }
                for (int i=0;i<4;i++) {
                    int j=(i+1)%4;
                    point(v,pose,m[i],near);
                    point(v,pose,m[j],near);
                    point(v,pose,c[j],far);
                    point(v,pose,c[i],far);
                }
            }
            if (strength>.12f) dust(v,pose,camera,o,plane,cu,cv,hu,hv,r,g,b,strength,s.pos.hashCode());
        });
        lens(context,s,area,camera);
    }

    private static float hash(int n) {
        n=(n^61)^(n>>>16);
        n*=9;
        n^=n>>>4;
        n*=0x27d4eb2d;
        return ((n^n>>>15)&0xffffff)/(float)0xffffff;
    }
    private static void dust(VertexConsumer v,PoseStack.Pose pose,CameraRenderState camera,Vector3f o,Plane plane,double cu,double cv,double hu,double hv,float r,float g,float b,float strength,int seed) {
        double time=(Clock.now()%600_000)/1000.0;
        var right=new Vector3f(1,0,0).rotate(camera.orientation);
        var up=new Vector3f(0,1,0).rotate(camera.orientation);
        for (int i=0;i<44;i++) {
            float a=hash(seed+i*7),c=hash(seed+i*13+1),d=hash(seed+i*17+2);
            double along=.08+.88*((a+time*.006*(.4+c))%1),x=Math.sin(time*.13*(1+c)+d*40)*.18+(c*2-1)*.78,y=Math.sin(time*.1*(1+a)+a*50)*.16+(d*2-1)*.78-((time*.01*c)%.2);
            var end=plane.at(cu+hu*x,cv+hv*y,0);
            var p=new Vector3f(o).lerp(end,(float)along);
            float distance=p.length();
            if (distance<.25f || distance>26) continue;
            float size=(.006f+.012f*d)*Math.min(1.6f,.5f+distance*.08f);
            float light=strength*(float)(.75*(1-along*.8)*(.55+.45*Math.sin(time*(1+d*2)+a*30)))*Math.min(1,(26-distance)/8);
            int color=rgb(r,g,b,light);
            for (int k=0;k<4;k++) {
                float sx=(k==0 || k==3?-size:size),sy=k<2?-size:size;
                v.addVertex(pose,p.x+right.x*sx+up.x*sy,p.y+right.y*sx+up.y*sy,p.z+right.z*sx+up.z*sy).setColor(color);
            }
        }
    }

    // The glass shines, and more so when somebody looks straight into it.
    private void lens(LevelRenderContext context,Screening s,ScreenArea area,CameraRenderState camera) {
        var from=ProjectorBlock.lens(s.pos,s.projector.getBlockState());
        double distance=from.distanceTo(camera.pos);
        if (distance>48 || !camera.cullFrustum.isVisible(new AABB(from,from).inflate(.4))) return;
        var way=area.center().subtract(from).normalize();
        double facing=camera.pos.subtract(from).normalize().dot(way);
        if (facing<-.1) return;
        var t=s.texture();
        boolean shown=s.notice==Screening.Notice.NONE && t!=null;
        float r=shown?.6f+.4f*t.red:.65f,g=shown?.6f+.4f*t.green:.75f,b=shown?.6f+.4f*t.blue:1;
        float strength=s.power*(float)(.3+.7*Math.pow(Math.max(0,facing),3));
        var o=new Vector3f((float)(from.x-camera.pos.x+way.x*.03),(float)(from.y-camera.pos.y+way.y*.03),(float)(from.z-camera.pos.z+way.z*.03));
        var right=new Vector3f(1,0,0).rotate(camera.orientation);
        var up=new Vector3f(0,1,0).rotate(camera.orientation);
        context.submitNodeCollector().submitCustomGeometry(context.poseStack(),RenderTypes.lightning(),(pose,v)->{
            disc(v,pose,o,right,up,.085f,rgb(1,1,1,.95f*s.power),rgb(r,g,b,.5f*s.power));
            disc(v,pose,o,right,up,.2f+.35f*strength,rgb(r,g,b,.55f*strength),rgb(r,g,b,0));
        });
    }
    private static void disc(VertexConsumer v,PoseStack.Pose pose,Vector3f o,Vector3f right,Vector3f up,float radius,int middle,int rim) {
        for (int i=0;i<8;i++) {
            var p=new Vector3f[3];
            for (int k=0;k<3;k++) {
                double a=(i+k*.5)*Math.PI/4;
                float x=(float)Math.cos(a)*radius,y=(float)Math.sin(a)*radius;
                p[k]=new Vector3f(o.x+right.x*x+up.x*y,o.y+right.y*x+up.y*y,o.z+right.z*x+up.z*y);
            }
            point(v,pose,o,middle);
            point(v,pose,p[0],rim);
            point(v,pose,p[1],rim);
            point(v,pose,p[2],rim);
        }
    }
}
