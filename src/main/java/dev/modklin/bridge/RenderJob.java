package dev.modklin.bridge;

import com.google.gson.*;
import net.minecraft.client.Minecraft;
import net.minecraft.command.ICommandSender;
import net.minecraft.item.*;
import net.minecraft.nbt.JsonToNBT;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.text.TextComponentTranslation;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fml.common.registry.ForgeRegistries;
import org.apache.logging.log4j.*;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.function.Supplier;

final class RenderJob {
    interface Category {
        void export(JsonArray rows, Capture capture, Path dir, int index, MachineRecipes machines) throws Exception;
    }

    // Only the optional JEI plugin knows about JEI classes.
    static Supplier<List<Category>> categories;
    static final Logger LOG = LogManager.getLogger("Modklin Bridge");
    private final Minecraft mc;
    private final ICommandSender sender;
    private final boolean iconsOnly;
    private final Path root, old;
    private final Capture capture = new Capture();
    private final Queue<JsonObject> icons = new ArrayDeque<>();
    private final JsonArray rows = new JsonArray();
    private List<Category> tasks;
    private MachineRecipes machines;
    private Path pending;
    private JsonObject manifest, caps;
    private int total, failed, index, backgrounds;

    RenderJob(Minecraft mc, ICommandSender sender, boolean iconsOnly) {
        this.mc = mc;
        this.sender = sender;
        this.iconsOnly = iconsOnly;
        root = mc.gameDir.toPath().resolve(".modklin");
        old = root.resolve("dump");
    }

    private void say(String key, Object... args) {
        sender.sendMessage(new TextComponentTranslation(key, args));
    }

    private JsonElement read(String name) throws IOException {
        try (Reader in = Files.newBufferedReader(old.resolve(name))) {
            return new JsonParser().parse(in);
        }
    }

    private void start() throws IOException {
        Files.createDirectories(root);
        pending = Files.createTempDirectory(root, "pending-");
        Files.createDirectory(pending.resolve("icons"));
        JsonArray registry;
        if (iconsOnly) {
            manifest = read("manifest.json").getAsJsonObject();
            if (!"1.12.2".equals(manifest.get("mc_version").getAsString())
                    || manifest.get("bridge_schema_version").getAsInt() != 1) throw new IOException("Wrong dump");
            registry = read("registries.json").getAsJsonArray();
        } else {
            Snapshot snapshot = new Snapshot(mc);
            snapshot.write(pending);
            manifest = snapshot.manifest;
            registry = snapshot.registries;
            if (categories != null) {
                try {
                    machines = snapshot.machines;
                    tasks = categories.get();
                } catch (RuntimeException | LinkageError e) {
                    machines.partial("Cannot enumerate JEI categories: " + e);
                    LOG.warn("Cannot enumerate JEI categories", e);
                }
            }
        }
        caps = manifest.getAsJsonObject("capabilities");
        Set<String> seen = new HashSet<>();
        for (JsonElement element : registry) {
            JsonObject row = element.getAsJsonObject();
            String kind = row.get("kind").getAsString();
            if (!"item".equals(kind) && !"fluid".equals(kind)) continue;
            if (seen.add(kind + ":" + row.get("id") + ":" + row.get("legacy_meta"))) icons.add(row);
        }
        total = icons.size();
        say("modklin.icons.progress", 0, total);
    }

    private void icon(JsonObject row) throws Exception {
        String id = row.get("id").getAsString();
        boolean fluid = "fluid".equals(row.get("kind").getAsString());
        int meta = fluid ? 0 : row.get("legacy_meta").getAsInt();
        String name = Bridge.iconPath(id, meta, fluid);
        Path file = pending.resolve(name), previous = old.resolve(name);
        if (!iconsOnly && Publisher.reuse(previous, file)) return;
        if (fluid) {
            capture.save(file, 16, 16, 4, () -> capture.fluid(FluidRegistry.getFluid(id)));
        } else {
            Item item = ForgeRegistries.ITEMS.getValue(new ResourceLocation(id));
            if (item == null || !id.equals(String.valueOf(item.getRegistryName()))) throw new IOException(id);
            ItemStack stack = new ItemStack(item, 1, meta);
            if (row.has("nbt")) stack.setTagCompound(JsonToNBT.getTagFromJson(row.get("nbt").getAsString()));
            capture.save(file, 16, 16, 4, () -> capture.item(stack));
        }
    }

    boolean frame() {
        try {
            if (pending == null) {
                if (iconsOnly && !Files.isRegularFile(old.resolve("registries.json"))) {
                    say("modklin.missing");
                    return true;
                }
                say("modklin.start");
                start();
                return false;
            }
            long start = System.nanoTime();
            for (int n = 0; n < 32 && !icons.isEmpty(); n++) {
                JsonObject row = icons.remove();
                try {
                    icon(row);
                } catch (Exception | LinkageError e) {
                    failed++;
                    LOG.warn("Icon failed: " + row.get("id"), e);
                }
                int done = total - icons.size();
                if (done % 500 == 0) say("modklin.icons.progress", done, total);
                if (System.nanoTime() - start >= 6000000L) break;
            }
            if (!icons.isEmpty()) return false;
            if (tasks != null && index < tasks.size()) {
                try {
                    tasks.get(index).export(rows, capture, pending, index, machines);
                    backgrounds++;
                } catch (Exception | LinkageError e) {
                    if (e instanceof UncheckedIOException) throw e;
                    LOG.warn("JEI category failed: " + index, e);
                }
                index++;
                return false;
            }
            capture.close();
            caps.add("icons", Bridge.icons(failed == 0));
            if (tasks != null) {
                Publisher.json(pending, "categories.json", rows);
                caps.add("categories", Bridge.obj("file", "categories.json",
                        "status", backgrounds == tasks.size() ? "complete" : "partial"));
            }
            Publisher.json(pending, "manifest.json", manifest);
            Publisher.commit(pending, iconsOnly);
            say("modklin.icons.done", total - failed, total);
            if (tasks != null) say("modklin.categories", rows.size(), backgrounds);
            boolean partial = caps.entrySet().stream().anyMatch(e ->
                    "partial".equals(e.getValue().getAsJsonObject().get("status").getAsString()));
            say(partial ? "modklin.partial" : "modklin.done", ".modklin/dump/");
        } catch (Exception | LinkageError failure) {
            LOG.error("Dump failed", failure);
            if (pending != null) Publisher.cleanup(pending);
            capture.close();
            say("modklin.failed");
        }
        return true;
    }
}
