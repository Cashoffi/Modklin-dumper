package dev.modklin.bridge;

import com.google.gson.*;
import java.util.*;

import static dev.modklin.bridge.Bridge.obj;

final class RecipeOutputs {
    private static JsonElement field(JsonObject o, String... names) {
        for (String name : names) if (o.has(name) && !o.get(name).isJsonNull()) return o.get(name);
        return null;
    }

    private static final java.util.regex.Pattern PERCENT =
            java.util.regex.Pattern.compile("(?<![+\\-\\u2212\\d.,])(\\d+(?:[.,]\\d+)?)\\s*%");

    static void tooltip(JsonObject slot, String line) {
        var match = PERCENT.matcher(line);
        if (!slot.has("chance") && match.find())
            slot.addProperty("chance",Double.parseDouble(match.group(1).replace(',','.'))/100.0);
    }

    private static boolean deterministic(String type) {
        return switch (type) {
            case "minecraft:crafting", "minecraft:smithing", "minecraft:smelting", "minecraft:blasting",
                 "minecraft:smoking", "minecraft:campfire_cooking", "minecraft:stonecutting" -> true;
            default -> type.startsWith("minecraft:crafting_") || type.startsWith("minecraft:smithing_");
        };
    }

    static double chance(JsonObject result, JsonObject recipe, int index, JsonObject slot) {
        JsonElement value = field(result,"chance","probability");
        if (value == null && new JsonPrimitive("create:sequenced_assembly").equals(recipe.get("type")))
            value = field(result,"weight");
        if (value == null) value = index == 0 ? field(recipe,"chance","probability")
                : field(recipe,"secondaryChance","secondary_chance","additional_chance");
        if (value == null && slot != null) value = slot.get("chance");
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
        return read(raw,slots,false,false);
    }

    // The desktop importer also reads slot.chance when viewer order differs from pack order.
    static JsonArray read(JsonObject raw, JsonArray slots, boolean syncSlots, boolean droplets) {
        List<JsonElement> results = new ArrayList<>();
        collect(results,field(raw,"main_output","mainOutput","results","result","outputs","output"));
        collect(results,field(raw,"fluid_results","fluid_output","fluidOutput","output_fluid","outputFluid"));
        int secondaryStart = results.size();
        collect(results,field(raw,"secondary_output","secondaryOutput"));
        boolean namedSecondary = results.size() > secondaryStart;
        boolean guaranteed = raw.has("type") && deterministic(raw.get("type").getAsString());
        List<JsonObject> remaining = new ArrayList<>();
        for (JsonElement e : slots) {
            JsonObject slot = e.getAsJsonObject();
            // JEI tooltips may include equipment attributes such as +10% knockback resistance.
            if (guaranteed && "output".equals(slot.get("role").getAsString())) slot.remove("chance");
            if ("output".equals(slot.get("role").getAsString()) && (slot.getAsJsonArray("entries").size()>0
                    || slot.has("tag") || "energy".equals(slot.get("kind").getAsString())))
                remaining.add(slot);
        }

        JsonArray outputs = new JsonArray();
        // Pack order determines primary/secondary chances. Viewer slots can be
        // reordered, absent or contain extra outputs, so consume matches by id.
        for (int i = 0; i < results.size(); i++) {
            JsonElement element = results.get(i);
            // Named secondary outputs keep their role even when the main output is absent.
            int chanceIndex = namedSecondary ? (i >= secondaryStart ? 1 : 0) : i;
            JsonObject result = element.isJsonObject() ? element.getAsJsonObject() : new JsonObject();
            if (result.has("kind") && !result.get("kind").isJsonPrimitive()) continue;
            if (result.has("type") && result.has("amount") && !result.has("kind") && !result.has("item") && !result.has("fluid")
                    && !result.has("chemical") && !result.has("gas") && !result.has("energy")) continue;
            if (new JsonPrimitive("energy").equals(result.get("kind")) || result.has("energy")) {
                for (var it = remaining.iterator(); it.hasNext();) {
                    var slot = it.next();
                    if (!"energy".equals(slot.get("kind").getAsString())) continue;
                    outputs.add(obj("kind","energy","entries",new JsonArray(),"count",slot.get("count"),
                            "chance",chance(result,raw,chanceIndex,slot)));
                    it.remove();
                    break;
                }
                continue;
            }
            JsonElement key = element.isJsonPrimitive() ? element : field(result,"item","fluid","chemical","gas","id");
            String kind = result.has("fluid") || FluidAmounts.isFluid(result) ? "fluid" : "item";
            if (key == null || !key.isJsonPrimitive()) continue;
            if (result.has("kind")) {
                kind = result.get("kind").getAsString();
                if (!Set.of("item","fluid","chemical").contains(kind)) continue;
            }
            if (result.has("chemical") || result.has("gas")) kind = "chemical";
            String id = key.getAsString();
            if (id.startsWith("#")) continue;
            if (kind.equals("fluid") && !result.has("fluid") && !result.has("kind"))
                for (var slot : remaining)
                    if ("chemical".equals(slot.get("kind").getAsString())
                            && new JsonPrimitive(id).equals(slot.get("id"))) kind = "chemical";
            if (!id.contains(":")) id = "minecraft:"+id;
            JsonObject match = null;
            for (JsonObject slot : remaining) {
                if (kind.equals(slot.get("kind").getAsString())
                        && slot.getAsJsonArray("entries").contains(new JsonPrimitive(id))) {
                    if (match == null) match = slot;
                    if (!result.has("components")) break;
                    if (slot.has("variants") && java.util.stream.StreamSupport.stream(slot.getAsJsonArray("variants").spliterator(),false)
                            .anyMatch(v -> result.get("components").equals(v.getAsJsonObject().get("components")))) {
                        match = slot;
                        break;
                    }
                }
            }
            if (match != null) remaining.remove(match);
            JsonElement count = field(result,"count","amount");
            if (droplets && "fluid".equals(kind) && FluidAmounts.isFluid(result))
                count = new JsonPrimitive(FluidAmounts.millibuckets(result.get("amount").getAsLong()));
            // Unknown pack formats may use a different fluid unit. Adapters already report mB.
            if (match != null && (count == null || ("fluid".equals(kind) && !droplets
                    && raw.has("type") && !raw.get("type").getAsString().startsWith("create:")))) count = match.get("count");
            // A secondary percentage in a shared tooltip does not apply to the main product.
            boolean main = namedSecondary && i < secondaryStart
                    && field(raw,"secondaryChance","secondary_chance","additional_chance") != null;
            double resolved = chance(result,raw,chanceIndex,main ? null : match);
            if (match != null && (namedSecondary || (syncSlots && (resolved != 1.0 || match.has("chance")))))
                match.addProperty("chance",resolved);
            var product = obj("kind",kind,"id",id,"entries",Collections.singletonList(id),
                    "count",count == null ? 1 : count,"chance",resolved);
            if (result.has("components")) {
                var variants = new JsonArray();
                variants.add(obj("id",id,"count",product.get("count"),"components",result.get("components")));
                product.add("variants",variants);
                if (match != null && !match.has("variants")) match.add("variants",variants);
            } else if (match != null && match.has("variants")) product.add("variants",match.get("variants"));
            outputs.add(product);
        }
        for (JsonObject slot : remaining) {
            JsonArray entries = slot.getAsJsonArray("entries");
            int index = outputs.size();
            JsonElement element = index < results.size() ? results.get(index) : null;
            JsonObject result = element != null && element.isJsonObject() ? element.getAsJsonObject() : new JsonObject();
            // No unmatched viewer slot can inherit a named product's chance.
            double resolved = namedSecondary ? chance(new JsonObject(),new JsonObject(),0,slot)
                    : chance(result,raw,index,slot);
            if (syncSlots && (resolved != 1.0 || slot.has("chance"))) slot.addProperty("chance",resolved);
            var output = obj("kind",slot.get("kind"),"entries",entries,"count",slot.get("count"),"chance",resolved);
            if (slot.has("variants")) output.add("variants",slot.get("variants"));
            if (slot.has("tag")) output.add("tag",slot.get("tag"));
            else if (entries.size()>0) output.add("id",entries.get(0));
            outputs.add(output);
        }
        for (JsonElement element : outputs) {
            JsonObject output = element.getAsJsonObject();
            if (Set.of("fluid","chemical","energy").contains(output.get("kind").getAsString())) output.add("amount",output.get("count"));
        }
        return outputs;
    }
}
