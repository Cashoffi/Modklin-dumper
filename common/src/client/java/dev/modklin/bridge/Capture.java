package dev.modklin.bridge;

import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.GuiGraphics;
import com.mojang.blaze3d.vertex.VertexSorting;
import org.joml.Matrix4f;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.lwjgl.BufferUtils;
import static org.lwjgl.opengl.GL11.*;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.*;

final class Capture implements AutoCloseable {
    private final Minecraft mc = Minecraft.getInstance();
    private RenderTarget buffer;
    private ByteBuffer pixels;

    // Only active inside a render-thread save callback.
    private static GuiGraphics active;
    static GuiGraphics graphics() { return java.util.Objects.requireNonNull(active); }

    static void fluid(TextureAtlasSprite sprite, int color) {
        graphics().blit(0,0,0,16,16,sprite,
                (color >> 16 & 255)/255f, (color >> 8 & 255)/255f, (color & 255)/255f, 1);
    }

    void save(Path path, int width, int height, int scale, boolean background, Runnable draw) throws IOException {
        int w = width * scale, h = height * scale;
        if (width <= 0 || height <= 0 || width > 2048 || height > 2048)
            throw new IOException("Invalid or unavailable framebuffer");
        RenderSystem.backupProjectionMatrix();
        var model = RenderSystem.getModelViewStack();
        var previous = model.last();
        model.pushPose();
        int texture = RenderSystem.getShaderTexture(0);
        model.setIdentity();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.setProjectionMatrix(guiProjection(width,height),VertexSorting.ORTHOGRAPHIC_Z);
        try {
            if (buffer == null || buffer.width != w || buffer.height != h) {
                close();
                buffer = new com.mojang.blaze3d.pipeline.TextureTarget(w, h, true, Minecraft.ON_OSX);
                buffer.setClearColor(0, 0, 0, 0);
                pixels = BufferUtils.createByteBuffer(w * h * 4);
            }
            RenderSystem.depthMask(true);
            RenderSystem.colorMask(true, true, true, true);
            buffer.clear(Minecraft.ON_OSX);
            buffer.bindWrite(true);
            RenderSystem.disableCull();
            RenderSystem.enableDepthTest();
            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
            RenderSystem.setShaderColor(1, 1, 1, 1);
            active = new GuiGraphics(mc, mc.renderBuffers().bufferSource());
            try { draw.run(); }
            finally { active.flush(); }
            pixels.clear();
            glReadPixels(0, 0, w, h, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
        } finally {
            active = null;
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
            RenderSystem.enableDepthTest();
            RenderSystem.setShaderColor(1, 1, 1, 1);
            RenderSystem.setShaderTexture(0,texture);
            RenderSystem.restoreProjectionMatrix();
            // A failing item renderer may leave extra poses on the stack.
            while (model.last() != previous && !model.clear()) model.popPose();
            RenderSystem.applyModelViewMatrix();
            mc.getMainRenderTarget().bindWrite(true);
        }
        Png.write(path,w,h,pixels,background);
    }

    static Matrix4f guiProjection(int width, int height) {
        return new Matrix4f().setOrtho(0,width,height,0,-1000,1000);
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
