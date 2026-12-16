package dev.modklin.bridge;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.AtlasTexture;
import net.minecraft.util.text.TranslationTextComponent;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientChatEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.fml.network.FMLNetworkConstants;
import net.minecraftforge.fml.ExtensionPoint;

@Mod("modklin_bridge")
public final class ForgeBridge {
    public ForgeBridge() {
        net.minecraftforge.fml.ModLoadingContext.get().registerExtensionPoint(ExtensionPoint.DISPLAYTEST,
                () -> org.apache.commons.lang3.tuple.Pair.of(() -> FMLNetworkConstants.IGNORESERVERONLY, (v,remote) -> true));
        if (FMLEnvironment.dist == Dist.CLIENT)
            FMLJavaModLoadingContext.get().getModEventBus().addListener(Client::setup);
    }

    static <S> void registerClientCommand(CommandDispatcher<S> dispatcher) {
        if (dispatcher.getRoot().getChild("modklin") == null) dispatcher.register(Job.command());
    }

    private static final class Client {
        static void setup(FMLClientSetupEvent event) {
            event.enqueueWork(() -> {
                Job.loader = "forge";
                ModList.get().getMods().forEach(m -> Job.mods.put(m.getModId(),m.getVersion().toString()));
                Job.version = Job.mods.get("forge");
                Job.fluidRenderer = fluid -> Capture.fluid(Minecraft.getInstance().getTextureAtlas(AtlasTexture.LOCATION_BLOCKS)
                        .apply(fluid.getAttributes().getStillTexture()),fluid.getAttributes().getColor());
                CommandDispatcher<Object> commands = new CommandDispatcher<>();
                registerClientCommand(commands);
                // Login and server reloads replace the client dispatcher.
                MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.NORMAL, false,
                        TickEvent.ClientTickEvent.class, (TickEvent.ClientTickEvent tick) -> {
                    if (tick.phase != TickEvent.Phase.END) return;
                    net.minecraft.client.network.play.ClientPlayNetHandler connection = Minecraft.getInstance().getConnection();
                    if (connection != null) registerClientCommand(connection.getCommands());
                });
                MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.NORMAL, false, ClientChatEvent.class, (ClientChatEvent chat) -> {
                    String text = chat.getMessage().trim();
                    if (!text.equals("/modklin") && !text.startsWith("/modklin ")) return;
                    chat.setCanceled(true);
                    try { commands.execute(text.substring(1),Client.class); }
                    catch (CommandSyntaxException e) {
                        Minecraft.getInstance().gui.getChat().addMessage(new TranslationTextComponent("modklin.usage"));
                    }
                });
                MinecraftForge.EVENT_BUS.addListener(net.minecraftforge.eventbus.api.EventPriority.NORMAL, false, TickEvent.RenderTickEvent.class, (TickEvent.RenderTickEvent tick) -> {
                    if (tick.phase == TickEvent.Phase.END) Job.frame();
                });
            });
        }
    }
}
