package dev.modklin.bridge;

import com.google.gson.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static dev.modklin.bridge.Bridge.obj;

final class MachineRecipes {
    private final Map<Set<String>, String> ores = new HashMap<>();
    private final JsonObject capability;

    MachineRecipes(JsonObject manifest) {
        capability = manifest.getAsJsonObject("capabilities").getAsJsonObject("recipes");
    }

    // JEI normally gives us expanded alternatives, without the original OreIngredient.
    void registerOre(String name, JsonArray entries) {
        Set<String> key = itemSet(entries);
        if (key.size() > 1) ores.merge(key, name, (a, b) -> "");
    }

    private static String label(JsonObject stack) {
        String id = stack.get("id").getAsString();
        if (!stack.has("legacy_meta")) return id;
        int meta = stack.get("legacy_meta").getAsInt();
        return id + ":" + (meta == 32767 ? "*" : meta);
    }

    private static Set<String> itemSet(JsonArray entries) {
        Set<String> key = new HashSet<>();
        for (JsonElement element : entries) {
            JsonObject stack = element.getAsJsonObject();
            if (stack.has("nbt")) return Collections.emptySet();
            key.add(label(stack));
        }
        return key;
    }

    static String type(String category) {
        return category.contains(":") ? category : "jei:" + category;
    }

    void partial(String reason) {
        capability.addProperty("status", "partial");
        if (!capability.has("reason")) capability.addProperty("reason", reason);
    }

    final class Recipe {
        final JsonArray inputs = new JsonArray(), outputs = new JsonArray(), slots = new JsonArray();

        void add(JsonObject position, JsonArray choices) {
            if (choices.size() == 0) return; // Unused cell in a fixed layout.
            boolean input = "input".equals(position.get("role").getAsString());
            String kind = position.get("kind").getAsString();
            JsonArray labels = new JsonArray();
            int count = choices.get(0).getAsJsonObject().get("count").getAsInt();
            for (JsonElement element : choices) {
                JsonObject stack = element.getAsJsonObject();
                if (count <= 0 || count != stack.get("count").getAsInt())
                    throw new IllegalArgumentException("Invalid or inconsistent slot amounts");
                labels.add(label(stack));
            }
            JsonObject raw = obj("kind", kind, "entries", choices, "count", count);
            if (input && "item".equals(kind) && choices.size() > 1) {
                String ore = ores.get(itemSet(choices));
                if (ore != null && !ore.isEmpty()) {
                    raw.addProperty("ore", ore);
                    raw.addProperty("tag_system", "ore_dictionary");
                }
            }
            (input ? inputs : outputs).add(raw);
            JsonObject slot = obj("entries", labels, "count", count);
            position.entrySet().forEach(e -> slot.add(e.getKey(), e.getValue()));
            slots.add(slot);
        }

        JsonObject row(String category, String id) {
            if (inputs.size() == 0 || outputs.size() == 0)
                throw new IllegalArgumentException("Missing JEI input or output");
            String type = type(category);
            return obj("id", id, "source", "jei", "id_origin", "synthetic", "category_id", category,
                    "recipe_type", type, "slots", slots, "raw_json",
                    obj("type", type, "ingredients", inputs, "results", outputs));
        }
    }

    interface Reader {
        void read(Recipe recipe) throws Exception;
    }

    void write(BufferedWriter out, String category, int index, Reader reader) throws IOException {
        String key = UUID.nameUUIDFromBytes(category.getBytes(StandardCharsets.UTF_8)).toString();
        String id = "modklin_bridge:jei/" + key + "/" + index;
        String line;
        try {
            Recipe recipe = new Recipe();
            reader.read(recipe);
            line = Bridge.JSON.toJson(recipe.row(category, id));
        } catch (Exception | LinkageError e) {
            partial("Some JEI recipes could not be represented. See individual records.");
            line = obj("id", id, "category_id", category, "source", "jei", "id_origin", "synthetic",
                    "status", "error", "encoding_error", e.toString()).toString();
        }
        out.write(line);
        out.newLine();
    }
}
