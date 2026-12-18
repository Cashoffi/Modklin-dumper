package dev.modklin.bridge;

import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.file.*;
import javax.imageio.ImageIO;

public final class Png {
    public static int backgroundPixel(int color) {
        return color != 0 && (color >>> 24) == 0 ? color | 0xff000000 : color;
    }

    // OpenGL returns the lower scanline first. PNG row zero is the top.
    static boolean write(Path path, int w, int h, ByteBuffer pixels, boolean background) throws IOException {
        BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        boolean visible = false;
        for (int y = h - 1; y >= 0; y--) {
            for (int x = 0; x < w; x++) {
                int rgb = (pixels.get() & 255) << 16 | (pixels.get() & 255) << 8 | pixels.get() & 255;
                int alpha = pixels.get() & 255;
                int color = alpha << 24 | rgb;
                if (background) color = backgroundPixel(color);
                visible |= (color >>> 24) != 0;
                image.setRGB(x,y,color);
            }
        }
        // Leave the path free for the alternate renderer. Empty fluid icons are valid.
        if (background && !visible) return false;
        Files.createDirectories(path.getParent());
        try (OutputStream out = Files.newOutputStream(path, StandardOpenOption.CREATE_NEW)) {
            if (!ImageIO.write(image, "png", out)) throw new IOException("Missing PNG encoder");
        } catch (FileAlreadyExistsException collision) {
            throw collision;
        } catch (IOException | RuntimeException e) {
            Files.deleteIfExists(path);
            throw e;
        }
        return true;
    }

}
