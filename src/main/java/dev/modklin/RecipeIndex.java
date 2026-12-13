package dev.modklin;

import java.util.*;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.*;

final class RecipeIndex implements Source {
    record Match(RecipeHolder<?> holder, List<Slot> slots) {}
    private record Key(String type, String output) {}
    private final RegistryAccess access;
    private final Map<ResourceLocation, RecipeHolder<?>> byId = new TreeMap<>();
    private final Map<Key, List<RecipeHolder<?>>> candidates = new HashMap<>();
    private final Set<ResourceLocation> used = new HashSet<>();
    private boolean indexed;

    RecipeIndex(ClientLevel level) {
        access = level.registryAccess();
        for (var holder : level.getRecipeManager().getRecipes()) byId.put(holder.id(), holder);
    }

    void beginCategory() {
        used.clear();
    }

    static boolean isTable(String category) {
        return switch (category) {
            case "emi:fuel", "emi:composting", "minecraft:fuel", "minecraft:composting",
                 "minecraft:oxidizing", "neoforge:oxidizables", "neoforge:waxables" -> true;
            default -> false;
        };
    }

    private static String itemId(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    // Only query mod result stacks if an EMI card actually needs the secondary index.
    private void indexResults() {
        for (var holder : byId.values()) {
            try {
                var recipe = holder.value();
                var result = recipe.getResultItem(access);
                if (result.isEmpty()) continue;
                var type = BuiltInRegistries.RECIPE_TYPE.getKey(recipe.getType());
                if (type != null) candidates.computeIfAbsent(new Key(type.toString(), itemId(result)),
                    ignored -> new ArrayList<>()).add(holder);
            } catch (Exception | LinkageError ignored) {
                // Dynamic recipes remain available through their exact ID.
            }
        }
        indexed = true;
    }

    // EMI appends a preview index, sometimes preceded by "source/".
    private static final java.util.regex.Pattern GROUP = java.util.regex.Pattern.compile(
        "^/[^/]+_grouped/(.+?)(?:/(?:source/)?[0-9]+)?$");

    static String groupedPath(String path) {
        var match = GROUP.matcher(path);
        return match.matches() ? match.group(1) : null;
    }

    private RecipeHolder<?> groupedHolder(String category, Card card, Slot output) {
        if (card.id() == null) return null;
        String path = groupedPath(card.id().getPath());
        if (path == null) return null;
        var holder = byId.get(card.id().withPath(path));
        if (holder == null) return null;
        try {
            var recipe = holder.value();
            var type = BuiltInRegistries.RECIPE_TYPE.getKey(recipe.getType());
            if (type == null || !category.equals(type.toString())) return null;
            var result = recipe.getResultItem(access);
            if (result.isEmpty()) return null;
            // Upgrade previews inherit colors and inventory size from the example input.
            return output.variants().stream().anyMatch(v -> v.id().equals(itemId(result))
                && v.count() == result.getCount()) ? holder : null;
        } catch (Exception | LinkageError ignored) {
            return null;
        }
    }

    RecipeHolder<?> direct(Card card) {
        var backing = card.backing() == null ? null : byId.get(card.backing());
        return backing != null || card.id() == null ? backing : byId.get(card.id());
    }

    List<Match> resolve(String category, Card card, boolean emi) {
        var direct = direct(card);
        if (direct != null) {
            if (emi && !used.add(direct.id())) return List.of();
            return List.of(new Match(direct, card.slots()));
        }
        var fallback = List.of(new Match(null, card.slots()));
        if (!emi || isTable(category)) return fallback;
        var inputs = new ArrayList<Slot>();
        Slot output = null;
        for (var slot : card.slots()) {
            if (slot.role().equals("catalyst")) continue;
            if (!slot.kind().equals("item") && !slot.kind().equals("item_tag")) return fallback;
            if (slot.role().equals("input")) inputs.add(slot);
            else if (output == null) output = slot;
            else return fallback;
        }
        if (inputs.isEmpty() || output == null) return fallback;
        var grouped = groupedHolder(category, card, output);
        if (grouped != null) {
            if (!used.add(grouped.id())) return List.of();
            return List.of(new Match(grouped, card.slots()));
        }
        if (!indexed) indexResults();
        var matches = new ArrayList<Match>();
        boolean found = false;
        for (String id : output.variants().stream().map(Variant::id).distinct().toList()) {
            for (var holder : candidates.getOrDefault(new Key(category, id), List.of())) {
                if (card.id() != null && !card.id().getNamespace().equals("emi")
                    && !card.id().getNamespace().equals(holder.id().getNamespace())) continue;
                try {
                    var slots = specialize(card, inputs, output, holder.value());
                    if (slots == null) continue;
                    found = true;
                    if (used.add(holder.id())) matches.add(new Match(holder, slots));
                } catch (Exception | LinkageError ignored) {
                    // Unsupported custom ingredient. Do not assign a speculative ID.
                }
            }
        }
        return found ? matches : fallback;
    }

    private List<Slot> specialize(Card card, List<Slot> inputs, Slot output, Recipe<?> recipe) {
        var ingredients = recipe.getIngredients().stream().filter(i -> !i.isEmpty()).toList();
        if (ingredients.size() != inputs.size()) return null;
        var result = Variant.item(recipe.getResultItem(access));
        if (output.variants().stream().noneMatch(v -> compatible(v, result) && v.count() == result.count())) return null;
        var options = new ArrayList<List<Variant>>();
        for (var ingredient : ingredients) {
            var values = Arrays.stream(ingredient.getItems()).filter(s -> !s.isEmpty()).map(Variant::item).toList();
            if (values.isEmpty()) return null;
            options.add(values);
        }
        int[] assignment = new int[inputs.size()];
        if (recipe instanceof ShapedRecipe shaped) {
            if (!align(shaped, inputs, options, assignment, false)
                && !align(shaped, inputs, options, assignment, true)) return null;
        } else if (!assignAll(inputs, options, assignment)) return null;
        var slots = new ArrayList<Slot>();
        int next = 0;
        for (var slot : card.slots()) {
            if (slot.role().equals("catalyst")) {
                slots.add(slot);
                continue;
            }
            var values = slot == output ? List.of(result) : options.get(assignment[next++]);
            slots.add(Slot.create(slot.x(), slot.y(), slot.width(), slot.height(), slot.role(),
                values, null, values.getFirst().count(), slot.chance()));
        }
        return slots;
    }

    // Standard EMI crafting grid, allowing translated and mirrored patterns.
    private static boolean align(ShapedRecipe recipe, List<Slot> inputs, List<List<Variant>> options,
                                 int[] assignment, boolean mirror) {
        int left = inputs.stream().mapToInt(Slot::x).min().orElseThrow();
        int top = inputs.stream().mapToInt(Slot::y).min().orElseThrow();
        int next = 0;
        var grid = recipe.getIngredients();
        for (int i = 0; i < grid.size(); i++) {
            if (grid.get(i).isEmpty()) continue;
            int column = i % recipe.getWidth();
            int x = left + 18 * (mirror ? recipe.getWidth() - 1 - column : column);
            int y = top + 18 * (i / recipe.getWidth());
            int slot = 0;
            while (slot < inputs.size() && (inputs.get(slot).x() != x || inputs.get(slot).y() != y)) slot++;
            if (slot == inputs.size() || !accepts(inputs.get(slot), options.get(next))) return false;
            assignment[slot] = next++;
        }
        return next == inputs.size();
    }

    static boolean assignAll(List<Slot> inputs, List<List<Variant>> options, int[] assignment) {
        Arrays.fill(assignment, -1);
        for (int i = 0; i < inputs.size(); i++) {
            if (!assign(i, inputs, options, assignment, new boolean[inputs.size()])) return false;
        }
        return true;
    }

    private static boolean accepts(Slot slot, List<Variant> options) {
        return options.stream().anyMatch(real -> slot.variants().stream().anyMatch(v ->
            compatible(v, real) && v.count() == real.count()));
    }

    private static boolean compatible(Variant shown, Variant real) {
        return shown.id().equals(real.id()) && (shown.components() == null || shown.components().equals(real.components()));
    }

    // Augmenting paths let overlapping tags share alternatives, but never reuse a slot.
    private static boolean assign(int ingredient, List<Slot> inputs, List<List<Variant>> options,
                                  int[] assignment, boolean[] seen) {
        for (int i = 0; i < inputs.size(); i++) {
            if (seen[i]) continue;
            if (!accepts(inputs.get(i), options.get(ingredient))) continue;
            seen[i] = true;
            if (assignment[i] < 0 || assign(assignment[i], inputs, options, assignment, seen)) {
                assignment[i] = ingredient;
                return true;
            }
        }
        return false;
    }
}
