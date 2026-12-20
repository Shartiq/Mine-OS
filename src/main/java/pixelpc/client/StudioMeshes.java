package pixelpc.client;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.model.loading.v1.wrapper.WrapperUnbakedModel;
import net.minecraft.client.model.geom.builders.UVPair;
import net.minecraft.client.resources.model.UnbakedModel;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.client.resources.model.geometry.UnbakedGeometry;
import net.minecraft.core.Direction;
import org.joml.Vector3f;

// Blockbench free meshes cannot be represented by vanilla cuboids. Bake their faces
// once per model transform, using the same atlas and lighting as the block model.
final class StudioMeshes extends WrapperUnbakedModel {
    private final float[] vertices;

    static void register() {
        ModelLoadingPlugin.register(context->context.modifyModelOnLoad().register((model,load)->{
            var id=load.id();
            if (model==null || !id.getNamespace().equals("pixelpc")) return model;
            String path="/pixelpc/meshes/"+id.getPath()+".bin";
            try (var stream=StudioMeshes.class.getResourceAsStream(path)) {
                if (stream==null) return model;
                var in=new DataInputStream(stream);
                int count=in.readInt();
                if (count<1 || count>8192) throw new IOException("Invalid quad count in "+path);
                float[] vertices=new float[count*20];
                for (int i=0;i<vertices.length;i++) vertices[i]=in.readFloat();
                return new StudioMeshes(model,vertices);
            } catch (IOException e) { throw new UncheckedIOException(e); }
        }));
    }

    private StudioMeshes(UnbakedModel model,float[] vertices) {
        super(model);
        this.vertices=vertices;
    }

    @Override public UnbakedGeometry geometry() {
        var base=wrapped.geometry();
        return (slots,baker,state,name)->{
            var output=new QuadCollection.Builder();
            if (base!=null) output.addAll(base.bake(slots,baker,state,name));
            var material=baker.materials().resolveSlot(slots,"mesh",name);
            var sprite=material.sprite();
            var info=BakedQuad.MaterialInfo.of(material,sprite.transparency(),-1,true,0);
            var matrix=state.transformation().getMatrix();
            var points=new Vector3f[4];
            long[] uv=new long[4];
            var normal=new Vector3f();
            var edge=new Vector3f();
            for (int i=0;i<vertices.length;) {
                for (int j=0;j<4;j++,i+=5) {
                    var p=new Vector3f(vertices[i],vertices[i+1],vertices[i+2]);
                    points[j]=matrix.transformPosition(p.sub(0.5f,0.5f,0.5f)).add(0.5f,0.5f,0.5f);
                    uv[j]=UVPair.pack(sprite.getU(vertices[i+3]),sprite.getV(vertices[i+4]));
                }
                normal.set(points[1]).sub(points[0]).cross(edge.set(points[2]).sub(points[0]));
                var face=Direction.getApproximateNearest(normal.x,normal.y,normal.z);
                output.addUnculledFace(new BakedQuad(points[0],points[1],points[2],points[3],
                    uv[0],uv[1],uv[2],uv[3],face,info));
            }
            return output.build();
        };
    }
}
