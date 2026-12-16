package dev.modklin;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.nio.file.*;
import java.util.Iterator;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.fluids.FluidStack;

final class Icons implements Bridge.Job {
    private final Minecraft mc = Minecraft.getInstance();
    private final Object level = mc.level;
    private final Iterator<ResourceLocation> items = BuiltInRegistries.ITEM.keySet().iterator();
    private final Iterator<ResourceLocation> fluids = BuiltInRegistries.FLUID.keySet().iterator();
    private final Path destination;
    private final Path cache = Dump.output();
    enum Mode { REFRESH, FILL_MISSING, COPY_ONLY }
    private final Mode mode;
    private int rendered, reused, failed;
    private long nextProgress;

    Icons(Path destination, Mode mode) {
        this.destination = destination;
        this.mode = mode;
    }

    @Override
    public boolean step() throws IOException {
        if (level != mc.level) throw new IOException("World changed");
        long deadline = System.nanoTime() + 6_000_000;
        while (items.hasNext() || fluids.hasNext()) {
            boolean fluid = !items.hasNext();
            var id = (fluid ? fluids : items).next();
            try {
                save(id, fluid);
            } catch (Exception | LinkageError e) {
                failed++;
                LogUtils.getLogger().warn("Modklin icon failed for {} {}", fluid ? "fluid" : "item", id, e);
            }
            if (System.nanoTime() >= deadline) {
                if (System.nanoTime() >= nextProgress) {
                    Bridge.chat("icons.progress",rendered+reused+failed, BuiltInRegistries.ITEM.size()+BuiltInRegistries.FLUID.size());
                    nextProgress = System.nanoTime() + 1_000_000_000;
                }
                return false;
            }
        }
        if (mode == Mode.REFRESH) Bridge.chat("icons.done",rendered,rendered+failed);
        return true;
    }

    String summary() {
        return "Rendered " + rendered + ", cached " + reused + ", failed " + failed;
    }

    private void save(ResourceLocation id, boolean fluid) throws IOException {
        for (String part : (id.getNamespace() + "/" + id.getPath()).split("/", -1)) {
            if (part.isEmpty() || part.equals(".") || part.equals(".."))
                throw new IOException("Invalid icon path " + id);
        }
        Path relative = Path.of("icons", fluid ? "fluids" : "items", id.getNamespace(), id.getPath() + ".png");
        Path file = destination.resolve(relative);
        Path old = cache.resolve(relative);
        if (mode != Mode.REFRESH && Files.isRegularFile(old) && Files.size(old) > 0) {
            Files.createDirectories(file.getParent());
            try {
                Files.createLink(file, old);
            } catch (IOException | UnsupportedOperationException e) {
                Files.copy(old, file);
            }
            reused++;
            return;
        }
        if (mode == Mode.COPY_ONLY) return;
        Files.createDirectories(file.getParent());
        // Replace the directory entry so previous snapshots keep their original pixels.
        Path temp = Files.createTempFile(file.getParent(), "icon-", ".tmp");
        try {
            Background.save(16, 16, 4, g -> {
                if (fluid) drawFluid(g, id);
                else {
                    Lighting.setupFor3DItems();
                    g.renderItem(BuiltInRegistries.ITEM.get(id).getDefaultInstance(), 0, 0);
                }
            }, temp);
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            rendered++;
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private void drawFluid(GuiGraphics g, ResourceLocation id) {
        var fluid = BuiltInRegistries.FLUID.get(id);
        if (fluid == Fluids.EMPTY) return;
        var stack = new FluidStack(fluid, 1000);
        var client = IClientFluidTypeExtensions.of(fluid);
        var sprite = mc.getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(client.getStillTexture(stack));
        int tint = client.getTintColor(stack);
        g.blit(0, 0, 0, 16, 16, sprite, (tint >> 16 & 255) / 255f, (tint >> 8 & 255) / 255f,
            (tint & 255) / 255f, (tint >>> 24) / 255f);

    }
}
