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
        assertEquals("unavailable", caps.getAsJsonObject("icons").get("status").getAsString());
        for (String file : Arrays.asList("registries.json", "tags.json", "recipes.ndjson",
                "loot_tables.ndjson", "names.json", "creative_tabs.json")) {
            JsonObject c = caps.getAsJsonObject(file.split("[.]")[0]);
            assertEquals(file, c.get("file").getAsString());
            assertEquals("complete", c.get("status").getAsString());
        }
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
                    assertEquals(pair[0].matches("modklin[.](done|partial)"), pair[1].contains("%s"));
                }
            }
            assertEquals(new HashSet<>(Arrays.asList("modklin.start", "modklin.usage", "modklin.done",
                    "modklin.partial", "modklin.failed")), keys);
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
}
