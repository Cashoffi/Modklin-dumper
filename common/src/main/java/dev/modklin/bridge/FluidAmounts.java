package dev.modklin.bridge;

import com.google.gson.*;
import java.util.*;

final class FluidAmounts {
    static int millibuckets(long droplets) {
        return (int)Math.max(1,Math.min(Integer.MAX_VALUE,Math.round(droplets / 81.0)));
    }

    // These Create 0.5.1-i categories also generate JEI-only recipes with no
    // pack JSON. Undo withImprovedVisibility before rounding to whole mB.
    static int jeiFabric(long droplets, String category, String createVersion) {
        if (createVersion != null && createVersion.startsWith("0.5.1-i") && droplets > 250
                && switch (category) {
                    case "create:automatic_brewing", "create:spout_filling", "create:draining",
                         "create:mixing", "create:compacting", "create:packing" -> true;
                    default -> false;
                }) {
            droplets = Math.round((droplets - 250) / 0.75);
        }
        return millibuckets(droplets);
    }

    static boolean isFluid(JsonObject spec) {
        return (spec.has("fluid") || spec.has("fluidTag"))
                && spec.get("amount") instanceof JsonPrimitive amount && amount.isNumber();
    }

    // Create scales the stacks passed to JEI for visibility. Match the actual
    // recipe by role and fluid ID before assigning expanded fluid tags.
    static void apply(JsonObject raw, JsonArray slots, boolean droplets) {
        for (String role : List.of("input","output")) {
            List<JsonObject> remaining = new ArrayList<>();
            for (JsonElement element : slots) {
                JsonObject slot = element.getAsJsonObject();
                if (role.equals(slot.get("role").getAsString()) && "fluid".equals(slot.get("kind").getAsString()))
                    remaining.add(slot);
            }
            if (remaining.isEmpty()) continue;
            List<JsonObject> specs = new ArrayList<>();
            collect(raw,role.equals("input") ? "ingredients" : "results",specs);
            specs.sort(Comparator.comparing(s -> s.has("fluidTag")));
            for (JsonObject spec : specs) {
                for (Iterator<JsonObject> it = remaining.iterator(); it.hasNext();) {
                    JsonObject slot = it.next();
                    if (spec.has("fluid") && !slot.getAsJsonArray("entries").contains(spec.get("fluid"))) continue;
                    long amount = spec.get("amount").getAsLong();
                    slot.addProperty("count",droplets ? millibuckets(amount) : amount);
                    it.remove();
                    break;
                }
            }
        }
    }

    private static void collect(JsonObject raw, String key, List<JsonObject> specs) {
        if (raw.get(key) instanceof JsonArray values)
            for (JsonElement e : values)
                if (e instanceof JsonObject spec && isFluid(spec)) specs.add(spec);
        if (raw.get("sequence") instanceof JsonArray steps)
            for (JsonElement step : steps)
                if (step instanceof JsonObject recipe) collect(recipe,key,specs);
    }
}
