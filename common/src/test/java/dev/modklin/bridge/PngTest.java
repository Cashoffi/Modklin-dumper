package dev.modklin.bridge;

import java.nio.ByteBuffer;
import javax.imageio.ImageIO;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import static org.junit.Assert.*;

public class PngTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    @Test public void emptyBackgroundLeavesPathAvailableForRetry() throws Exception {
        var path = temp.getRoot().toPath().resolve("machine.png");
        assertFalse(Png.write(path,2,2,ByteBuffer.allocate(16),true));
        assertFalse(java.nio.file.Files.exists(path));
        var retry = ByteBuffer.allocate(16).putInt(0,0x12345600);
        assertTrue(Png.write(path,2,2,retry,true));
        assertEquals(0xff123456,ImageIO.read(path.toFile()).getRGB(0,1));
        assertTrue(Png.write(path.resolveSibling("empty.png"),1,1,ByteBuffer.allocate(4),false));
    }

    @Test public void repairOnlyColoredTransparentBackgroundPixels() throws Exception {
        for (boolean background : new boolean[]{true,false}) {
            var path = temp.getRoot().toPath().resolve(background+".png");
            var rgba = ByteBuffer.allocate(12).putInt(0x12345600).putInt(0).putInt(0x12345640);
            Png.write(path,3,1,rgba.flip(),background);
            var image = ImageIO.read(path.toFile());
            assertEquals(background ? 0xff123456 : 0x00123456,image.getRGB(0,0));
            assertEquals(0,image.getRGB(1,0));
            assertEquals(0x40123456,image.getRGB(2,0));
        }
    }

    @Test public void lowerGlScanlineEndsUpAtBottomOfPng() throws Exception {
        var path = temp.getRoot().toPath().resolve("frame.png");
        var rgba = ByteBuffer.allocateDirect(16);
        rgba.putInt(0x0000ffff).putInt(0x00ff0080); // bottom
        rgba.putInt(0xff0000ff).putInt(0xffffffff); // top
        Png.write(path,2,2,rgba.flip(),false);
        var image = ImageIO.read(path.toFile());
        assertEquals(0xffff0000,image.getRGB(0,0));
        assertEquals(0xffffffff,image.getRGB(1,0));
        assertEquals(0xff0000ff,image.getRGB(0,1));
        assertEquals(0x8000ff00,image.getRGB(1,1));
    }
}
