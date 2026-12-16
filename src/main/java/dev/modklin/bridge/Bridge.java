package dev.modklin.bridge;

import com.google.gson.*;
import java.util.*;

final class Bridge {
    static final Gson JSON = new GsonBuilder().disableHtmlEscaping().create();

    static JsonObject obj(Object... fields) {
        JsonObject result = new JsonObject();
        for (int i = 0; i < fields.length; i += 2) {
            Object value = fields[i + 1];
            result.add((String) fields[i], value instanceof JsonElement
                    ? (JsonElement) value : JSON.toJsonTree(value));
        }
        return result;
    }

    static JsonObject manifest(String id, String forge, boolean integrated, Map<String, String> versions) {
        JsonArray mods = new JsonArray();
        new TreeMap<>(versions).forEach((key, version) -> mods.add(obj("id", key, "version", version)));
        JsonObject caps = new JsonObject();
        for (String section : Arrays.asList("registries", "tags", "creative_tabs", "names", "recipes", "loot_tables")) {
            boolean lines = section.equals("recipes") || section.equals("loot_tables");
            caps.add(section, obj("status", "complete", "file", section + (lines ? ".ndjson" : ".json")));
        }
        caps.add("icons", obj("status", "unavailable", "reason", "Icon rendering is not implemented in 0.1.0"));
        return obj("bridge_schema_version", 1, "dump_id", id, "mc_version", "1.12.2",
                "loader", obj("id", "forge", "version", forge),
                "side", integrated ? "integrated_server" : "client", "tag_system", "ore_dictionary",
                "mods", mods, "capabilities", caps);
    }

    static JsonObject stack(String id, int meta, int count) {
        JsonObject item = obj("id", id, "legacy_meta", meta, "count", count);
        if (meta == 32767) item.addProperty("meta_wildcard", true);
        return item;
    }

    static JsonObject ore(String name, JsonArray entries) {
        return obj("registry", "ore_dictionary", "name", name, "entries", entries);
    }

    static JsonObject furnace(JsonObject input, JsonObject result, float xp) {
        String key = UUID.nameUUIDFromBytes(JSON.toJson(input).getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
        return obj("id", "modklin_bridge:smelting/" + key, "id_origin", "synthetic",
                "source", "furnace", "recipe_type", "minecraft:smelting",
                "raw_json", obj("type", "minecraft:smelting", "ingredient", input,
                        "result", result, "experience", xp));
    }
}
