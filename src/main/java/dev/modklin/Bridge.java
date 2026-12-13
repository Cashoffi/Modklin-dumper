package dev.modklin;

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
        NeoForge.EVENT_BUS.addListener(this::commands);
        NeoForge.EVENT_BUS.addListener(this::frame);
    }

    private void commands(RegisterClientCommandsEvent event) {
        var dump = Commands.literal("dump").executes(c -> start("auto", null));
        dump.then(Commands.literal("icons").executes(c -> {
            if (running != null) return fail("Выгрузка уже идёт");
            running = new Icons(Dump.output(), Icons.Mode.REFRESH);
            chat("Обновление иконок");
            return 1;
        }));
        for (String source : new String[]{"auto", "emi", "jei"}) {
            dump.then(Commands.literal(source).executes(c -> start(source, null))
                .then(Commands.argument("category", ResourceLocationArgument.id())
                    .executes(c -> start(source, c.getArgument("category", ResourceLocation.class).toString()))));
        }
        dump.then(Commands.argument("category", ResourceLocationArgument.id())
            .executes(c -> start("auto", c.getArgument("category", ResourceLocation.class).toString())));
        event.getDispatcher().register(Commands.literal("modklin").then(dump));
    }

    private int start(String source, String filter) {
        if (running != null) return fail("Выгрузка уже идёт");
        var mods = ModList.get();
        if (source.equals("auto")) source = mods.isLoaded("emi") ? "emi" : "jei";
        if (!mods.isLoaded(source)) return fail("Источник недоступен. Установите EMI или JEI.");
        try {
            var recipes = new RecipeIndex(Minecraft.getInstance().level);
            var categories = source.equals("emi") ? EmiSource.categories() : JeiSource.categories();
            if (filter != null) categories.removeIf(c -> !filter.equals(c.id()));
            if (categories.isEmpty()) return fail("Нет категорий для выгрузки " + (filter == null ? "" : filter));
            running = new Dump(source, categories, recipes, filter == null);
            chat("Источник " + source + ", категорий " + categories.size());
            return 1;
        } catch (Exception | LinkageError e) {
            return fail(e.toString());
        }
    }

    private void frame(RenderFrameEvent.Pre event) {
        if (running == null) return;
        try {
            if (running.step()) running = null;
        } catch (Exception | LinkageError e) {
            running.abort();
            running = null;
            fail("Выгрузка прервана. " + e);
        }
    }

    private static int fail(String message) {
        chat(message);
        return 0;
    }

    static void chat(String message) {
        Minecraft.getInstance().gui.getChat().addMessage(Component.literal("[Modklin] " + message));
    }
}
