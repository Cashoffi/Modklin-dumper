package dev.modklin.bridge;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.*;
import net.minecraft.client.renderer.texture.*;
import net.minecraft.client.shader.Framebuffer;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.Fluid;
import org.lwjgl.BufferUtils;
import static org.lwjgl.opengl.GL11.*;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.file.*;
import javax.imageio.ImageIO;

final class Capture implements AutoCloseable {
    private final Minecraft mc = Minecraft.getMinecraft();
    private Framebuffer buffer;
    private ByteBuffer pixels;

    void item(ItemStack stack) {
        RenderHelper.enableGUIStandardItemLighting();
        mc.getRenderItem().renderItemAndEffectIntoGUI(stack, 0, 0);
    }

    void fluid(Fluid fluid) {
        TextureAtlasSprite sprite = mc.getTextureMapBlocks().getAtlasSprite(fluid.getStill().toString());
        if (sprite == mc.getTextureMapBlocks().getMissingSprite()) throw new IllegalArgumentException(fluid.getName());
        mc.getTextureManager().bindTexture(TextureMap.LOCATION_BLOCKS_TEXTURE);
        int c = fluid.getColor();
        GlStateManager.color((c >> 16 & 255) / 255f, (c >> 8 & 255) / 255f,
                (c & 255) / 255f, (c >>> 24) / 255f);
        new Gui().drawTexturedModalRect(0, 0, sprite, 16, 16);
    }

    void save(Path path, int width, int height, int scale, Runnable draw) throws IOException {
        int w = width * scale, h = height * scale;
        if (!OpenGlHelper.isFramebufferEnabled() || width <= 0 || height <= 0 || width > 2048 || height > 2048)
            throw new IOException("Invalid or unavailable framebuffer");
        int mode = glGetInteger(GL_MATRIX_MODE);
        int texture = glGetInteger(GL_TEXTURE_BINDING_2D);
        int projectionDepth = glGetInteger(GL_PROJECTION_STACK_DEPTH);
        int modelDepth = glGetInteger(GL_MODELVIEW_STACK_DEPTH);
        int textureDepth = glGetInteger(GL_TEXTURE_STACK_DEPTH);
        float z = mc.getRenderItem().zLevel;
        glMatrixMode(GL_PROJECTION);
        glPushMatrix();
        glLoadIdentity();
        glOrtho(0, width, height, 0, -1000, 1000);
        glMatrixMode(GL_MODELVIEW);
        glPushMatrix();
        glLoadIdentity();
        try {
            if (buffer == null || buffer.framebufferWidth != w || buffer.framebufferHeight != h) {
                close();
                buffer = new Framebuffer(w, h, true);
                buffer.setFramebufferColor(0, 0, 0, 0);
                pixels = BufferUtils.createByteBuffer(w * h * 4);
            }
            GlStateManager.depthMask(true);
            GlStateManager.colorMask(true, true, true, true);
            buffer.framebufferClear();
            buffer.bindFramebuffer(true);
            GlStateManager.disableLighting();
            GlStateManager.enableTexture2D();
            GlStateManager.enableDepth();
            GlStateManager.enableAlpha();
            GlStateManager.enableBlend();
            GlStateManager.tryBlendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
            GlStateManager.color(1, 1, 1, 1);
            draw.run();
            pixels.clear();
            glReadPixels(0, 0, w, h, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
        } finally {
            mc.getRenderItem().zLevel = z;
            RenderHelper.disableStandardItemLighting();
            GlStateManager.disableBlend();
            GlStateManager.enableDepth();
            GlStateManager.enableAlpha();
            GlStateManager.enableTexture2D();
            GlStateManager.color(1, 1, 1, 1);
            GlStateManager.bindTexture(texture);
            // A failing custom renderer can leave nested pushes on the GL stacks.
            unwind(GL_TEXTURE, GL_TEXTURE_STACK_DEPTH, textureDepth);
            unwind(GL_PROJECTION, GL_PROJECTION_STACK_DEPTH, projectionDepth);
            unwind(GL_MODELVIEW, GL_MODELVIEW_STACK_DEPTH, modelDepth);
            glMatrixMode(mode);
            mc.getFramebuffer().bindFramebuffer(true);
        }
        BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int y = h - 1; y >= 0; y--) {
            for (int x = 0; x < w; x++) {
                int rgb = (pixels.get() & 255) << 16 | (pixels.get() & 255) << 8 | pixels.get() & 255;
                image.setRGB(x, y, pixels.get() << 24 | rgb);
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

    private static void unwind(int mode, int parameter, int depth) {
        glMatrixMode(mode);
        for (int i = glGetInteger(parameter); i > depth; i--) glPopMatrix();
    }

    @Override
    public void close() {
        if (buffer != null) {
            buffer.deleteFramebuffer();
            buffer = null;
            mc.getFramebuffer().bindFramebuffer(true);
        }
    }
}
