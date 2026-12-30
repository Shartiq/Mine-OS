package pixelpc.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import org.joml.Vector3f;
import pixelpc.Cables;
import pixelpc.Fan;
import pixelpc.Rig;

/** Model coordinates match the side-on cable editor. */
final class CableMesh {
    static final String[] NAME={"24-pin","CPU 8-pin","PCIe","SATA","CPU_FAN","SYS_FAN","POWER SW"};
    static final int[] COLOR={0xffffae50,0xff79c5ff,0xffe988af,0xffac98fa,0xff68d9bf,0xffb2dc70,0xffef8069};
    private static final float[] Y={10,12.4f,6.9f,8.46f,12.3f,9.5f,11.86f};
    private static final float[] Z={7.8f,13.5f,9.8f,5.1f,10,13.6f,6.24f};
    static float y(int c,int i) { return Y[i]-(c==2?0:.55f); }
    static float z(int c,int i) { return Z[i]-(c==2?0:.86f); }
    private record Quad(Vector3f a,Vector3f b,Vector3f c,Vector3f d,Vector3f n,int color) {}
    // Both the inspection overlay and the solid harness use these waypoints.
    // Only the internal span between the two bushings is omitted in the world.
    record Run(Vector3f[] points,int hidden,Quad[] faces) {}
    private static final Run[] CACHE=new Run[3*4*(Cables.COUNT+Fan.CPU)];
    private static final Quad[][] PANELS=new Quad[9][];
    static Run route(int chassis,int i,boolean rear,boolean tie,int models) {
        int fan=0;
        while (fan<Fan.count(chassis)-1 && ((models>>>(3*fan))&7)==0) fan++;
        int key=(4*chassis+(rear?2:0)+(tie?1:0))*(Cables.COUNT+Fan.CPU)
            +(i==Cables.SYS?Cables.COUNT+fan:i);
        if (CACHE[key]==null) CACHE[key]=path(chassis,i,rear,tie,fan);
        return CACHE[key];
    }
    static void draw(PoseStack.Pose pose,VertexConsumer out,int light,int chassis,int bits,int models) {
        int trim=(models>>>Rig.SUPPLY_SHIFT)%3,key=3*chassis+trim;
        if (PANELS[key]==null) PANELS[key]=panel(chassis,trim);
        emit(pose,out,light,PANELS[key]);
        for (int i=0;i<Cables.COUNT;i++) if (Cables.has(bits,i)) {
            var run=route(chassis,i,Cables.has(bits,i+Cables.REAR),Cables.has(bits,i+Cables.TIE),models);
            emit(pose,out,light,run.faces);
        }
    }
    private static void emit(PoseStack.Pose pose,VertexConsumer out,int light,Quad[] faces) {
        for (var q:faces) {
            vertex(pose,out,light,q,q.a,0,0);
            vertex(pose,out,light,q,q.b,1,0);
            vertex(pose,out,light,q,q.c,1,1);
            vertex(pose,out,light,q,q.d,0,1);
        }
    }
    private static void vertex(PoseStack.Pose pose,VertexConsumer out,int light,Quad q,Vector3f p,float u,float v) {
        out.addVertex(pose,p.x,p.y,p.z).setColor(q.color).setUv(u,v)
            .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose,q.n.x,q.n.y,q.n.z);
    }
    private static final int BOOT=0xff202631, CLIP=0xffe3eaf2;
    private static final float[] SOCKET={6.27f,4.77f,7.02f,5.52f};
    private static Vector3f at(float x,float y,float z) { return new Vector3f(x,y,z); }
    private static float floor(int c) { return c==2?5.14f:c==1?3.21f:3.56f; }

    // Modular supply face, set into the right end of the lower shroud.
    private static Quad[] panel(int c,int trim) {
        var faces=new java.util.ArrayList<Quad>();
        float h=floor(c),dz=c==2?0:-.62f,z=5.895f+dz;
        int accent=trim==1?0xff4ee7e1:trim==2?0xffffb540:0xff535d68;
        block(faces,7.48f,9.21f,h+.85f,z,.89f,1.69f,accent);
        block(faces,9.21f,9.31f,h+.85f,z,.78f,1.59f,BOOT);
        for (int i=0;i<SOCKET.length;i++) {
            float pos=SOCKET[i]+dz;
            block(faces,9.31f,9.38f,h+1.23f,pos,.33f,.33f,COLOR[i]);
            block(faces,9.38f,9.42f,h+1.23f,pos,.265f,.26f,0xff0c1116);
        }
        // Inset grille and a small PSU stencil on the exposed face.
        for (int i=0;i<5;i++) block(faces,9.31f,9.34f,h+.49f,z-1.29f+i*.22f,.22f,.054f,0xff909eaa);
        String[] mark=switch(trim) {
            case 1 -> new String[]{"10101110111","10101000101","11101110101","00100010101","00101110111"};
            case 2 -> new String[]{"11101110111","00101000101","01001110101","01000010101","01001110111"};
            default -> new String[]{"11001110101","10101000101","11001110101","10000010101","10001110111"};
        };
        for (int row=0;row<mark.length;row++) for (int col=0;col<11;col++) {
            if (mark[row].charAt(col)=='0') continue;
            float x=9.33f,y=h+.76f-row*.112f,a=z+1.35f-col*.14f;
            faces.add(new Quad(at(x,y-.112f,a-.14f).div(16),at(x,y,a-.14f).div(16),
                at(x,y,a).div(16),at(x,y-.112f,a).div(16),at(1,0,0),trim==0?CLIP:accent));
        }
        return faces.toArray(Quad[]::new);
    }

    private static Run path(int c,int i,boolean rear,boolean tie,int fan) {
        var faces=new java.util.ArrayList<Quad>();
        var p=new java.util.ArrayList<Vector3f>();
        float y=y(c,i),z=z(c,i),dy=c==2?0:-.55f,dz=c==2?0:-.86f;
        float x=switch(i) {
            case Cables.GPU -> 9.54f;
            case Cables.SATA -> 7.63f;
            case Cables.ATX -> 6.84f;
            default -> 6.42f;
        };
        float r=switch(i) {
            case Cables.ATX -> .17f;
            case Cables.GPU,Cables.EPS -> .14f;
            default -> .102f;
        };
        float rail=tie?8.82f:9.56f;
        if (i<=Cables.SATA) {
            float start=floor(c)+1.23f,lane=SOCKET[i]+(c==2?0:-.62f);
            block(faces,9.42f,9.69f,start,lane,.235f,.22f,0xff596574);
            block(faces,9.69f,9.8f,start,lane,.18f,.18f,COLOR[i]);
            p.add(at(9.8f,start,lane));
            p.add(at(10.12f,start,lane));
            if (rear) {
                p.add(at(10.12f,start+.78f,lane));
                p.add(at(7.84f,start+.78f,lane));
            } else if (i==Cables.GPU) {
                p.add(at(10.19f,y-.27f,lane+.45f));
                p.add(at(10.19f,y-.27f,z-.44f));
            } else {
                p.add(at(10.12f,start+.75f,lane));
                float top=i==Cables.EPS?13.05f+dy:y-.15f;
                if (i==Cables.EPS && c==2) {
                    // Follow the sloping bezel inside the glass, above the drive.
                    float depth=tie?9.8f:10.12f;
                    p.add(at(depth,9.05f,5.36f));
                    p.add(at(depth,top,7.12f));
                    p.add(at(depth,top,z));
                } else {
                    p.add(at(rail,top,lane));
                    if (i==Cables.EPS) p.add(at(rail,top,z));
                }
            }
        } else if (i==Cables.POWER) {
            // Switch harness starts at the inside of the front I/O panel.
            p.add(at(8.3f,13.06f+dy,6.5f+dz));
            p.add(at(8.3f,12.77f+dy,6.27f+dz));
            if (rear) p.add(at(6.3f,12.77f+dy,6.27f+dz));
        } else {
            var m=Fan.mount(c,i==Cables.CPU?Fan.CPU:fan);
            float ax=m.x(),ay=m.y(),az=m.z(),edge=m.size()*.36f;
            if (i==Cables.CPU) { ay+=edge; az-=edge; }
            else if (m.pitch()!=0) { ax-=edge; az+=edge; }
            else { ax-=edge; ay-=edge; }
            p.add(at(ax,ay,az));
            if (i==Cables.CPU) {
                p.add(at(ax,ay+.56f,az));
                p.add(at(rear?6.35f:7.62f,ay+.56f,z));
            } else {
                p.add(at(rear?6.12f:7.76f,ay,az));
                if (!rear) {
                    float level=ay>y?y+.55f:y-.55f;
                    p.add(at(7.76f,ay,z+.42f));
                    p.add(at(7.76f,level,z+.42f));
                }
            }
        }
        if (i>Cables.SATA) {
            var a=p.getFirst();
            block(faces,a.x-.14f,a.x+.13f,a.y,a.z,.145f,.145f,COLOR[i]);
        }
        int gap=-1;
        if (rear) {
            gap=p.size()-1;
            if (i<=Cables.SATA) {
                var pass=p.getLast();
                block(faces,6.04f,7.62f,pass.y-.24f,pass.z,.54f,.37f,BOOT);
            }
            float altZ=switch(i) {
                case Cables.GPU -> 8.14f+dz;
                case Cables.EPS -> z+.62f;
                case Cables.SATA -> z+.5f;
                case Cables.SYS -> z+.52f;
                default -> z-.61f;
            };
            float altY=y+(i==Cables.GPU || i==Cables.SYS || i==Cables.EPS?.57f:-.52f);
            p.add(at(6.18f,altY,altZ));
            p.add(at(x+.64f,altY,altZ));
            if (i==Cables.GPU) p.add(at(x+.64f,altY,z));
            for (int k=gap;k<=gap+1;k++) {
                var a=p.get(k);
                block(faces,a.x-.46f,a.x+.08f,a.y,a.z,r+.14f,r+.14f,0xff7c8996);
                block(faces,a.x+.08f,a.x+.15f,a.y,a.z,r+.087f,r+.087f,BOOT);
                block(faces,a.x+.15f,a.x+.19f,a.y,a.z,r+.03f,r+.03f,COLOR[i]);
            }
        }
        p.add(at(x+.55f,y,z));
        p.add(at(x,y,z));
        var cloud=p.toArray(Vector3f[]::new);
        int sleeve=0xff000000|((COLOR[i]>>>1)&0x007f7f7f)+0x0034383b;
        if (gap>=0) {
            bundle(faces,cloud,0,gap,r,sleeve,tie);
            bundle(faces,cloud,gap+1,cloud.length-1,r,sleeve,tie);
        } else bundle(faces,cloud,0,cloud.length-1,r,sleeve,tie);
        float w=r*1.7f,h=i==Cables.ATX?.52f:w;
        block(faces,x-.42f,x+.32f,y,z,h,w,BOOT);
        block(faces,x+.32f,x+.49f,y,z,h*.86f,w*.86f,COLOR[i]);
        block(faces,x+.49f,x+.55f,y,z,r,r,0xff8593a3);
        return new Run(cloud,gap,faces.toArray(Quad[]::new));
    }

    // Round each elbow with a short quadratic bend. Adjacent sections share
    // the same cross-section so there are no open seams at changes of direction.
    private static void bundle(java.util.List<Quad> faces,Vector3f[] path,int start,int end,float radius,int color,boolean tie) {
        var pts=new java.util.ArrayList<Vector3f>();
        pts.add(path[start]);
        for (int k=start+1;k<end;k++) {
            var b=path[k];
            float d=Math.min(.39f,.38f*Math.min(b.distance(path[k-1]),b.distance(path[k+1])));
            if (d<.001f) continue;
            var a=b.lerp(path[k-1],d/b.distance(path[k-1]),new Vector3f());
            var c=b.lerp(path[k+1],d/b.distance(path[k+1]),new Vector3f());
            pts.add(a);
            pts.add(new Vector3f(a).add(c).fma(2,b).mul(.25f));
            pts.add(c);
        }
        pts.add(path[end]);
        Vector3f[] prev=null;
        var u=new Vector3f();
        int longest=1;
        for (int k=0;k<pts.size();k++) {
            var center=pts.get(k);
            var tangent=new Vector3f(pts.get(Math.min(k+1,pts.size()-1))).sub(pts.get(Math.max(0,k-1))).normalize();
            u.fma(-u.dot(tangent),tangent);
            if (u.lengthSquared()<.001f) u.set(tangent).cross(0,Math.abs(tangent.y)>.9f?0:1,Math.abs(tangent.y)>.9f?1:0);
            u.normalize();
            var v=new Vector3f(tangent).cross(u);
            Vector3f[] ring={point(center,u,radius),point(center,v,radius),point(center,u,-radius),point(center,v,-radius)};
            if (prev!=null) {
                if (center.distanceSquared(pts.get(k-1))>pts.get(longest).distanceSquared(pts.get(longest-1))) longest=k;
                for (int side=0;side<4;side++) {
                    int next=(side+1)%4;
                    var normal=new Vector3f(ring[side]).add(ring[next]).fma(-.125f,center).normalize();
                    faces.add(new Quad(prev[side],prev[next],ring[next],ring[side],normal,side==1?0xff3a424f:color));
                }
            }
            prev=ring;
        }
        var a=pts.get(longest-1);
        var b=pts.get(longest);
        if (tie && a.distance(b)>.24f)
            segment(faces,a.lerp(b,.42f,new Vector3f()),a.lerp(b,.42f+.11f/a.distance(b),new Vector3f()),radius+.055f,CLIP);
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
