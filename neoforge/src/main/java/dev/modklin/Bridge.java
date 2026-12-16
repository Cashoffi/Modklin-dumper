package dev.modklin;

import dev.modklin.bridge.NeoBridge;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;

@Mod(value = "modklin_bridge", dist = Dist.CLIENT)
public final class Bridge {
    interface Job {
        boolean step() throws java.io.IOException;
        default void abort() {}
    }

    private Job running;

    public Bridge() {
        NeoBridge.initialize(() -> running != null);
        NeoForge.EVENT_BUS.addListener(this::commands);
        NeoForge.EVENT_BUS.addListener(this::frame);
    }

    private void commands(RegisterClientCommandsEvent event) {
        var dump = Commands.literal("legacy").executes(c -> start("auto", null));
        dump.then(Commands.literal("icons").executes(c -> {
            if (running != null || NeoBridge.running()) return fail("busy");
            running = new Icons(Dump.output(), Icons.Mode.REFRESH);
            chat("start");
            return 1;
        }));
        for (String source : new String[]{"auto", "emi", "jei"}) {
            dump.then(Commands.literal(source).executes(c -> start(source, null))
                .then(Commands.argument("category", ResourceLocationArgument.id())
                    .executes(c -> start(source, c.getArgument("category", ResourceLocation.class).toString()))));
        }
        dump.then(Commands.argument("category", ResourceLocationArgument.id())
            .executes(c -> start("auto", c.getArgument("category", ResourceLocation.class).toString())));
        event.getDispatcher().register(NeoBridge.command().then(dump));
    }

    private int start(String source, String filter) {
        if (running != null || NeoBridge.running()) return fail("busy");
        var mods = ModList.get();
        if (source.equals("auto")) source = mods.isLoaded("emi") ? "emi" : "jei";
        if (!mods.isLoaded(source)) return fail("failed");
        try {
            var recipes = new RecipeIndex(Minecraft.getInstance().level);
            var categories = source.equals("emi") ? EmiSource.categories() : JeiSource.categories();
            if (filter != null) categories.removeIf(c -> !filter.equals(c.id()));
            if (categories.isEmpty()) return fail("failed");
            running = new Dump(source, categories, recipes, filter == null);
            chat("start");
            return 1;
        } catch (Exception | LinkageError e) {
            com.mojang.logging.LogUtils.getLogger().error("Legacy dump failed",e);
            return fail("failed");
        }
    }

    private void frame(RenderFrameEvent.Pre event) {
        NeoBridge.frame();
        if (running == null) return;
        try {
            if (running.step()) running = null;
        } catch (Exception | LinkageError e) {
            com.mojang.logging.LogUtils.getLogger().error("Legacy job failed",e);
            running.abort();
            running = null;
            fail("failed");
        }
    }

    private static int fail(String message) {
        chat(message);
        return 0;
    }

    static void chat(String message, Object... args) {
        Minecraft.getInstance().gui.getChat().addMessage(Component.translatable("modklin." + message,args));
    }
}
