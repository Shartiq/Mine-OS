package pixelpc.client;

import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.*;
import javax.imageio.ImageIO;
import javax.imageio.stream.FileImageInputStream;

final class WallpaperImage {
    static final int WIDTH=848, HEIGHT=480;

    static java.util.List<Path> folder(Path dir) throws IOException {
        try (var entries=Files.list(dir)) {
            return entries.filter(p->{
                String name=p.getFileName().toString().toLowerCase(java.util.Locale.ROOT);
                return (name.endsWith(".png") || name.endsWith(".jpg") || name.endsWith(".jpeg"))
                    && Files.isRegularFile(p,LinkOption.NOFOLLOW_LINKS);
            }).sorted(java.util.Comparator.comparing(p->p.getFileName().toString(),String.CASE_INSENSITIVE_ORDER)).toList();
        }
    }

    static BufferedImage read(Path path) throws IOException {
        return read(path,true);
    }
    static BufferedImage read(Path path,boolean crop) throws IOException {
        if (!Files.isRegularFile(path) || Files.size(path)>16L*1024*1024) throw new IOException("File size");
        try (var stream=new FileImageInputStream(path.toFile())) {
            var readers=ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) throw new IOException("Unknown image");
            var reader=readers.next();
            try {
                String format=reader.getFormatName();
                if (!format.equalsIgnoreCase("png") && !format.equalsIgnoreCase("jpeg"))
                    throw new IOException("Unsupported format");
                reader.setInput(stream,true,true);
                int w=reader.getWidth(0), h=reader.getHeight(0);
                if (w<1 || h<1 || w>8192 || h>8192 || (long)w*h>24000000)
                    throw new IOException("Image dimensions");
                int cw=Math.min(w,Math.max(1,h*WIDTH/HEIGHT)), ch=Math.min(h,Math.max(1,w*HEIGHT/WIDTH));
                if (!crop) { cw=w; ch=h; }
                var options=reader.getDefaultReadParam();
                options.setSourceRegion(new java.awt.Rectangle((w-cw)/2,(h-ch)/2,cw,ch));
                int step=Math.max(1,Math.max(cw/WIDTH,ch/HEIGHT));
                options.setSourceSubsampling(step,step,0,0);
                var original=reader.read(0,options);
                double scale=Math.min(1,Math.min((double)WIDTH/w,(double)HEIGHT/h));
                int dx=crop?WIDTH:Math.max(1,(int)Math.round(w*scale));
                int dy=crop?HEIGHT:Math.max(1,(int)Math.round(h*scale));
                var scaled=new BufferedImage(dx,dy,crop?BufferedImage.TYPE_INT_RGB:BufferedImage.TYPE_INT_ARGB);
                var g=scaled.createGraphics();
                try {
                    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                    g.drawImage(original,0,0,dx,dy,null);
                } finally { g.dispose(); }
                return scaled;
            } finally { reader.dispose(); }
        }
    }

    static void save(BufferedImage image,Path path) throws IOException {
        Files.createDirectories(path.getParent());
        Path temp=Files.createTempFile(path.getParent(),"wallpaper-", ".tmp");
        try {
            if (!ImageIO.write(image,"png",temp.toFile())) throw new IOException("PNG encoding failed");
            try { Files.move(temp,path,StandardCopyOption.REPLACE_EXISTING,StandardCopyOption.ATOMIC_MOVE); }
            catch (AtomicMoveNotSupportedException ex) { Files.move(temp,path,StandardCopyOption.REPLACE_EXISTING); }
        } finally { Files.deleteIfExists(temp); }
    }
}
