package pixelpc.client.apps.minecord;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.*;
import java.util.Base64;
import javax.imageio.ImageIO;
import javax.imageio.stream.FileImageInputStream;
import pixelpc.MineProfile;

// Only locally selected files pass through ImageIO. Network textures are fixed-size RGB565.
final class ProfileImages {
    static String read(Path path,boolean avatar) throws IOException {
        if (!Files.isRegularFile(path) || Files.size(path)>16*1024*1024) throw new IOException("Image size");
        try (var input=new FileImageInputStream(path.toFile())) {
            var readers=ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw new IOException("Unknown format");
            var reader=readers.next();
            try {
                if (!reader.getFormatName().matches("(?i)png|jpeg|jpg")) throw new IOException("Use PNG or JPEG");
                reader.setInput(input,true,true);
                int w=reader.getWidth(0),h=reader.getHeight(0);
                if (w<1 || h<1 || w>16384 || h>16384 || (long)w*h>32_000_000) throw new IOException("Dimensions");
                var params=reader.getDefaultReadParam();
                int step=Math.max(1,Math.min(w,h)/512);
                params.setSourceSubsampling(step,step,0,0);
                return crop(reader.read(0,params),avatar);
            } finally { reader.dispose(); }
        }
    }

    static String crop(BufferedImage src,boolean avatar) {
        int width=avatar?MineProfile.AVATAR:MineProfile.WIDTH, height=MineProfile.HEIGHT;
        var dst=new BufferedImage(width,height,BufferedImage.TYPE_INT_RGB);
        Graphics2D g=dst.createGraphics();
        try {
            int w=src.getWidth(), h=src.getHeight();
            int cw=Math.max(1,Math.min(w,h*width/height)),ch=Math.max(1,Math.min(h,w*height/width));
            int x=(w-cw)/2,y=(h-ch)/2;
            g.setColor(new java.awt.Color(0x262b40));
            g.fillRect(0,0,width,height);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.drawImage(src,0,0,width,height,x,y,x+cw,y+ch,null);
        } finally { g.dispose(); }
        byte[] pixels=new byte[width*height*2];
        int i=0;
        for (int y=0;y<height;y++) for (int x=0;x<width;x++) {
            int rgb=dst.getRGB(x,y);
            int packed=(rgb>>8&0xf800)|(rgb>>5&0x7e0)|(rgb>>3&31);
            pixels[i++]=(byte)(packed>>8);
            pixels[i++]=(byte)packed;
        }
        return Base64.getEncoder().encodeToString(pixels);
    }

    static int argb(byte[] pixels,int index) {
        int p=(pixels[index*2]&255)<<8 | (pixels[index*2+1]&255);
        return 0xff000000 | (p>>11)*255/31<<16 | (p>>5&63)*255/63<<8 | (p&31)*255/31;
    }
}
