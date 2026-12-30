package pixelpc.client.cinema;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.shaders.UniformType;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;
import com.mojang.blaze3d.textures.TextureFormat;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

// The one shared texture of a screen, whatever its size in blocks. New frames are uploaded once and
// converted on the graphics card. Smaller copies keep distant screens calm without flicker.
final class ScreenTexture extends AbstractTexture {
    private static final int LEVELS=3;
    private static final RenderPipeline PLANES=pipeline("cinema_planes","cinema_picture",true,3),
        BROWSER=pipeline("cinema_browser","cinema_picture",false,1),HALF=pipeline("cinema_half","cinema_half",false,1);
    private static int numbers;

    final Identifier id=Identifier.fromNamespaceAndPath("pixelpc","cinema/"+numbers++);
    private RenderType type;
    private final GpuTexture[] source=new GpuTexture[3];
    private final GpuTextureView[] sourceView=new GpuTextureView[3];
    private final List<GpuTextureView> levels=new ArrayList<>();
    private GpuBuffer mode;
    private int width,height,kind=-1;
    private float brightness=-1;
    private int color;
    // Average color of the picture, for the light around the screen.
    float red,green,blue;
    static long uploads,uploadedBytes,uploadNanos;

    private static RenderPipeline pipeline(String name,String shader,boolean planes,int samplers) {
        var b=RenderPipeline.builder().withLocation(Identifier.fromNamespaceAndPath("pixelpc","pipeline/"+name))
            .withVertexShader(Identifier.fromNamespaceAndPath("pixelpc","core/cinema_quad"))
            .withFragmentShader(Identifier.fromNamespaceAndPath("pixelpc","core/"+shader))
            .withVertexFormat(DefaultVertexFormat.EMPTY,VertexFormat.Mode.TRIANGLES).withCull(false).withDepthStencilState(Optional.empty());
        if (planes) b.withShaderDefine("PLANES");
        for (int i=0;i<samplers;i++) b.withSampler("Sampler"+i);
        if (shader.equals("cinema_picture")) b.withUniform("Picture",UniformType.UNIFORM_BUFFER);
        return b.build();
    }

    ScreenTexture() { Minecraft.getInstance().getTextureManager().register(id,this); }

    boolean ready() { return texture!=null; }
    int width() { return width; }
    int height() { return height; }
    // Drawn with the ordinary beacon pipeline: bright without light, fogged, known to shader packs.
    RenderType type() { if (type==null) type=RenderTypes.beaconBeam(id,false); return type; }

    private void allocate(int w,int h,int nextKind) {
        if (w==width && h==height && kind==nextKind) return;
        release();
        var device=RenderSystem.getDevice();
        int use=GpuTexture.USAGE_COPY_DST|GpuTexture.USAGE_TEXTURE_BINDING;
        if (nextKind==0) source[0]=device.createTexture("Cinema browser",use,TextureFormat.RGBA8,w,h,1,1);
        else for (int i=0;i<3;i++) source[i]=device.createTexture("Cinema plane "+i,use,TextureFormat.RED8,i==0?w:(w+1)/2,i==0?h:(h+1)/2,1,1);
        for (int i=0;i<3;i++) if (source[i]!=null) sourceView[i]=device.createTextureView(source[i]);
        texture=device.createTexture("Cinema screen",GpuTexture.USAGE_TEXTURE_BINDING|GpuTexture.USAGE_RENDER_ATTACHMENT,TextureFormat.RGBA8,w,h,1,LEVELS);
        textureView=device.createTextureView(texture);
        for (int i=0;i<LEVELS;i++) levels.add(device.createTextureView(texture,i,1));
        sampler=RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR,true);
        mode=device.createBuffer(()->"Cinema mode",GpuBuffer.USAGE_UNIFORM|GpuBuffer.USAGE_COPY_DST,16);
        width=w;
        height=h;
        kind=nextKind;
        brightness=-1;
    }

    private static void write(GpuTexture target,ByteBuffer data,NativeImage.Format format,int y,int w,int h) {
        long begin=System.nanoTime();
        RenderSystem.getDevice().createCommandEncoder().writeToTexture(target,data,format,0,0,0,y,w,h);
        uploads++;
        uploadedBytes+=data.remaining();
        uploadNanos+=System.nanoTime()-begin;
    }

    // A decoded frame of another player's show.
    void show(Picture p,float light) {
        allocate(p.width,p.height,1);
        write(source[0],p.y,NativeImage.Format.LUMINANCE,0,p.width,p.height);
        write(source[1],p.u,NativeImage.Format.LUMINANCE,0,p.chromaWidth(),p.chromaHeight());
        write(source[2],p.v,NativeImage.Format.LUMINANCE,0,p.chromaWidth(),p.chromaHeight());
        color=p.color;
        average(p);
        convert(light);
    }
    // The own browser. Only the rows that changed since the last call are uploaded.
    boolean show(Surface surface,float light) {
        int w=surface.width(),h=surface.height();
        if (w<1 || h<1) return false;
        boolean fresh=w!=width || h!=height || kind!=0;
        allocate(w,h,0);
        boolean[] changed={false};
        surface.upload(fresh,(address,sw,sh,top,count)->{
            if (sw!=width || sh!=height) return;
            write(source[0],MemoryUtil.memByteBuffer(address,sw*count*4),NativeImage.Format.RGBA,top,sw,count);
            changed[0]=true;
            if (count>sh/4) average(address,sw,count);
        });
        if (changed[0] || light!=brightness) convert(light);
        return true;
    }
    // The picture stays, its brightness changes.
    void light(float light) { if (texture!=null && Math.abs(light-brightness)>.002f) convert(light); }

    private void convert(float light) {
        brightness=light;
        var encoder=RenderSystem.getDevice().createCommandEncoder();
        try (var stack=MemoryStack.stackPush()) {
            var data=Std140Builder.onStack(stack,16).putVec4((color&1)!=0?1:0,(color&Picture.FULL_RANGE)!=0?1:0,light,0).get();
            encoder.writeToBuffer(mode.slice(),data);
        }
        var flat=RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
        try (var pass=encoder.createRenderPass(()->"Cinema picture",levels.get(0),OptionalInt.empty())) {
            pass.setPipeline(kind==0?BROWSER:PLANES);
            pass.setUniform("Picture",mode);
            for (int i=0;i<3;i++) if (sourceView[i]!=null) pass.bindTexture("Sampler"+i,sourceView[i],flat);
            pass.draw(0,3);
        }
        for (int i=1;i<LEVELS;i++) try (var pass=encoder.createRenderPass(()->"Cinema levels",levels.get(i),OptionalInt.empty())) {
            pass.setPipeline(HALF);
            pass.bindTexture("Sampler0",levels.get(i-1),flat);
            pass.draw(0,3);
        }
    }

    private void average(Picture p) {
        float y=0,u=0,v=0;
        int n=0;
        for (int j=0;j<6;j++) for (int i=0;i<10;i++) {
            int x=(i*2+1)*p.width/20,r=(j*2+1)*p.height/12;
            y+=p.y.get(r*p.width+x)&255;
            int c=r/2*p.chromaWidth()+x/2;
            u+=(p.u.get(c)&255)-128;
            v+=(p.v.get(c)&255)-128;
            n++;
        }
        y=(y/n-16)*1.164f/255;
        u/=n*224f;
        v/=n*224f;
        blend(y+1.5748f*v,y-.1873f*u-.4681f*v,y+1.8556f*u);
    }
    private void average(long pixels,int w,int rows) {
        float r=0,g=0,b=0;
        int n=0;
        for (int j=0;j<6;j++) for (int i=0;i<10;i++) {
            int c=MemoryUtil.memGetInt(pixels+((long)((j*2+1)*rows/12)*w+(i*2+1)*w/20)*4);
            b+=c&255; g+=c>>8&255; r+=c>>16&255;
            n++;
        }
        blend(r/n/255,g/n/255,b/n/255);
    }
    private void blend(float r,float g,float b) {
        red+=(Math.clamp(r,0f,1f)-red)*.2f;
        green+=(Math.clamp(g,0f,1f)-green)*.2f;
        blue+=(Math.clamp(b,0f,1f)-blue)*.2f;
    }

    private void release() {
        for (var v:levels) v.close();
        levels.clear();
        for (int i=0;i<3;i++) {
            if (sourceView[i]!=null) sourceView[i].close();
            if (source[i]!=null) source[i].close();
            sourceView[i]=null;
            source[i]=null;
        }
        if (mode!=null) mode.close();
        mode=null;
        super.close();
        texture=null;
        textureView=null;
        width=height=0;
        kind=-1;
    }
    @Override public void close() { release(); }
    void discard() { Minecraft.getInstance().getTextureManager().release(id); }
}
