package pixelpc.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.core.Direction;
import org.joml.Vector3f;
import pixelpc.client.AssemblyRenderer.Mesh;

// Built once per installed item and distance band, never for inventory or workshop previews.
final class InstalledDetail {
    private static final int[] BLADES={0,5,7,9,7,9};
    private final BakedQuad.MaterialInfo material;
    private final List<BakedQuad> frame=new ArrayList<>(), rotor=new ArrayList<>();

    static Mesh reduce(int id,Mesh source,boolean far) {
        if (id>5) return electronics(source,id>=9,far);
        var fan=new InstalledDetail(source.frame().getFirst().materialInfo());
        fan.build(id,far);
        return new Mesh(List.copyOf(fan.frame),List.copyOf(fan.rotor));
    }

    // tools/components.py exports six consecutive faces per box. Keep whole parts,
    // including thin, long light bars, instead of punching holes in the visible faces.
    private static Mesh electronics(Mesh source,boolean memory,boolean far) {
        var faces=source.frame();
        if (faces.size()%6!=0) return source;
        var kept=new ArrayList<BakedQuad>();
        float min=far?4f:1.2f;
        for (int i=0;i<faces.size();i+=6) {
            var box=faces.subList(i,i+6);
            float span=0;
            for (var face:box) span=Math.max(span,face.position0().distanceSquared(face.position2()));
            // DIMM light bars sit just outside the heat spreader at x=2.39 model pixels.
            boolean lightBar=memory && box.getFirst().position0().x()>=.5f+2.38f/16;
            if (i==0 || lightBar || span>=min*min/256) kept.addAll(box);
        }
        return new Mesh(List.copyOf(kept),List.of());
    }

    private InstalledDetail(BakedQuad.MaterialInfo material) { this.material=material; }
    private static Vector3f point(double x,double y,double z) {
        return new Vector3f((float)x,(float)y,(float)z).mul(1f/16).add(.5f,.5f,.5f);
    }
    private static Vector3f polar(double radius,double angle,double z) {
        return point(radius*Math.cos(angle),radius*Math.sin(angle),z);
    }
    private static Vector3f edge(double angle,double z) {
        return polar(6/Math.max(Math.abs(Math.sin(angle)),Math.abs(Math.cos(angle))),angle,z);
    }
    private static Vector3f rail(double angle,double z) {
        return polar(6.01/Math.max(Math.abs(Math.sin(angle)),Math.abs(Math.cos(angle))),angle,z);
    }
    private void quad(List<BakedQuad> out,int color,Vector3f a,Vector3f b,Vector3f c,Vector3f d) {
        // Sample the centre of the original fan palette cell (tools/fans.mjs).
        var sprite=material.sprite();
        long uv=UVPair.pack(sprite.getU((color%8+.5f)/8),sprite.getV((color/8+.5f)/8));
        var n=new Vector3f(b).sub(a).cross(new Vector3f(c).sub(a));
        var side=Direction.getApproximateNearest(n.x,n.y,n.z);
        out.add(new BakedQuad(a,b,c,d,uv,uv,uv,uv,side,material));
    }
    private void build(int id,boolean far) {
        int segments=far?8:16;
        double depth=id==4?1.35:1.25;
        double radius=id==4?5.29:id==5?5.12:5.45;
        for (int i=0;i<segments;i++) {
            double a=Math.TAU*i/segments,b=Math.TAU*(i+1)/segments;
            int led=8+i*48/segments;
            var p=polar(radius,a,-depth);
            var q=polar(radius,b,-depth);
            var r=polar(radius,b,depth);
            var s=polar(radius,a,depth);
            quad(frame,0,edge(a,-depth),p,q,edge(b,-depth));
            quad(frame,2,edge(a,depth),edge(b,depth),r,s);
            quad(frame,2,p,s,r,q);
            if (id>=4) quad(frame,led,polar(5.66,a,-depth-.01),p,q,polar(5.66,b,-depth-.01));
        }
        for (int i=0;i<4;i++) {
            double a=(2*i-1)*Math.PI/4,b=a+Math.PI/2;
            quad(frame,0,edge(a,-depth),edge(b,-depth),edge(b,depth),edge(a,depth));
            if (id>=4) {
                int sections=far?1:4;
                for (int j=0;j<sections;j++) {
                    double u=a+.14+(b-a-.28)*j/sections,v=u+(b-a-.28)/sections;
                    quad(frame,8+i*12+j*12/sections,rail(u,-.31),rail(v,-.31),rail(v,.31),rail(u,.31));
                }
            }
        }
        int blades=BLADES[id];
        double step=Math.TAU/blades;
        for (int i=0;i<blades;i++) {
            double a=step*i;
            var p=polar(1.2,a,-.35);
            var q=polar(radius-.22,a+.36,-.27);
            var r=polar(radius-.22,a+.36+.65*step,.24);
            var s=polar(1.2,a+.87*step,.37);
            quad(rotor,3,p,q,r,s);
            quad(rotor,3,s,r,q,p);
        }
        for (int i=0;i<4;i++) {
            double a=i*Math.PI/2;
            quad(rotor,0,point(0,0,-.6),polar(1.7,a+Math.PI/2,-.6),
                polar(1.7,a+Math.PI/4,-.6),polar(1.7,a,-.6));
            quad(frame,2,point(0,0,.6),polar(1.7,a,.6),polar(1.7,a+Math.PI/4,.6),polar(1.7,a+Math.PI/2,.6));
        }
        quad(rotor,5,point(-.7,-.7,-.64),point(-.7,.7,-.64),point(.7,.7,-.64),point(.7,-.7,-.64));
    }
}
