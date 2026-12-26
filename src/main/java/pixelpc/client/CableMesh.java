package pixelpc.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Vector3f;
import pixelpc.Cables;

/** Model coordinates match the side-on cable editor. */
final class CableMesh {
    static final String[] NAME={"24-pin","CPU 8-pin","PCIe","SATA","CPU_FAN","SYS_FAN","POWER SW"};
    static final int[] COLOR={0xffffae50,0xff79c5ff,0xffe988af,0xffac98fa,0xff68d9bf,0xffb2dc70,0xffef8069};
    private static final float[] Y={10,12.4f,6.9f,7.8f,12.3f,9.5f,5.85f};
    private static final float[] Z={7.8f,13.5f,9.8f,5.1f,10,13.6f,7.1f};
    static float y(int c,int i) { return Y[i]-(c==2?0:.55f); }
    static float z(int c,int i) { return Z[i]-(c==2?0:.86f); }
    private record Quad(Vector3f a,Vector3f b,Vector3f c,Vector3f d,Vector3f n,int color) {}
    private static final Quad[][] CACHE=new Quad[3*4*Cables.COUNT][];
    static void draw(PoseStack.Pose pose,VertexConsumer out,int light,int chassis,int bits) {
        for (int i=0;i<Cables.COUNT;i++) if (Cables.has(bits,i)) {
            boolean rear=Cables.has(bits,i+Cables.REAR),tie=Cables.has(bits,i+Cables.TIE);
            int key=(4*chassis+(rear?2:0)+(tie?1:0))*Cables.COUNT+i;
            if (CACHE[key]==null) CACHE[key]=path(chassis,i,rear,tie);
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
    private static Quad[] path(int chassis,int i,boolean rear,boolean tie) {
        var faces=new java.util.ArrayList<Quad>();
        float y=y(chassis,i),z=z(chassis,i),rail=rear?5.45f:9.45f;
        float startY=i==4?10.6f:i==5?11.2f:i==6?13:3.5f;
        float startZ=i==4?11.6f:i==5?13.8f:i==6?3:9+i*.55f;
        float bend=rear?7.1f+i*.25f:tie?13.2f-i*.18f:4.6f+i*.52f;
        var path=new Vector3f[]{new Vector3f(8,startY,startZ),new Vector3f(rail,startY,bend),
            new Vector3f(rail,(startY+y)*.5f-(tie?0:.7f),bend),new Vector3f(rail,y,z),
            new Vector3f(i==2?8.8f:6.45f,y,z)};
        float r=i==0 || i==2?.13f:.078f;
        for (int k=1;k<path.length;k++) {
            var a=path[k-1];
            var b=path[k];
            if (a.distanceSquared(b)<.0001f) continue;
            segment(faces,a,b,r,COLOR[i]);
            if (tie && k==3) segment(faces,a.lerp(b,.38f,new Vector3f()),a.lerp(b,.48f,new Vector3f()),r+.05f,0xffeef5fc);
            if (k==4) segment(faces,a.lerp(b,.8f,new Vector3f()),b,r+.08f,0xff424957);
        }
        return faces.toArray(Quad[]::new);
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
