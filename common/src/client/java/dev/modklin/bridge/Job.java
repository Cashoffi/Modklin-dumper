package dev.modklin.bridge;

import com.google.gson.*;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import org.apache.logging.log4j.LogManager;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

final class Job {
    enum Provider { JEI, EMI, REI, NONE }

    static Provider provider(Set<String> ids, boolean fabric) {
        // TMRV exposes JEI's API and lifecycle, but EMI owns the actual layouts.
        boolean emi = ids.contains("emi");
        boolean jei = ids.contains("jei") && !(emi && ids.contains("toomanyrecipeviewers"));
        boolean rei = fabric && ids.contains("roughlyenoughitems");
        if (jei) return Provider.JEI;
        if (emi) return Provider.EMI;
        return rei ? Provider.REI : Provider.NONE;
    }

    interface Viewer {
        default List<ItemStack> itemOrder() { return List.of(); }
        void collect(Bridge bridge, BufferedWriter out, List<Bridge.Category> backgrounds) throws IOException;
    }
    static Viewer viewer;
    static java.util.function.BiConsumer<Fluid,JsonObject> fluidInfo;
    static Consumer<Fluid> fluidRenderer;
    static String loader, version;
    static final Map<String,String> mods = new HashMap<>();
    private static Job active;
    static java.util.function.BooleanSupplier legacyRunning = () -> false;
    static boolean running() { return active != null; }
    private final Minecraft mc = Minecraft.getInstance();

    static <S> LiteralArgumentBuilder<S> command(LiteralArgumentBuilder<S> root) {
        return root.executes(c -> { say("usage"); return 0; }).then(LiteralArgumentBuilder.<S>literal("dump")
                .executes(c -> start(false)).then(LiteralArgumentBuilder.<S>literal("icons").executes(c -> start(true))));
    }

    private static void say(String key, Object... args) {
        var player = Minecraft.getInstance().player;
        if (player != null) player.sendSystemMessage(Component.translatable("modklin."+key,args));
    }

    static int start(boolean icons) {
        if (running() || legacyRunning.getAsBoolean()) say("busy");
        else if (Minecraft.getInstance().level == null) say("failed");
        else {
            active = new Job(icons);
            return 1;
        }
        return 0;
    }

    static void frame() {
        if (active == null) return;
        try {
            if (!active.step()) return;
        } catch (Exception | LinkageError e) {
            LogManager.getLogger("Modklin").error("Dump failed",e);
            say("failed");
        }
        active.capture.close();
        if (active.pending != null) Publisher.cleanup(active.pending);
        active = null;
    }

    private final Capture capture = new Capture();
    private final Path root = mc.gameDirectory.toPath().resolve(".modklin"), old = root.resolve("dump");
    private final boolean iconsOnly;
    private boolean reuseIcons;
    private final Queue<JsonObject> icons = new ArrayDeque<>();
    private final List<Bridge.Category> backgrounds = new ArrayList<>();
    private int index, done, total, failedIcons, savedBackgrounds;
    private Path pending;
    private Bridge bridge;
    private CompletableFuture<Void> serverTask;
    private final Object level = mc.level;

    Job(boolean iconsOnly) { this.iconsOnly = iconsOnly; }

    private JsonElement read(String name) throws IOException {
        try (Reader r = Files.newBufferedReader(old.resolve(name))) {
            return new JsonParser().parse(r);
        }
    }

    private void prepare() throws IOException {
        Files.createDirectories(root);
        pending = Files.createTempDirectory(root,"pending-");
        Files.createDirectory(pending.resolve("icons"));
        JsonArray rows;
        if (iconsOnly) {
            bridge = new Bridge(read("manifest.json").getAsJsonObject(),loader);
            rows = read("registries.json").getAsJsonArray();
        } else {
            // Dumps without the orientation marker may contain inverted PNGs.
            if (Files.isRegularFile(old.resolve("manifest.json"))) {
                try {
                    var previous = read("manifest.json").getAsJsonObject();
                    reuseIcons = new JsonPrimitive("top_left").equals(previous.getAsJsonObject("capabilities")
                            .getAsJsonObject("icons").get("origin"));
                } catch (IOException | RuntimeException ignored) { /* regenerate */ }
            }
            MinecraftServer server = mc.getSingleplayerServer();
            bridge = new Bridge(loader,version,mods,server != null);
            Snapshot snapshot = new Snapshot(bridge,pending);
            snapshot.client(mc);
            rows = snapshot.registry;
            if (server == null) {
                snapshot.server(null,mc.getConnection().getRecipeManager(),mc.level.registryAccess());
                serverTask = CompletableFuture.completedFuture(null);
            } else {
                serverTask = CompletableFuture.runAsync(() -> {
                    try { snapshot.server(server,server.getRecipeManager(),server.registryAccess()); }
                    catch (IOException e) { throw new UncheckedIOException(e); }
                },server);
            }
        }
        for (JsonElement e : rows) {
            JsonObject row = e.getAsJsonObject();
            String kind = row.get("kind").getAsString();
            if (kind.equals("item") || kind.equals("fluid")) icons.add(row);
        }
        total = icons.size();
    }

    private void collect() throws IOException {
        if (viewer == null) return;
        bridge.caps.add("categories",Bridge.obj("file","categories.json","status","complete"));
        try (BufferedWriter out = Files.newBufferedWriter(pending.resolve("recipes.ndjson"),StandardOpenOption.APPEND)) {
            try { viewer.collect(bridge,out,backgrounds); }
            catch (RuntimeException | LinkageError e) {
                bridge.partial("categories",e.toString());
                bridge.partial("recipes",e.toString());
            }
        }
    }

    private void icon(JsonObject row) throws IOException {
        String kind = row.get("kind").getAsString(), id = row.get("id").getAsString();
        String path = Bridge.icon(kind,id);
        Path file = pending.resolve(path);
        if (reuseIcons && Publisher.reuse(old.resolve(path),file)) return;
        ResourceLocation key = ResourceLocation.parse(id);
        capture.save(file,16,16,4,false,() -> {
            if (kind.equals("item")) Capture.graphics().renderItem(BuiltInRegistries.ITEM.get(key).getDefaultInstance(),0,0);
            else if (!id.equals("minecraft:empty")) fluidRenderer.accept(BuiltInRegistries.FLUID.get(key));
        });
    }

    private boolean step() throws IOException {
        if (pending == null) {
            if (iconsOnly && (!Files.isRegularFile(old.resolve("manifest.json"))
                    || !Files.isRegularFile(old.resolve("registries.json")))) {
                say("missing");
                return true;
            }
            say("start");
            prepare();
            say("icons.progress",0,total);
            return false;
        }
        if (serverTask != null) {
            if (!serverTask.isDone()) return false;
            serverTask.join();
            serverTask = null;
            if (level != mc.level) throw new IOException("World changed");
            CaptureScope.resetHits();
            collect();
            bridge.applyLayouts(pending.resolve("recipes.ndjson"));
            return false;
        }
        long start = System.nanoTime();
        for (int n=0; n<32 && !icons.isEmpty(); n++) {
            JsonObject row = icons.remove();
            try { icon(row); }
            catch (Exception | LinkageError e) { failedIcons++; bridge.partial("icons",row.get("id")+": "+e); }
            if (++done % 500 == 0) say("icons.progress",done,total);
            if (System.nanoTime()-start >= 6000000L) break;
        }
        if (!icons.isEmpty()) return false;
        if (index < backgrounds.size()) {
            Bridge.Category c = backgrounds.get(index);
            String path = "backgrounds/"+(index++)+"_"+c.id.replaceAll("[^A-Za-z0-9._-]","_")+".png";
            try {
                Path file = pending.resolve(path);
                int width = c.row.get("width").getAsInt(), height = c.row.get("height").getAsInt();
                boolean saved;
                try {
                    saved = capture.save(file,width,height,2,true,c.draw);
                } catch (RuntimeException | LinkageError e) {
                    if (c.alternateDraw == null) throw e;
                    saved = false;
                }
                if (!saved && c.alternateDraw != null) saved = capture.save(file,width,height,2,true,c.alternateDraw);
                if (!saved) throw new IOException("Empty category background");
                c.row.addProperty("background_png",path);
                savedBackgrounds++;
            } catch (Exception | LinkageError e) { bridge.partial("categories",c.id+": "+e); }
            return false;
        }
        if (!iconsOnly && bridge.caps.getAsJsonObject("categories").has("file")) {
            long suppressed = CaptureScope.hitCount();
            LogManager.getLogger("Modklin").info("JEI background capture suppressed {} slot ingredient draws across {} backgrounds",
                    suppressed, savedBackgrounds);
            Publisher.json(pending,"categories.json",bridge.categories);
        }
        Publisher.json(pending,"manifest.json",bridge.manifest);
        Publisher.commit(pending,iconsOnly);
        boolean partial = bridge.caps.entrySet().stream().anyMatch(e ->
                "partial".equals(e.getValue().getAsJsonObject().get("status").getAsString()));
        say("icons.done",total-failedIcons,total);
        if (!iconsOnly && viewer != null) say("categories",bridge.categories.size(),savedBackgrounds);
        say(partial ? "partial" : "done",".modklin/dump/");
        return true;
    }
}
