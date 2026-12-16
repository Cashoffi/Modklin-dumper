package dev.modklin.bridge;

import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.gui.GuiComponent;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.lwjgl.BufferUtils;
import static org.lwjgl.opengl.GL11.*;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.file.*;
import javax.imageio.ImageIO;

final class Capture implements AutoCloseable {
    private final Minecraft mc = Minecraft.getInstance();
    private RenderTarget buffer;
    private ByteBuffer pixels;

    static void fluid(TextureAtlasSprite sprite, int color) {
        Minecraft.getInstance().getTextureManager().bind(TextureAtlas.LOCATION_BLOCKS);
        RenderSystem.color4f((color >> 16 & 255)/255f, (color >> 8 & 255)/255f, (color & 255)/255f, 1);
        GuiComponent.blit(new PoseStack(),0,0,0,16,16,sprite);
    }

    void save(Path path, int width, int height, int scale, Runnable draw) throws IOException {
        int w = width * scale, h = height * scale;
        if (width <= 0 || height <= 0 || width > 2048 || height > 2048)
            throw new IOException("Invalid or unavailable framebuffer");
        int mode = glGetInteger(GL_MATRIX_MODE);
        int texture = glGetInteger(GL_TEXTURE_BINDING_2D);
        int projectionDepth = glGetInteger(GL_PROJECTION_STACK_DEPTH);
        int modelDepth = glGetInteger(GL_MODELVIEW_STACK_DEPTH);
        int textureDepth = glGetInteger(GL_TEXTURE_STACK_DEPTH);
        float z = mc.getItemRenderer().blitOffset;
        glMatrixMode(GL_PROJECTION);
        glPushMatrix();
        glLoadIdentity();
        glOrtho(0, width, height, 0, -1000, 1000);
        glMatrixMode(GL_MODELVIEW);
        glPushMatrix();
        glLoadIdentity();
        try {
            if (buffer == null || buffer.width != w || buffer.height != h) {
                close();
                buffer = new RenderTarget(w, h, true, Minecraft.ON_OSX);
                buffer.setClearColor(0, 0, 0, 0);
                pixels = BufferUtils.createByteBuffer(w * h * 4);
            }
            RenderSystem.depthMask(true);
            RenderSystem.colorMask(true, true, true, true);
            buffer.clear(Minecraft.ON_OSX);
            buffer.bindWrite(true);
            RenderSystem.disableCull();
            RenderSystem.enableTexture();
            RenderSystem.enableDepthTest();
            RenderSystem.enableAlphaTest();
            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
            RenderSystem.color4f(1, 1, 1, 1);
            draw.run();
            pixels.clear();
            glReadPixels(0, 0, w, h, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
        } finally {
            mc.getItemRenderer().blitOffset = z;
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
            RenderSystem.enableDepthTest();
            RenderSystem.enableAlphaTest();
            RenderSystem.enableTexture();
            RenderSystem.color4f(1, 1, 1, 1);
            RenderSystem.bindTexture(texture);
            // A failing custom renderer can leave nested pushes on the GL stacks.
            unwind(GL_TEXTURE, GL_TEXTURE_STACK_DEPTH, textureDepth);
            unwind(GL_PROJECTION, GL_PROJECTION_STACK_DEPTH, projectionDepth);
            unwind(GL_MODELVIEW, GL_MODELVIEW_STACK_DEPTH, modelDepth);
            glMatrixMode(mode);
            mc.getMainRenderTarget().bindWrite(true);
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
            buffer.destroyBuffers();
            buffer = null;
            mc.getMainRenderTarget().bindWrite(true);
        }
    }
}
