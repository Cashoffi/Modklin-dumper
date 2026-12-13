package dev.modklin;

import com.google.gson.*;
import com.google.gson.stream.JsonWriter;
import java.io.*;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Instant;
import java.util.*;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Registry;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.resources.RegistryOps;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.registries.Registries;
import net.neoforged.fml.ModList;

final class Dump implements Source, Bridge.Job {
    private static final Gson JSON = new GsonBuilder().serializeNulls().disableHtmlEscaping().create();
    private record CategoryRow(String id, String title, int width, int height, String icon_item,
                               List<String> workstations, String background_png) {}
    private record RecipeRow(String id, String category_id, int width, int height, List<Slot> slots,
                             String source, JsonElement raw_json, String raw_json_error) {}

    private final RecipeIndex recipes;
    private final boolean emi;
    private record Pending(int index, Card card) {}
    private final Queue<Pending> pending = new ArrayDeque<>();
    private int managed, synthetic, dataMaps, encoded;

    private final Minecraft mc = Minecraft.getInstance();
    private final Object level = mc.level;
    static Path output() {
        return Minecraft.getInstance().gameDirectory.toPath().toAbsolutePath().normalize().resolve(".modklin/dump");
    }

    private final Path output = output();
    private final Icons icons;
    private final Path stage;
    private final List<Category> categories;
    private final List<CategoryRow> rows = new ArrayList<>();
    private final List<Map<String,Object>> errors = new ArrayList<>();
    private final JsonWriter writer;
    private final int tagCount;
    private int index, cursor, total, images, width, height;
    private Layout layout;
    private String background;
    private boolean triedBackground;
    private long nextProgress;

    Dump(String viewer, List<Category> categories, RecipeIndex recipes, boolean full) throws IOException {
        this.categories = categories;
        this.recipes = recipes;
        emi = viewer.equals("emi");
        Files.createDirectories(output.getParent());
        stage = Files.createTempDirectory(output.getParent(), "pending-");
        icons = new Icons(stage, full ? Icons.Mode.FILL_MISSING : Icons.Mode.COPY_ONLY);
        Files.createDirectory(stage.resolve("backgrounds"));
        write("meta", Map.of("schema_version", 2,
            "mods", ModList.get().getMods().stream()
                .sorted(Comparator.comparing(mod -> mod.getModId()))
                .map(mod -> Map.of("id", mod.getModId(), "version", mod.getVersion().toString())).toList(), "minecraft_version", SharedConstants.getCurrentVersion().getName(),
            "loader", "neoforge", "loader_version", ModList.get().getModContainerById("neoforge")
                .orElseThrow().getModInfo().getVersion().toString(),
            "viewer", viewer, "timestamp", Instant.now().toString(),
            "icons", Map.of("items", "icons/items/<namespace>/<path>.png",
                "fluids", "icons/fluids/<namespace>/<path>.png", "size", 64)));
        var access = Objects.requireNonNull(mc.level).registryAccess();
        var items = tags(access.registryOrThrow(Registries.ITEM));
        var fluids = tags(access.registryOrThrow(Registries.FLUID));
        tagCount = items.size() + fluids.size();
        var combined = new TreeMap<>(items);
        fluids.forEach(combined::putIfAbsent);
        write("tags", combined);
        write("fluid_tags", fluids);
        writer = new JsonWriter(Files.newBufferedWriter(stage.resolve("recipes.json")));
        writer.beginArray();
    }

    private static <T> Map<String,List<String>> tags(Registry<T> registry) {
        var result = new TreeMap<String,List<String>>();
        registry.getTags().forEach(pair -> result.put("#" + pair.getFirst().location(),
            pair.getSecond().stream().map(h -> registry.getKey(h.value()).toString()).sorted().toList()));
        return result;
    }

    private void write(String name, Object data) throws IOException {
        try (var out = Files.newBufferedWriter(stage.resolve(name + ".json"))) {
            JSON.toJson(data, out);
        }
    }

    private void error(String phase, Throwable e) {
        errors.add(Map.of("category_id", categories.get(index).id(), "phase", phase,
            "recipe_index", cursor, "message", e.toString()));
    }

    public boolean step() throws IOException {
        if (level != mc.level) throw new IOException("Мир изменился");
        long deadline = System.nanoTime() + 6_000_000;
        while (index < categories.size()) {
            var category = categories.get(index);
            if (layout == null) {
                cursor = 0;
                recipes.beginCategory();
                background = null;
                triedBackground = false;
                try {
                    layout = category.load().get();
                    width = layout.width();
                    height = layout.height();
                } catch (Exception | LinkageError e) {
                    error("category", e);
                    index++;
                    continue;
                }
            }
            if (cursor < layout.recipes().size()) {
                Card card = null;
                try {
                    card = layout.recipes().get(cursor).get();
                } catch (Exception | LinkageError e) {
                    error("recipe", e);
                }
                if (card != null) {
                    if (emi && !RecipeIndex.isTable(category.id()) && recipes.direct(card) == null)
                        pending.add(new Pending(cursor, card));
                    else export(category.id(), card);
                }
                cursor++;
            } else if (!pending.isEmpty()) {
                var deferred = pending.remove();
                cursor = deferred.index();
                export(category.id(), deferred.card());
                cursor = layout.recipes().size();
            } else {
                rows.add(new CategoryRow(category.id(), layout.title(), width, height, layout.icon(),
                    layout.stations(), background));
                layout = null;
                index++;
            }
            if (System.nanoTime() >= deadline) {
                if (System.nanoTime() >= nextProgress) {
                    Bridge.chat("Категорий " + index + "/" + categories.size() + ", рецептов " + total);
                    nextProgress = System.nanoTime() + 1_000_000_000;
                }
                return false;
            }
        }
        if (!icons.step()) return false;
        writer.endArray().close();
        write("categories", rows);
        write("errors", errors);
        publish();
        Bridge.chat("recipe_manager " + managed + ", synthetic_emi " + synthetic + ", datamap " + dataMaps
            + ", raw_json " + encoded + "/" + managed);
        Bridge.chat("Категорий " + rows.size() + ", фонов " + images + ", рецептов " + total
            + ", тегов " + tagCount + ", ошибок " + errors.size() + ". " + icons.summary() + ". " + output);
        return true;
    }

    private void export(String id, Card card) throws IOException {
        var matches = recipes.resolve(id, card, emi);
        for (var match : matches) {
            var holder = match.holder();
            String key = Objects.toString(card.id(), id + "@" + cursor);
            String source;
            JsonElement raw = null;
            String failure = null;
            if (holder != null) {
                managed++;
                key = holder.id().toString();
                source = "recipe_manager";
                try {
                    var ops = RegistryOps.create(JsonOps.INSTANCE, mc.level.registryAccess());
                    raw = Recipe.CODEC.encodeStart(ops, holder.value()).getOrThrow();
                    encoded++;
                } catch (Exception | LinkageError e) {
                    failure = e.toString();
                }
            } else if (RecipeIndex.isTable(id)) {
                dataMaps++;
                source = "datamap";
            } else {
                synthetic++;
                source = "synthetic_emi";
            }
            JSON.toJson(new RecipeRow(key, id, card.width(), card.height(), match.slots(), source, raw, failure),
                RecipeRow.class, writer);
            total++;
        }
        if (matches.isEmpty()) return;
        if (triedBackground) return;
        triedBackground = true;
        width = card.width();
        height = card.height();
        String file = "backgrounds/" + index + "_" + id.replaceAll("[^a-z0-9._-]", "_") + ".png";
        try {
            Background.save(card, stage.resolve(file));
            background = file;
            images++;
        } catch (Exception | LinkageError e) {
            error("background", e);

        }
    }

    private void publish() throws IOException {
        Path previous = output.resolveSibling("previous-" + UUID.randomUUID());
        boolean exists = Files.exists(output);
        if (exists) {
            try {
                Files.move(output, previous);
            } catch (AccessDeniedException locked) {
                overwrite();
                return;
            }
        }
        try {
            Files.move(stage, output);
        } catch (IOException e) {
            if (exists) Files.move(previous, output);
            if (e instanceof AccessDeniedException) {
                overwrite();
                return;
            }
            throw e;
        }
        if (exists) Bridge.chat("Предыдущий дамп сохранён в " + previous);
    }

    private void overwrite() throws IOException {
        Files.walkFileTree(stage, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attrs)
                    throws IOException {
                Files.createDirectories(output.resolve(stage.relativize(dir)));
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs)
                    throws IOException {
                Path target = output.resolve(stage.relativize(file));
                if (Files.exists(target) && Files.isSameFile(file, target)) Files.delete(file);
                else Files.move(file, target, StandardCopyOption.REPLACE_EXISTING);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path dir, IOException error) throws IOException {
                if (error != null) throw error;
                Files.delete(dir);
                return FileVisitResult.CONTINUE;
            }
        });
        Bridge.chat("Папка занята, файлы обновлены на месте без резервной копии.");
    }

    public void abort() {
        try { writer.close(); } catch (IOException ignored) {}
    }
}
