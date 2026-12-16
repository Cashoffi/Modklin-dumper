package dev.modklin.bridge;

import java.nio.ByteBuffer;
import javax.imageio.ImageIO;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class PngTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    @Test public void lowerGlScanlineEndsUpAtBottomOfPng() throws Exception {
        var path = temp.getRoot().toPath().resolve("frame.png");
        var rgba = ByteBuffer.allocateDirect(16);
        rgba.putInt(0x0000ffff).putInt(0x00ff0080); // bottom
        rgba.putInt(0xff0000ff).putInt(0xffffffff); // top
        Png.write(path,2,2,rgba.flip());
        var image = ImageIO.read(path.toFile());
        assertEquals(0xffff0000,image.getRGB(0,0));
        assertEquals(0xffffffff,image.getRGB(1,0));
        assertEquals(0xff0000ff,image.getRGB(0,1));
        assertEquals(0x8000ff00,image.getRGB(1,1));
    }
}
