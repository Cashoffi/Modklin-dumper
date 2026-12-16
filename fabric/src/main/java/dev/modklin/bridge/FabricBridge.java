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
    enum Provider { JEI, REI, NONE }

    static Provider provider(boolean jei, boolean rei) {
        if (jei) return Provider.JEI;
        return rei ? Provider.REI : Provider.NONE;
    }

    @Override public void onInitializeClient() {
        FabricLoader loader = FabricLoader.getInstance();
        Job.loader = "fabric";
        loader.getAllMods().forEach(m -> Job.mods.put(m.getMetadata().getId(),m.getMetadata().getVersion().getFriendlyString()));
        Job.version = Job.mods.get("fabricloader");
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
        if (provider(loader.isModLoaded("jei"),loader.isModLoaded("roughlyenoughitems")) == Provider.REI) {
            try { Job.viewer = new ReiViewer(); }
            catch (LinkageError e) { org.apache.logging.log4j.LogManager.getLogger("Modklin").warn("REI unavailable",e); }
        }
    }
}
