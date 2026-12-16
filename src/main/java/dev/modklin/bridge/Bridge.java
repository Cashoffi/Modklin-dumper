package dev.modklin.bridge;

import com.google.gson.*;
import java.util.*;

final class Bridge {
    static final Gson JSON = new GsonBuilder().serializeNulls().disableHtmlEscaping().create();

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
        caps.add("icons", icons(false));
        caps.add("categories", obj("status", "unavailable"));
        return obj("bridge_schema_version", 1, "dump_id", id, "mc_version", "1.12.2",
                "loader", obj("id", "forge", "version", forge),
                "side", integrated ? "integrated_server" : "client", "tag_system", "ore_dictionary",
                "mods", mods, "capabilities", caps);
    }

    private static final String ITEM = "icons/items/<namespace>/<path>.png";
    private static final String META = "icons/items/<namespace>/<path>__meta_<meta>.png";
    private static final String FLUID = "icons/fluids/<namespace>/<path>.png";

    static JsonObject icons(boolean complete) {
        return obj("status", complete ? "complete" : "partial", "size", 64,
                "item_pattern", ITEM, "item_meta_pattern", META, "fluid_pattern", FLUID);
    }

    static String iconPath(String id, int meta, boolean fluid) {
        String[] parts = id.split(":", 2);
        String namespace = parts.length == 2 ? parts[0] : "minecraft";
        String path = parts[parts.length - 1];
        if (!namespace.matches("[a-zA-Z0-9_.-]+") || !path.matches("[a-zA-Z0-9_./-]+")
                || meta < 0) throw new IllegalArgumentException(id);
        for (String segment : (namespace + "/" + path).split("/", -1)) {
            if (segment.isEmpty() || segment.endsWith(".")) throw new IllegalArgumentException(id);
        }
        return (fluid ? FLUID : meta > 0 ? META : ITEM).replace("<namespace>", namespace)
                .replace("<path>", path).replace("<meta>", Integer.toString(meta));
    }

    static JsonObject category(String id, String title, int width, int height) {
        JsonArray types = new JsonArray();
        if ("minecraft.crafting".equals(id)) {
            types.add("minecraft:crafting_shaped");
            types.add("minecraft:crafting_shapeless");
        } else if ("minecraft.smelting".equals(id)) types.add("minecraft:smelting");
        else types.add(MachineRecipes.type(id));
        return obj("id", id, "title", title, "width", width, "height", height,
                "recipe_types", types, "icon_item", null, "workstations", new JsonArray(),
                "slots", new JsonArray(), "background_png", null);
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
