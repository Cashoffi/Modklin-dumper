package dev.modklin.bridge;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.extensions.common.IClientFluidTypeExtensions;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;

@Mod("modklin_bridge")
public final class ForgeBridge {
    public ForgeBridge() {
        if (FMLEnvironment.dist == Dist.CLIENT)
            FMLJavaModLoadingContext.get().getModEventBus().addListener(Client::setup);
    }

    static <S> void registerClientCommand(CommandDispatcher<S> dispatcher) {
        if (dispatcher.getRoot().getChild("modklin") == null)
            dispatcher.register(Job.command(LiteralArgumentBuilder.literal("modklin")));
    }

    private static final class Client {
        static void commands(RegisterClientCommandsEvent event) {
            registerClientCommand(event.getDispatcher());
        }

        static void setup(FMLClientSetupEvent event) {
            event.enqueueWork(() -> {
                Job.loader = "forge";
                ModList.get().getMods().forEach(m -> Job.mods.put(m.getModId(),m.getVersion().toString()));
                Job.version = Job.mods.get("forge");
                Job.fluidRenderer = fluid -> Capture.fluid(Minecraft.getInstance().getTextureAtlas(TextureAtlas.LOCATION_BLOCKS)
                        .apply(IClientFluidTypeExtensions.of(fluid).getStillTexture()),IClientFluidTypeExtensions.of(fluid).getTintColor());
                MinecraftForge.EVENT_BUS.addListener(Client::commands);
                MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.NORMAL, false, TickEvent.RenderTickEvent.class, (TickEvent.RenderTickEvent tick) -> {
                    if (tick.phase == TickEvent.Phase.END) Job.frame();
                });
            });
        }
    }
}
