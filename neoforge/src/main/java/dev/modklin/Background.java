package dev.modklin;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexSorting;
import java.io.IOException;
import java.nio.file.Path;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;

final class Background {
    static void save(Source.Card card, Path path) throws IOException {
        save(card.width(), card.height(), 2, card.draw(), path, true);
    }

    static void save(int w, int h, int scale, Consumer<GuiGraphics> draw, Path path) throws IOException {
        save(w,h,scale,draw,path,false);
    }

    private static void save(int w, int h, int scale, Consumer<GuiGraphics> draw, Path path, boolean background) throws IOException {
        RenderSystem.assertOnRenderThread();
        var mc = Minecraft.getInstance();

        if (w <= 0 || h <= 0 || w > 2048 || h > 2048) throw new IOException("Invalid size " + w + "x" + h);
        var projection = new Matrix4f(RenderSystem.getProjectionMatrix());
        var sorting = RenderSystem.getVertexSorting();
        var stack = RenderSystem.getModelViewStack();
        var color = RenderSystem.getShaderColor().clone();
        boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
        boolean depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        TextureTarget target = null;
        stack.pushMatrix();
        try {
            target = new TextureTarget(w * scale, h * scale, true, Minecraft.ON_OSX);
            target.setClearColor(0, 0, 0, 0);
            target.clear(Minecraft.ON_OSX);
            target.bindWrite(true);
            RenderSystem.setProjectionMatrix(new Matrix4f().setOrtho(0, w, h, 0, 1000, 21000),
                VertexSorting.ORTHOGRAPHIC_Z);
            stack.identity().translate(0, 0, -11000);
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setShaderColor(1, 1, 1, 1);
            RenderSystem.enableDepthTest();
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            var graphics = new GuiGraphics(mc, mc.renderBuffers().bufferSource());
            try {
                draw.accept(graphics);
            } finally {
                graphics.flush();
            }
            try (var image = new NativeImage(w * scale, h * scale, false)) {
                RenderSystem.bindTexture(target.getColorTextureId());
                image.downloadTexture(0, false);
                image.flipY();
                if (background) {
                    for (int y=0; y<image.getHeight(); y++) for (int x=0; x<image.getWidth(); x++) {
                        int pixel = image.getPixelRGBA(x,y);
                        image.setPixelRGBA(x,y,dev.modklin.bridge.Png.backgroundPixel(pixel));
                    }
                }
                image.writeToFile(path);
            }
        } finally {
            stack.popMatrix();
            RenderSystem.applyModelViewMatrix();
            RenderSystem.setProjectionMatrix(projection, sorting);
            RenderSystem.setShaderColor(color[0], color[1], color[2], color[3]);
            RenderSystem.disableScissor();
            RenderSystem.defaultBlendFunc();
            if (blend) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
            if (depth) RenderSystem.enableDepthTest(); else RenderSystem.disableDepthTest();
            if (target != null) target.destroyBuffers();
            mc.getMainRenderTarget().bindWrite(true);
        }
    }
}

