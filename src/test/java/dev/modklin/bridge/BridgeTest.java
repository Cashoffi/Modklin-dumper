package dev.modklin.bridge;

import com.google.gson.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import static org.junit.Assert.*;

public class BridgeTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();

    private JsonObject roundTrip(JsonObject data) {
        return new JsonParser().parse(Bridge.JSON.toJson(data)).getAsJsonObject();
    }

    @Test public void manifest() {
        Map<String,String> mods = new LinkedHashMap<>();
        mods.put("zzz", "1");
        mods.put("aaa", "2");
        JsonObject m = roundTrip(Bridge.manifest("abc", "14.23.5.2860", true, mods));
        assertEquals(1, m.get("bridge_schema_version").getAsInt());
        assertEquals("abc", m.get("dump_id").getAsString());
        assertEquals("1.12.2", m.get("mc_version").getAsString());
        assertEquals("forge", m.getAsJsonObject("loader").get("id").getAsString());
        assertEquals("integrated_server", m.get("side").getAsString());
        assertEquals("client", Bridge.manifest("b", "14", false, mods).get("side").getAsString());
        assertEquals("ore_dictionary", m.get("tag_system").getAsString());
        assertEquals("aaa", m.getAsJsonArray("mods").get(0).getAsJsonObject().get("id").getAsString());
        JsonObject caps = m.getAsJsonObject("capabilities");
        assertEquals("unavailable", caps.getAsJsonObject("categories").get("status").getAsString());
        for (String file : Arrays.asList("registries.json", "tags.json", "recipes.ndjson",
                "loot_tables.ndjson", "names.json", "creative_tabs.json")) {
            JsonObject c = caps.getAsJsonObject(file.split("[.]")[0]);
            assertEquals(file, c.get("file").getAsString());
            assertEquals("complete", c.get("status").getAsString());
        }
    }

    @Test public void iconPaths() {
        assertEquals("icons/items/minecraft/leaves.png", Bridge.iconPath("minecraft:leaves", 0, false));
        for (int meta = 1; meta <= 3; meta++) {
            assertEquals("icons/items/minecraft/leaves__meta_" + meta + ".png",
                    Bridge.iconPath("minecraft:leaves", meta, false));
        }
        assertEquals("icons/fluids/minecraft/water.png", Bridge.iconPath("water", 0, true));
        assertEquals("icons/fluids/mod/hot/oil.png", Bridge.iconPath("mod:hot/oil", 0, true));
        assertThrows(IllegalArgumentException.class, () -> Bridge.iconPath("bad:../../file", 0, false));
        JsonObject icons = roundTrip(Bridge.icons(true));
        assertEquals(64, icons.get("size").getAsInt());
        assertEquals("complete", icons.get("status").getAsString());
        assertEquals("partial", Bridge.icons(false).get("status").getAsString());
        assertEquals("icons/items/<namespace>/<path>__meta_<meta>.png", icons.get("item_meta_pattern").getAsString());
    }

    @Test public void categories() throws IOException {
        Path dir = temp.getRoot().toPath();
        JsonObject craft = Bridge.category("minecraft.crafting", "Crafting", 116, 54);
        craft.getAsJsonArray("workstations").add(Bridge.stack("minecraft:crafting_table", 0, 1));
        craft.getAsJsonArray("slots").add(Bridge.obj("x", 94, "y", 18, "width", 18, "height", 18, "role", "output"));
        craft.addProperty("background_png", "backgrounds/0_minecraft.crafting.png");
        Publisher.json(dir, "categories.json", Arrays.asList(craft,
                Bridge.category("minecraft.smelting", "Smelting", 82, 54)));
        try (Reader in = Files.newBufferedReader(dir.resolve("categories.json"))) {
            JsonArray rows = new JsonParser().parse(in).getAsJsonArray();
            assertEquals(craft, rows.get(0));
            assertEquals("[\"minecraft:crafting_shaped\",\"minecraft:crafting_shapeless\"]",
                    craft.get("recipe_types").toString());
            JsonObject furnace = rows.get(1).getAsJsonObject();
            assertTrue(furnace.get("background_png").isJsonNull());
            assertEquals("minecraft:smelting", furnace.getAsJsonArray("recipe_types").get(0).getAsString());
        }
    }

    @Test public void reuseNonemptyIcons() throws IOException {
        Path root = temp.getRoot().toPath();
        Path old = root.resolve("old.png"), next = root.resolve("pending/icons/items/test.png");
        assertFalse(Publisher.reuse(old, next));
        Files.createFile(old);
        assertFalse(Publisher.reuse(old, next));
        Files.write(old, new byte[]{1, 2});
        assertTrue(Publisher.reuse(old, next));
        Files.delete(old);
        assertArrayEquals(new byte[]{1, 2}, Files.readAllBytes(next));
    }

    @Test public void refreshOnlyReplacesIconsAndManifest() throws IOException {
        Path dump = temp.newFolder("dump").toPath(), pending = temp.newFolder("pending").toPath();
        Files.createDirectories(dump.resolve("icons/items"));
        Files.createDirectories(pending.resolve("icons/items"));
        Files.createFile(dump.resolve("icons/items/old.png"));
        Files.createFile(pending.resolve("icons/items/new.png"));
        Files.createFile(dump.resolve("categories.json"));
        Publisher.json(dump, "manifest.json", 1);
        Publisher.json(pending, "manifest.json", 2);
        Publisher.commit(pending, true);
        assertTrue(Files.exists(dump.resolve("categories.json")));
        assertTrue(Files.exists(dump.resolve("icons/items/new.png")));
        assertFalse(Files.exists(dump.resolve("icons/items/old.png")));
        assertArrayEquals(new byte[]{'2'}, Files.readAllBytes(dump.resolve("manifest.json")));
        assertEquals(1, temp.getRoot().list().length);
    }

    @Test public void wildcardsAreNotExpanded() {
        JsonArray values = new JsonArray();
        values.add(Bridge.stack("minecraft:leaves", 32767, 1));
        JsonObject tag = roundTrip(Bridge.ore("treeLeaves", values));
        assertEquals("ore_dictionary", tag.get("registry").getAsString());
        assertEquals(1, tag.getAsJsonArray("entries").size());
        JsonObject value = tag.getAsJsonArray("entries").get(0).getAsJsonObject();
        assertEquals(32767, value.get("legacy_meta").getAsInt());
        assertTrue(value.get("meta_wildcard").getAsBoolean());
        assertFalse(Bridge.stack("minecraft:leaves", 0, 1).has("meta_wildcard"));
    }

    @Test public void furnace() {
        JsonObject input = Bridge.stack("minecraft:log", 3, 1);
        JsonObject output = Bridge.stack("minecraft:coal", 1, 1);
        JsonObject row = roundTrip(Bridge.furnace(input, output, 0.15f));
        assertEquals("synthetic", row.get("id_origin").getAsString());
        assertEquals(row.get("id"), Bridge.furnace(input, output, 0.15f).get("id"));
        JsonObject raw = row.getAsJsonObject("raw_json");
        assertEquals(input, raw.get("ingredient"));
        assertEquals(output, raw.get("result"));
        assertEquals(0.15f, raw.get("experience").getAsFloat(), 0.001f);
    }

    @Test public void translations() throws IOException {
        for (String locale : Arrays.asList("en_us", "ru_ru")) {
            Set<String> keys = new HashSet<>();
            String path = "/assets/modklin_bridge/lang/" + locale + ".lang";
            try (BufferedReader in = new BufferedReader(new InputStreamReader(
                    getClass().getResourceAsStream(path), StandardCharsets.UTF_8.newDecoder()))) {
                String line;
                while ((line = in.readLine()) != null) {
                    String[] pair = line.split("=", 2);
                    assertEquals(2, pair.length);
                    assertTrue(keys.add(pair[0]));
                    assertFalse(pair[1].trim().isEmpty());
                    int args = pair[0].matches("modklin[.](done|partial)") ? 1
                            : pair[0].matches("modklin[.](icons[.].*|categories)") ? 2 : 0;
                    assertEquals(args, pair[1].split("%s", -1).length - 1);
                    if ("modklin.usage".equals(pair[0])) assertTrue(pair[1].contains("/modklin dump icons"));
                }
            }
            assertEquals(new HashSet<>(Arrays.asList("modklin.start", "modklin.usage", "modklin.done",
                    "modklin.partial", "modklin.failed", "modklin.busy", "modklin.missing",
                    "modklin.icons.progress", "modklin.icons.done", "modklin.categories")), keys);
        }
    }

    @Test public void failedExportKeepsPreviousManifest() throws IOException {
        Path root = temp.getRoot().toPath();
        Publisher.publish(root, p -> Publisher.json(p, "manifest.json", 1));
        try {
            Publisher.publish(root, p -> { throw new IOException("test"); });
            fail();
        } catch (IOException expected) { assertEquals("test", expected.getMessage()); }
        Path manifest = root.resolve("dump/manifest.json");
        assertArrayEquals(new byte[]{'1'}, Files.readAllBytes(manifest));
        Publisher.publish(root, p -> Publisher.json(p, "manifest.json", 2));
        assertArrayEquals(new byte[]{'2'}, Files.readAllBytes(manifest));
    }

    @Test public void inPlaceReplacement() throws IOException {
        Path dump = temp.newFolder("dump").toPath(), pending = temp.newFolder("pending").toPath();
        Publisher.json(dump, "manifest.json", 1);
        Publisher.json(pending, "manifest.json", 2);
        Publisher.json(pending, "tags.json", new JsonArray());
        Publisher.replaceFiles(pending, dump, dump.resolveSibling("previous"));
        assertArrayEquals(new byte[]{'2'}, Files.readAllBytes(dump.resolve("manifest.json")));
        assertTrue(Files.exists(dump.resolve("tags.json")));
    }

    private JsonObject position(String kind, String role, int x) {
        return Bridge.obj("kind", kind, "role", role, "index", 0,
                "x", x, "y", 2, "width", 18, "height", 18);
    }

    @Test public void machineRecipes() throws IOException {
        JsonObject manifest = Bridge.manifest("test", "14", false, Collections.emptyMap());
        MachineRecipes machines = new MachineRecipes(manifest);
        JsonArray choices = new JsonArray(), fluid = new JsonArray(), result = new JsonArray();
        choices.add(Bridge.stack("demo:ore", 32767, 2));
        choices.add(Bridge.stack("other:ore", 3, 2));
        machines.registerOre("oreCopper", choices);
        fluid.add(Bridge.obj("id", "water", "amount", 500, "count", 500));
        result.add(Bridge.stack("demo:dust", 4, 3));
        Path file = temp.newFile().toPath();
        String uid = "demo.washer";
        MachineRecipes.Reader valid = recipe -> {
            recipe.add(position("item", "input", 1), choices);
            recipe.add(position("fluid", "input", 24), fluid);
            recipe.add(position("item", "output", 72), result);
        };
        try (BufferedWriter out = Files.newBufferedWriter(file)) {
            machines.write(out, uid, 0, recipe -> { throw new IllegalStateException("broken wrapper"); });
            machines.write(out, uid, 1, recipe -> recipe.add(position("item", "input", 0), choices));
            machines.write(out, uid, 2, valid);
            machines.registerOre("oreAlias", choices);
            machines.write(out, uid, 3, valid);
        }
        List<String> lines = Files.readAllLines(file);
        assertEquals(4, lines.size());
        assertTrue(lines.get(0).contains("broken wrapper"));
        assertTrue(lines.get(1).contains("Missing JEI input or output"));
        assertEquals("partial", manifest.getAsJsonObject("capabilities").getAsJsonObject("recipes")
                .get("status").getAsString());
        JsonObject row = new JsonParser().parse(lines.get(2)).getAsJsonObject();
        assertEquals(uid, row.get("category_id").getAsString());
        JsonObject raw = row.getAsJsonObject("raw_json");
        assertEquals("jei:demo.washer", raw.get("type").getAsString());
        assertEquals(Bridge.category(uid, "Washer", 100, 54).getAsJsonArray("recipe_types").get(0), raw.get("type"));
        JsonObject input = raw.getAsJsonArray("ingredients").get(0).getAsJsonObject();
        assertEquals("oreCopper", input.get("ore").getAsString());
        assertEquals("ore_dictionary", input.get("tag_system").getAsString());
        assertEquals(choices, input.get("entries"));
        JsonArray slots = row.getAsJsonArray("slots");
        assertEquals("demo:ore:*", slots.get(0).getAsJsonObject().getAsJsonArray("entries").get(0).getAsString());
        assertEquals("fluid", slots.get(1).getAsJsonObject().get("kind").getAsString());
        assertEquals(500, slots.get(1).getAsJsonObject().get("count").getAsInt());
        assertEquals("demo:dust:4", slots.get(2).getAsJsonObject().getAsJsonArray("entries").get(0).getAsString());
        assertFalse(lines.get(3).contains("ore_dictionary"));
    }
}
