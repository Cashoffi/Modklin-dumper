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

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.*;

final class Capture implements AutoCloseable {
    private final Minecraft mc = Minecraft.getInstance();
    private RenderTarget buffer;
    private ByteBuffer pixels;

    static void fluid(TextureAtlasSprite sprite, int color) {
        RenderSystem.setShaderTexture(0,TextureAtlas.LOCATION_BLOCKS);
        RenderSystem.setShaderColor((color >> 16 & 255)/255f, (color >> 8 & 255)/255f, (color & 255)/255f, 1);
        RenderSystem.setShader(net.minecraft.client.renderer.GameRenderer::getPositionTexShader);
        GuiComponent.blit(new PoseStack(),0,0,0,16,16,sprite);
    }

    void save(Path path, int width, int height, int scale, boolean background, Runnable draw) throws IOException {
        int w = width * scale, h = height * scale;
        if (width <= 0 || height <= 0 || width > 2048 || height > 2048)
            throw new IOException("Invalid or unavailable framebuffer");
        float z = mc.getItemRenderer().blitOffset;
        var projection = RenderSystem.getProjectionMatrix().copy();
        var model = RenderSystem.getModelViewStack();
        var previous = model.last();
        model.pushPose();
        int texture = RenderSystem.getShaderTexture(0);
        model.setIdentity();
        RenderSystem.applyModelViewMatrix();
        RenderSystem.setProjectionMatrix(guiProjection(width,height));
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
            RenderSystem.enableTexture();
            RenderSystem.enableDepthTest();
            RenderSystem.enableBlend();
            RenderSystem.blendFuncSeparate(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA, GL_ONE, GL_ONE_MINUS_SRC_ALPHA);
            RenderSystem.setShaderColor(1, 1, 1, 1);
            draw.run();
            pixels.clear();
            glReadPixels(0, 0, w, h, GL_RGBA, GL_UNSIGNED_BYTE, pixels);
        } finally {
            mc.getItemRenderer().blitOffset = z;
            RenderSystem.enableCull();
            RenderSystem.disableBlend();
            RenderSystem.enableDepthTest();
            RenderSystem.enableTexture();
            RenderSystem.setShaderColor(1, 1, 1, 1);
            RenderSystem.setShaderTexture(0,texture);
            RenderSystem.setProjectionMatrix(projection);
            // A failing item renderer may leave extra poses on the stack.
            while (model.last() != previous && !model.clear()) model.popPose();
            RenderSystem.applyModelViewMatrix();
            mc.getMainRenderTarget().bindWrite(true);
        }
        Png.write(path,w,h,pixels,background);
    }

    static com.mojang.math.Matrix4f guiProjection(int width, int height) {
        // Minecraft 1.19.2 takes left, right, top, bottom, near, far.
        return com.mojang.math.Matrix4f.orthographic(0,width,0,height,-1000,1000);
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
