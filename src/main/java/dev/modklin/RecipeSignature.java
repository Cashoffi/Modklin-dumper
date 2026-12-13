package dev.modklin;

import com.google.gson.*;
import java.util.*;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.crafting.Recipe;

import dev.modklin.Source.*;

// A multiset preserves repeated ingredients while ignoring viewer-specific slot order.
record RecipeSignature(String type, Map<Part, Integer> parts) {
    record Part(String role, Set<Variant> choices, float chance) {}

    static RecipeSignature from(String type, List<Slot> slots) {
        var parts = new HashMap<Part, Integer>();
        boolean input = false, output = false;
        for (var slot : slots) {
            if (slot.role().equals("catalyst")) continue;
            if (slot.kind().equals("other") || slot.variants().isEmpty()
                || slot.variants().stream().anyMatch(v -> v.components_error() != null)) return null;
            input |= slot.role().equals("input");
            output |= slot.role().equals("output");
            parts.merge(new Part(slot.role(), Set.copyOf(slot.variants()), (float) slot.chance()), 1, Integer::sum);
        }
        return input && output ? new RecipeSignature(type, Map.copyOf(parts)) : null;
    }

    static RecipeSignature vanilla(String type, Recipe<?> recipe, RegistryAccess access) {
        var result = recipe.getResultItem(access);
        if (result.isEmpty()) return null;
        var slots = new ArrayList<Slot>();
        add(slots, "output", List.of(Variant.item(result)), 1);
        for (var ingredient : recipe.getIngredients()) {
            if (ingredient.isEmpty()) continue;
            add(slots, "input", Arrays.stream(ingredient.getItems()).filter(s -> !s.isEmpty())
                .map(Variant::item).toList(), 1);
        }
        return from(type, slots);
    }

    static RecipeSignature json(String type, JsonObject recipe, RegistryAccess access) {
        var slots = new ArrayList<Slot>();
        for (String key : List.of("ingredient", "ingredients", "input", "inputs", "fluid_ingredients",
                                  "result", "results", "output", "outputs", "fluid_results")) {
            if (!recipe.has(key)) continue;
            String role = key.contains("result") || key.startsWith("output") ? "output" : "input";
            var value = recipe.get(key);
            var entries = key.endsWith("s") && value.isJsonArray() ? value.getAsJsonArray().asList() : List.of(value);
            for (var entry : entries) {
                var values = new ArrayList<Variant>();
                decode(entry, key.startsWith("fluid"), 1, access, values);
                double chance = entry.isJsonObject() && entry.getAsJsonObject().has("chance")
                    ? entry.getAsJsonObject().get("chance").getAsDouble() : 1;
                add(slots, role, values, chance);
            }
        }
        return from(type, slots);
    }

    private static void add(List<Slot> slots, String role, List<Variant> values, double chance) {
        if (values.isEmpty()) throw new IllegalArgumentException("Empty ingredient");
        slots.add(Slot.create(0, 0, 0, 0, role, values, null, values.getFirst().count(), chance));
    }

    private static void decode(JsonElement value, boolean fluid, long count, RegistryAccess access, List<Variant> out) {
        if (value.isJsonArray()) {
            for (var option : value.getAsJsonArray()) decode(option, fluid, count, access, out);
            return;
        }
        JsonElement components = null;
        String id;
        if (value.isJsonObject()) {
            var obj = value.getAsJsonObject();
            fluid |= obj.has("fluid") || obj.has("fluid_tag") || (obj.has("amount") && !obj.has("item"));
            if (obj.has("amount")) count = obj.get("amount").getAsLong();
            else if (obj.has("count")) count = obj.get("count").getAsLong();
            if (obj.has("ingredient")) {
                decode(obj.get("ingredient"), fluid, count, access, out);
                return;
            }
            components = obj.get("components");
            if (obj.has("tag")) id = "#" + obj.get("tag").getAsString();
            else if (obj.has("fluid_tag")) id = "#" + obj.get("fluid_tag").getAsString();
            else id = obj.get(obj.has("fluid") ? "fluid" : obj.has("item") ? "item" : "id").getAsString();
        } else id = value.getAsString();
        String kind = fluid ? "fluid" : null;
        if (id.startsWith("#")) {
            var tag = ResourceLocation.parse(id.substring(1));
            if (fluid) {
                for (var h : access.registryOrThrow(Registries.FLUID).getTag(TagKey.create(Registries.FLUID, tag)).orElseThrow())
                    out.add(new Variant(h.unwrapKey().orElseThrow().location().toString(), count, components, null, kind));
            } else {
                for (var h : access.registryOrThrow(Registries.ITEM).getTag(TagKey.create(Registries.ITEM, tag)).orElseThrow())
                    out.add(new Variant(h.unwrapKey().orElseThrow().location().toString(), count, components, null, kind));
            }
        } else out.add(new Variant(ResourceLocation.parse(id).toString(), count, components, null, kind));
    }
}
