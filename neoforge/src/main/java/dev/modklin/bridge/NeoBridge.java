package dev.modklin.bridge;

import net.minecraft.client.Minecraft;
import net.minecraft.commands.Commands;
import net.minecraft.world.inventory.InventoryMenu;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.fluids.FluidStack;

public final class NeoBridge {
    public static boolean running() { return Job.running(); }

    public static void initialize(java.util.function.BooleanSupplier legacyRunning) {
        Job.legacyRunning = legacyRunning;
        Job.loader = "neoforge";
        ModList.get().getMods().forEach(m -> Job.mods.put(m.getModId(),m.getVersion().toString()));
        Job.version = Job.mods.get(Job.loader);
        if (Job.provider(Job.mods.keySet(),false) == Job.Provider.EMI) {
            try { Job.viewer = new EmiViewer(false); }
            catch (LinkageError e) { org.apache.logging.log4j.LogManager.getLogger("Modklin").warn("EMI unavailable",e); }
        }
        Job.fluidInfo = (fluid,row) -> {
            var stack = new FluidStack(fluid,1000);
            row.addProperty("name",fluid.getFluidType().getDescription(stack).getString());
            var client = IClientFluidTypeExtensions.of(fluid);
            row.addProperty("tint",client.getTintColor(stack));
            var texture = client.getStillTexture(stack);
            if (texture != null) row.addProperty("texture",texture.toString());
        };
        Job.fluidRenderer = fluid -> {
            var stack = new FluidStack(fluid,1000);
            var client = IClientFluidTypeExtensions.of(fluid);
            Capture.fluid(Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS)
                    .apply(client.getStillTexture(stack)),client.getTintColor(stack));
        };
    }

    public static com.mojang.brigadier.builder.LiteralArgumentBuilder<net.minecraft.commands.CommandSourceStack> command() {
        return Job.command(Commands.literal("modklin"));
    }

    public static void frame() { Job.frame(); }
}
