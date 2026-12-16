package dev.modklin.bridge;

import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.file.*;
import javax.imageio.ImageIO;

final class Png {
    // OpenGL returns the lower scanline first. PNG row zero is the top.
    static void write(Path path, int w, int h, ByteBuffer pixels, boolean background) throws IOException {
        BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int y = h - 1; y >= 0; y--) {
            for (int x = 0; x < w; x++) {
                int rgb = (pixels.get() & 255) << 16 | (pixels.get() & 255) << 8 | pixels.get() & 255;
                int alpha = pixels.get() & 255;
                if (background && alpha == 0 && rgb != 0) alpha = 255;
                image.setRGB(x, y, alpha << 24 | rgb);
            }
        }
        Files.createDirectories(path.getParent());
        try (OutputStream out = Files.newOutputStream(path, StandardOpenOption.CREATE_NEW)) {
            if (!ImageIO.write(image, "png", out)) throw new IOException("Missing PNG encoder");
        } catch (FileAlreadyExistsException collision) {
            throw collision;
        } catch (IOException | RuntimeException e) {
            Files.deleteIfExists(path);
            throw e;
        }
    }

}
