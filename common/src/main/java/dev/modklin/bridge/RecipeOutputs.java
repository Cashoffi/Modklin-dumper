package dev.modklin.bridge;

import com.google.gson.*;
import java.util.*;

import static dev.modklin.bridge.Bridge.obj;

final class RecipeOutputs {
    private static JsonElement field(JsonObject o, String... names) {
        for (String name : names) if (o.has(name) && !o.get(name).isJsonNull()) return o.get(name);
        return null;
    }

    private static double chance(JsonObject result, JsonObject recipe, int index) {
        JsonElement value = field(result,"chance","probability");
        if (value == null) value = index == 0 ? field(recipe,"chance","probability")
                : field(recipe,"secondaryChance","secondary_chance","additional_chance");
        if (value == null || !value.isJsonPrimitive()) return 1.0;
        String text = value.getAsString().trim();
        boolean percent = text.endsWith("%");
        double number = Double.parseDouble(percent ? text.substring(0,text.length()-1) : text);
        // Thermal uses multipliers even above one. Only convert explicit percentages.
        return percent ? number / 100.0 : number;
    }

    private static void collect(List<JsonElement> results, JsonElement value) {
        if (value == null || value.isJsonNull()) return;
        if (value.isJsonArray()) {
            for (JsonElement element : value.getAsJsonArray()) collect(results,element);
        } else results.add(value);
    }

    static JsonArray read(JsonObject raw, JsonArray slots) {
        List<JsonElement> results = new ArrayList<>();
        collect(results,field(raw,"results","result"));
        collect(results,field(raw,"secondary_output"));
        List<JsonObject> remaining = new ArrayList<>();
        for (JsonElement e : slots) {
            JsonObject slot = e.getAsJsonObject();
            if ("output".equals(slot.get("role").getAsString()) && slot.getAsJsonArray("entries").size()>0)
                remaining.add(slot);
        }

        JsonArray outputs = new JsonArray();
        // Pack order determines primary/secondary chances. Viewer slots can be
        // reordered, absent or contain extra outputs, so consume matches by id.
        for (JsonElement element : results) {
            JsonObject result = element.isJsonObject() ? element.getAsJsonObject() : new JsonObject();
            JsonElement key = element.isJsonPrimitive() ? element : field(result,"item","fluid","id");
            String kind = result.has("fluid") ? "fluid" : "item";
            if (key == null || !key.isJsonPrimitive()) continue;
            String id = key.getAsString();
            if (!id.contains(":")) id = "minecraft:"+id;
            JsonObject match = null;
            for (JsonObject slot : remaining) {
                if (kind.equals(slot.get("kind").getAsString())
                        && slot.getAsJsonArray("entries").contains(new JsonPrimitive(id))) {
                    match = slot;
                    break;
                }
            }
            if (match != null) remaining.remove(match);
            JsonElement count = field(result,"count","amount");
            if (count == null && match != null) count = match.get("count");
            outputs.add(obj("kind",kind,"id",id,"entries",Collections.singletonList(id),
                    "count",count == null ? 1 : count,"chance",chance(result,raw,outputs.size())));
        }
        for (JsonObject slot : remaining) {
            JsonArray entries = slot.getAsJsonArray("entries");
            int index = outputs.size();
            JsonElement element = index < results.size() ? results.get(index) : null;
            JsonObject result = element != null && element.isJsonObject() ? element.getAsJsonObject() : slot;
            outputs.add(obj("kind",slot.get("kind"),"id",entries.get(0),"entries",entries,
                    "count",slot.get("count"),"chance",chance(result,raw,index)));
        }
        return outputs;
    }
}
