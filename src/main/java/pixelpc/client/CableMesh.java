package pixelpc.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Vector3f;
import pixelpc.Cables;
import pixelpc.Fan;

/** Model coordinates match the side-on cable editor. */
final class CableMesh {
    static final String[] NAME={"24-pin","CPU 8-pin","PCIe","SATA","CPU_FAN","SYS_FAN","POWER SW"};
    static final int[] COLOR={0xffffae50,0xff79c5ff,0xffe988af,0xffac98fa,0xff68d9bf,0xffb2dc70,0xffef8069};
    private static final float[] Y={10,12.4f,6.9f,7.8f,12.3f,9.5f,5.85f};
    private static final float[] Z={7.8f,13.5f,9.8f,5.1f,10,13.6f,7.1f};
    static float y(int c,int i) { return Y[i]-(c==2?0:.55f); }
    static float z(int c,int i) { return Z[i]-(c==2?0:.86f); }
    private record Quad(Vector3f a,Vector3f b,Vector3f c,Vector3f d,Vector3f n,int color) {}
    private static final Quad[][] CACHE=new Quad[3*4*(Cables.COUNT+Fan.CPU)][];
    static void draw(PoseStack.Pose pose,VertexConsumer out,int light,int chassis,int bits,int models) {
        int fan=0;
        while (fan<Fan.count(chassis)-1 && ((models>>>(3*fan))&7)==0) fan++;
        for (int i=0;i<Cables.COUNT;i++) if (Cables.has(bits,i)) {
            boolean rear=Cables.has(bits,i+Cables.REAR),tie=Cables.has(bits,i+Cables.TIE);
            int key=(4*chassis+(rear?2:0)+(tie?1:0))*(Cables.COUNT+Fan.CPU)
                +(i==Cables.SYS?Cables.COUNT+fan:i);
            if (CACHE[key]==null) CACHE[key]=path(chassis,i,rear,tie,fan);
            for (var q:CACHE[key]) {
                vertex(pose,out,light,q,q.a,0,0);
                vertex(pose,out,light,q,q.b,1,0);
                vertex(pose,out,light,q,q.c,1,1);
                vertex(pose,out,light,q,q.d,0,1);
            }
        }
    }
    private static void vertex(PoseStack.Pose pose,VertexConsumer out,int light,Quad q,Vector3f p,float u,float v) {
        out.addVertex(pose,p.x,p.y,p.z).setColor(q.color).setUv(u,v)
            .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose,q.n.x,q.n.y,q.n.z);
    }
    private static final int SLEEVE=0xff414956, BOOT=0xff20252d, CLIP=0xffbec6cc;
    private static Vector3f at(float x,float y,float z) { return new Vector3f(x,y,z); }

    // X grows from the opaque tray towards the window. The hidden run stops at
    // each grommet. Drawing it behind the tray would put it outside Prism.
    private static Quad[] path(int c,int i,boolean rear,boolean tie,int fan) {
        var faces=new java.util.ArrayList<Quad>();
        var points=new java.util.ArrayList<Vector3f>();
        float y=y(c,i),z=z(c,i),dy=c==2?0:-.55f,dz=c==2?0:-.86f;
        float x=switch(i) {
            case Cables.GPU -> 9.54f;
            case Cables.SATA -> 7.25f;
            case Cables.ATX -> 6.84f;
            default -> 6.42f;
        };
        float r=switch(i) {
            case Cables.ATX -> .17f;
            case Cables.GPU,Cables.EPS -> .125f;
            default -> .09f;
        };
        float side=tie?8.55f:9.63f;
        float entry=5.42f+dz;
        if (i==Cables.CPU || i==Cables.SYS) {
            var mount=Fan.mount(c,i==Cables.CPU?Fan.CPU:fan);
            float ax=mount.x(),ay=mount.y(),az=mount.z(),edge=mount.size()*.4f;
            if (i==Cables.CPU) { ay+=edge; az-=edge; }
            else if (mount.pitch()!=0) { ax-=edge; az+=edge; }
            else { ax-=edge; ay-=edge; }
            points.add(at(ax,ay,az));
            float rail=rear?6.24f:tie?7.14f:8.38f;
            if (i==Cables.CPU) {
                points.add(at(ax,ay+.41f,az));
                points.add(at(rail,ay+.41f,z));
            } else {
                points.add(at(rail,ay,az));
                if (rear) {
                    segment(faces,points.get(0),points.get(1),r,SLEEVE);
                    points.clear();
                    points.add(at(6.16f,y+.65f,z+.45f));
                } else {
                    float level=ay>y?y+.55f:y-.55f;
                    points.add(at(rail,ay,z+.42f));
                    points.add(at(rail,level,z+.42f));
                }
            }
        } else if (rear) {
            // Only the short service loops between the tray and the plugs show.
            float outletZ=switch(i) {
                case Cables.GPU -> 7.2f+dz;
                case Cables.EPS -> z+.57f;
                case Cables.SATA -> z-.5f;
                default -> z-.74f;
            };
            float outletY=i==Cables.GPU?y+.57f:y+(i==Cables.EPS?.64f:-.64f);
            points.add(at(6.12f,outletY,outletZ));
            points.add(at(x+.64f,outletY,outletZ));
            if (i==Cables.GPU) points.add(at(x+.64f,outletY,z));
        } else if (i==Cables.POWER) {
            points.add(at(8.35f,13.15f+dy,3.54f+dz));
            points.add(at(side,13.15f+dy,4.39f+dz));
            points.add(at(side,y+.35f,4.39f+dz));
        } else {
            float lane=entry+i*.43f;
            float floor=c==2?5.02f:3.22f;
            points.add(at(7.55f,floor,lane));
            points.add(at(side,floor+.52f,lane));
            if (i==Cables.EPS) {
                points.add(at(side,12.98f+dy,lane));
                points.add(at(side,12.98f+dy,z));
            } else if (i==Cables.GPU) {
                points.add(at(10.13f,floor+.75f,lane));
                points.add(at(10.13f,y-.34f,z));
            } else points.add(at(side,y-.48f,lane));
        }
        if (rear && i!=Cables.CPU) {
            var hole=points.getFirst();
            block(faces,5.91f,6.29f,hole.y,hole.z,r+.13f,r+.09f,BOOT);
        }
        points.add(at(x+.55f,y,z));
        points.add(at(x,y,z));
        int longest=1;
        for (int k=1;k<points.size();k++) {
            var a=points.get(k-1);
            var b=points.get(k);
            if (a.distanceSquared(b)<.0001f) continue;
            if (a.distanceSquared(b)>points.get(longest-1).distanceSquared(points.get(longest))) longest=k;
            segment(faces,a,b,r,SLEEVE);
            if (k==1) segment(faces,a,a.lerp(b,Math.min(.22f,.24f/a.distance(b)),new Vector3f()),r+.032f,COLOR[i]);
        }
        if (tie) {
            var a=points.get(longest-1);
            var b=points.get(longest);
            segment(faces,a.lerp(b,.48f,new Vector3f()),a.lerp(b,.48f+.11f/a.distance(b),new Vector3f()),r+.045f,CLIP);
        }
        // Two-tone keyed connector with an end face visible from the window.
        float w=r*1.7f,h=i==Cables.ATX?.52f:w;
        block(faces,x-.24f,x+.32f,y,z,h,w,BOOT);
        block(faces,x+.27f,x+.44f,y,z,h*.82f,w*.82f,COLOR[i]);
        block(faces,x+.44f,x+.55f,y,z,r,r,SLEEVE);
        return faces.toArray(Quad[]::new);
    }
    private static void block(java.util.List<Quad> faces,float left,float right,float y,float z,float h,float w,int color) {
        var a=at(left,y-h,z-w).div(16);
        var b=at(left,y+h,z-w).div(16);
        var c=at(left,y+h,z+w).div(16);
        var d=at(left,y-h,z+w).div(16);
        var dx=at((right-left)/16,0,0);
        var e=new Vector3f(a).add(dx);
        var f=new Vector3f(b).add(dx);
        var g=new Vector3f(c).add(dx);
        var k=new Vector3f(d).add(dx);
        faces.add(new Quad(e,f,g,k,at(1,0,0),color));
        faces.add(new Quad(a,d,c,b,at(-1,0,0),color));
        faces.add(new Quad(b,c,g,f,at(0,1,0),color));
        faces.add(new Quad(a,e,k,d,at(0,-1,0),color));
        faces.add(new Quad(d,k,g,c,at(0,0,1),color));
        faces.add(new Quad(a,b,f,e,at(0,0,-1),color));
    }
    private static void segment(java.util.List<Quad> faces,Vector3f a,Vector3f b,float radius,int color) {
        var axis=new Vector3f(b).sub(a).normalize();
        var u=new Vector3f(axis).cross(Math.abs(axis.y)>.9f?1:0,Math.abs(axis.y)>.9f?0:1,0).normalize();
        var v=new Vector3f(axis).cross(u);
        Vector3f[] ring={u,v,new Vector3f(u).negate(),new Vector3f(v).negate()};
        for (int k=0;k<4;k++) {
            var first=ring[k];
            var last=ring[(k+1)%4];
            faces.add(new Quad(point(a,first,radius),point(a,last,radius),point(b,last,radius),
                point(b,first,radius),new Vector3f(first).add(last).normalize(),color));
        }
    }
    private static Vector3f point(Vector3f p,Vector3f side,float r) {
        return new Vector3f(p).fma(r,side).div(16);
    }
}
