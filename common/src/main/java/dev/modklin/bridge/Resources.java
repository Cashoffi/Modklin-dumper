package dev.modklin.bridge;

import com.google.gson.*;
import java.util.*;

// Vanilla Recipe.getIngredients() only exposes items. Fill missing machine slots
// both before export and after a viewer replaces the vanilla layout.
final class Resources {
    private static final Set<String> INPUTS = Set.of("input","inputs","ingredient","ingredients","fluid_ingredients",
            "fluid_input","fluidInput","chemical_input","chemicalInput","left_input","right_input",
            "leftInput","rightInput","energy","energy_input","energyInput","energy_required","energyRequired");
    private static final Set<String> OUTPUTS = Set.of("output","outputs","result","results","fluid_results",
            "fluid_output","fluidOutput","chemical_output","chemicalOutput","left_output","right_output",
            "leftOutput","rightOutput","secondary_output","energy_output","energyOutput");

    static void append(Bridge bridge, JsonObject raw, JsonArray slots, boolean droplets) {
        List<JsonObject> available = new ArrayList<>();
        for (var slot : slots) available.add(slot.getAsJsonObject());
        for (var field : raw.entrySet()) {
            String name = field.getKey();
            boolean input = INPUTS.contains(name);
            if (!input && !OUTPUTS.contains(name)) continue;
            JsonElement value = field.getValue();
            if (value.isJsonNull()) continue;
            Iterable<JsonElement> specs = value instanceof JsonArray array ? array : List.of(value);
            for (var spec : specs) {
                try {
                    add(bridge,slots,available,input,name,spec,droplets);
                } catch (RuntimeException e) {
                    bridge.warn(raw.get("type")+" invalid "+name+": "+e.getMessage());
                }
            }
        }
    }

    private static String text(JsonObject spec, String... keys) {
        for (String key : keys)
            if (spec.get(key) instanceof JsonPrimitive p && p.isString()) return p.getAsString();
        return null;
    }

    private static void add(Bridge bridge, JsonArray slots, List<JsonObject> available, boolean input,
                            String name, JsonElement value, boolean droplets) {
        JsonObject spec = value instanceof JsonObject o ? o : new JsonObject();
        String kind = text(spec,"kind");
        if ("item".equals(kind) || "tag".equals(kind) || spec.has("item")) return;
        String id = text(spec,"chemical","gas","fluid","id");
        String tag = text(spec,"chemical_tag","chemicalTag","fluid_tag","fluidTag","tag");
        if (kind == null && spec.has("type") && !spec.has("fluid") && !spec.has("chemical")
                && !spec.has("gas") && !spec.has("energy") && !name.startsWith("fluid")
                && !name.startsWith("chemical") && !name.startsWith("energy") && tag == null) {
            bridge.warn("Unsupported ingredient "+spec.get("type"));
            return;
        }
        if (kind == null) {
            if (name.startsWith("energy") || spec.has("energy")) kind = "energy";
            else if (name.startsWith("fluid") || spec.has("fluid") || spec.has("fluid_tag") || spec.has("fluidTag"))
                kind = "fluid";
            else if (name.startsWith("chemical") || spec.has("chemical") || spec.has("gas")
                    || spec.has("chemical_tag") || spec.has("chemicalTag") || (spec.has("amount") && bridge.chemicalIds.contains(id))) kind = "chemical";
            else if (FluidAmounts.isFluid(spec)) kind = "fluid";
            else return;
        }
        if (!Set.of("chemical","fluid","energy").contains(kind)) {
            bridge.warn("Unsupported ingredient kind "+kind);
            return;
        }
        boolean energy = kind.equals("energy");
        JsonElement amount = spec.has("energy") ? spec.get("energy") : spec.get("amount");
        if (energy && value.isJsonPrimitive()) amount = value;
        if (energy && spec.has("unit") && !Set.of("FE","RF").contains(text(spec,"unit"))) {
            bridge.warn("Unsupported energy unit "+spec.get("unit"));
            return;
        }
        if (id != null && id.startsWith("#")) { tag = id.substring(1); id = null; }
        if (tag != null && tag.startsWith("#")) tag = tag.substring(1);
        if (!energy && id == null && tag == null) {
            bridge.warn("Unsupported "+kind+" ingredient in "+name);
            return;
        }
        if (id != null && !id.contains(":")) id = "minecraft:"+id;
        if (energy && (amount == null || !amount.isJsonPrimitive())) {
            bridge.warn("Missing energy amount in "+name);
            return;
        }
        long count = amount == null ? 1 : amount.getAsLong();
        if (droplets && kind.equals("fluid")) count = FluidAmounts.millibuckets(count);
        JsonObject row = null;
        for (var it = available.iterator(); it.hasNext();) {
            var candidate = it.next();
            if (!kind.equals(candidate.get("kind").getAsString())
                    || !(input ? "input" : "output").equals(candidate.get("role").getAsString())) continue;
            if (id != null && !candidate.getAsJsonArray("entries").contains(new JsonPrimitive(id))) continue;
            if (tag != null && candidate.has("tag") && !tag.equals(candidate.get("tag").getAsString())) continue;
            row = candidate;
            it.remove();
            break;
        }
        if (row == null) {
            row = Bridge.slot(kind,input,slots.size(),input ? 0 : 90,54+18*slots.size(),18,18,
                    id == null ? List.of() : List.of(id),count);
            slots.add(row);
        }
        if (tag != null) {
            row.remove("id");
            row.addProperty("tag",tag);
        }
        if (!input && spec.has("chance") && !row.has("chance"))
            row.addProperty("chance",RecipeOutputs.chance(spec,new JsonObject(),0,null));
    }
}
