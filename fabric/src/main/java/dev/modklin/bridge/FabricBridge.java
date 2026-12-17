package dev.modklin.bridge;

import net.fabricmc.fabric.api.client.command.v2.ClientCommandManager;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderHandler;
import net.fabricmc.fabric.api.client.render.fluid.v1.FluidRenderHandlerRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.HudRenderCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;

public final class FabricBridge implements ClientModInitializer {
    @Override public void onInitializeClient() {
        FabricLoader loader = FabricLoader.getInstance();
        Job.loader = "fabric";
        loader.getAllMods().forEach(m -> Job.mods.put(m.getMetadata().getId(),m.getMetadata().getVersion().getFriendlyString()));
        Job.version = Job.mods.get("fabricloader");
        Job.fluidInfo = (fluid,row) -> {
            var variant = net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant.of(fluid);
            row.addProperty("name",net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariantAttributes.getName(variant).getString());
            var handler = FluidRenderHandlerRegistry.INSTANCE.get(fluid);
            if (handler == null) return;
            var mc = Minecraft.getInstance();
            var pos = mc.player.blockPosition();
            row.addProperty("tint",handler.getFluidColor(mc.level,pos,fluid.defaultFluidState()));
            var sprites = handler.getFluidSprites(mc.level,pos,fluid.defaultFluidState());
            if (sprites != null && sprites.length > 0 && sprites[0] != null)
                row.addProperty("texture",sprites[0].contents().name().toString());
        };
        Job.fluidRenderer = fluid -> {
            FluidRenderHandler handler = FluidRenderHandlerRegistry.INSTANCE.get(fluid);
            Minecraft mc = Minecraft.getInstance();
            BlockPos pos = mc.player.blockPosition();
            Capture.fluid(handler.getFluidSprites(mc.level,pos,fluid.defaultFluidState())[0],
                    handler.getFluidColor(mc.level,pos,fluid.defaultFluidState()));
        };
        ClientCommandRegistrationCallback.EVENT.register((dispatcher, context) -> dispatcher.register(Job.command(ClientCommandManager.literal("modklin"))));
        HudRenderCallback.EVENT.register((pose,delta) -> Job.frame());
        // JEI installs its viewer in onRuntimeAvailable, possibly after this initializer.
        try {
            switch (Job.provider(Job.mods.keySet(),true)) {
                case EMI -> Job.viewer = new EmiViewer(true);
                case REI -> Job.viewer = new ReiViewer();
            }
        } catch (LinkageError e) {
            org.apache.logging.log4j.LogManager.getLogger("Modklin").warn("Viewer unavailable",e);
        }
    }
}
