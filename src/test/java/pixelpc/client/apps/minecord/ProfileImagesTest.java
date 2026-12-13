package pixelpc.client.apps.minecord;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.util.Base64;
import javax.imageio.ImageIO;
import pixelpc.MineProfile;

public class ProfileImagesTest {
    public static void main(String[] args) throws Exception {
        var file=Files.createTempFile("profile-test-", ".jpg");
        try {
            var sample=new BufferedImage(400,100,BufferedImage.TYPE_INT_RGB);
            for (int y=0;y<100;y++) for (int x=0;x<400;x++)
                sample.setRGB(x,y,x>=150 && x<250?0xff0000:0x00ff00);
            ImageIO.write(sample,"png",file.toFile());
            String avatar=ProfileImages.read(file,true);
            byte[] pixels=Base64.getDecoder().decode(avatar);
            assert pixels.length==48*48*2;
            assert ProfileImages.argb(pixels,0)==0xffff0000;
            ImageIO.write(sample,"jpeg",file.toFile());
            String banner=ProfileImages.read(file,false);
            pixels=Base64.getDecoder().decode(banner);
            assert pixels.length==180*48*2;
            assert ProfileImages.argb(pixels,0)==0xff00ff00;
            var profile=new MineProfile("名".repeat(16),"文".repeat(64),1,2,"界".repeat(40),avatar,banner);
            assert profile.encode().getBytes(java.nio.charset.StandardCharsets.UTF_8).length<32000;
            assert MineProfile.decode(profile.encode()).equals(profile);
            Files.writeString(file,"invalid image");
            try { ProfileImages.read(file,false); throw new AssertionError(); }
            catch (java.io.IOException expected) {}
            System.out.println("PNG, JPEG, centered crop, RGB565 and profile roundtrip passed");
        } finally { Files.deleteIfExists(file); }
    }
}
