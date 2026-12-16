package dev.modklin.bridge;

import com.google.gson.*;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.*;
import net.minecraft.util.ResourceLocation;
import net.minecraftforge.common.crafting.IShapedRecipe;
import net.minecraftforge.fml.common.registry.ForgeRegistries;
import net.minecraftforge.oredict.*;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import static dev.modklin.bridge.Bridge.obj;
import static dev.modklin.bridge.Snapshot.stack;

final class Recipes {
    final Map<List<ItemStack>, String> oreNames = new IdentityHashMap<>();
    private boolean complete = true;

    private static JsonObject slot(int x, int y, boolean output, JsonArray choices, int count) {
        List<String> labels = new ArrayList<>();
        for (JsonElement element : choices) {
            JsonObject entry = element.getAsJsonObject();
            int meta = entry.get("legacy_meta").getAsInt();
            labels.add(entry.get("id").getAsString() + ":" + (meta == 32767 ? "*" : meta));
        }
        return obj("x", x, "y", y, "width", 18, "height", 18, "kind", "item",
                "role", output ? "output" : "input", "entries", labels, "count", count);
    }

    private static JsonObject single(JsonObject value, boolean output) {
        JsonArray choices = new JsonArray();
        choices.add(value);
        return slot(output ? 90 : 0, 18, output, choices, value.get("count").getAsInt());
    }

    private String oreName(Ingredient ingredient) throws ReflectiveOperationException {
        // Forge 2860 keeps the dictionary list by reference. getMatchingStacks expands wildcards.
        java.lang.reflect.Field field = OreIngredient.class.getDeclaredField("ores");
        field.setAccessible(true);
        return Objects.requireNonNull(oreNames.get(field.get(ingredient)), "Unknown ore list");
    }

    private JsonObject craft(String id, IRecipe recipe) throws ReflectiveOperationException {
        IShapedRecipe shaped = recipe instanceof IShapedRecipe ? (IShapedRecipe) recipe : null;
        String type = recipe instanceof ShapedOreRecipe ? "forge:ore_shaped"
                : recipe instanceof ShapelessOreRecipe ? "forge:ore_shapeless"
                : recipe instanceof ShapedRecipes ? "minecraft:crafting_shaped"
                : recipe instanceof ShapelessRecipes ? "minecraft:crafting_shapeless"
                : "minecraft:crafting_special";
        int width = shaped == null ? 3 : shaped.getRecipeWidth();
        JsonArray ingredients = new JsonArray(), slots = new JsonArray();
        JsonObject result = stack(recipe.getRecipeOutput());
        int index = 0;
        for (Ingredient ingredient : recipe.getIngredients()) {
            int position = index++;
            if (ingredient == Ingredient.EMPTY) {
                ingredients.add(JsonNull.INSTANCE);
                continue;
            }
            JsonArray choices = new JsonArray();
            JsonObject input = obj("entries", choices);
            if (ingredient instanceof OreIngredient) {
                String name = oreName(ingredient);
                input.addProperty("ore", name);
                for (ItemStack value : OreDictionary.getOres(name)) choices.add(stack(value));
            } else {
                for (ItemStack value : ingredient.getMatchingStacks()) choices.add(stack(value));
                if (choices.size() == 0) throw new IllegalArgumentException("Unresolved ingredient");
            }
            ingredients.add(input);
            slots.add(slot(position % width * 18, position / width * 18, false, choices, 1));
        }
        if (slots.size() == 0) throw new IllegalArgumentException("No static ingredients");
        slots.add(single(result, true));
        JsonObject raw = obj("type", type, "ingredients", ingredients, "result", result);
        if (shaped != null) {
            raw.addProperty("width", width);
            raw.addProperty("height", shaped.getRecipeHeight());
        }
        return obj("id", id, "source", "forge_registry", "id_origin", "registry",
                "recipe_type", type, "recipe_class", recipe.getClass().getName(), "raw_json", raw, "slots", slots);
    }

    private JsonObject error(String id, Throwable problem) {
        complete = false;
        return obj("id", id, "status", "error", "encoding_error", problem.toString());
    }

    boolean write(Path file) throws IOException {
        try (BufferedWriter out = Files.newBufferedWriter(file)) {
            for (Map.Entry<ResourceLocation, IRecipe> entry : ForgeRegistries.RECIPES.getEntries()) {
                String id = entry.getKey().toString();
                String line;
                try {
                    line = Bridge.JSON.toJson(craft(id, entry.getValue()));
                } catch (Exception | LinkageError e) {
                    line = error(id, e).toString();
                }
                out.write(line);
                out.newLine();
            }
            FurnaceRecipes furnace = FurnaceRecipes.instance();
            int index = 0;
            for (Map.Entry<ItemStack, ItemStack> entry : furnace.getSmeltingList().entrySet()) {
                String line;
                try {
                    JsonObject input = stack(entry.getKey()), result = stack(entry.getValue());
                    JsonObject row = Bridge.furnace(input, result, furnace.getSmeltingExperience(entry.getValue()));
                    row.add("slots", Bridge.JSON.toJsonTree(Arrays.asList(single(input, false), single(result, true))));
                    line = Bridge.JSON.toJson(row);
                } catch (Exception | LinkageError e) {
                    JsonObject row = error("modklin_bridge:smelting/error_" + index, e);
                    row.addProperty("id_origin", "synthetic");
                    line = row.toString();
                }
                out.write(line);
                out.newLine();
                index++;
            }
        }
        return complete;
    }
}
