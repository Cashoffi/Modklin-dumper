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
    private final Map<String, Map<String, RecipeHolder<?>>> paths = new HashMap<>();
    private final Map<RecipeSignature, List<RecipeHolder<?>>> signatures = new HashMap<>();
    private final Iterator<RecipeHolder<?>> pending;
    private static final Set<String> BRIDGES = Set.of("toomanyrecipeviewers", "jei", "emi", "rei", "almostunified");

    RecipeIndex(ClientLevel level) {
        access = level.registryAccess();
        for (var holder : level.getRecipeManager().getRecipes()) {
            byId.put(holder.id(), holder);
            paths.computeIfAbsent(holder.id().getPath(), ignored -> new HashMap<>())
                .put(holder.id().getNamespace(), holder);
        }
        pending = byId.values().iterator();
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

    int size() {
        return byId.size();
    }

    boolean indexUntil(long deadline) {
        while (pending.hasNext()) {
            var holder = pending.next();
            try {
                var recipe = holder.value();
                var key = BuiltInRegistries.RECIPE_TYPE.getKey(recipe.getType());
                if (key != null) index(holder, key.toString());
            } catch (Exception | LinkageError ignored) {
                // Dynamic recipes remain available through their ID.
            }
            if (System.nanoTime() >= deadline) return false;
        }
        return true;
    }

    private void index(RecipeHolder<?> holder, String type) {
        RecipeSignature signature = null;
        if (!type.startsWith("minecraft:")) {
            var raw = Dump.encode(holder).json();
            if (raw != null && raw.isJsonObject()) {
                var json = raw.getAsJsonObject();
                signature = RecipeSignature.json(type, json, access);
            }
        }
        if (signature == null) signature = RecipeSignature.vanilla(type, holder.value(), access);
        if (signature == null) return;
        signatures.computeIfAbsent(signature, ignored -> new ArrayList<>()).add(holder);
        for (var part : signature.parts().keySet()) {
            if (!part.role().equals("output") || part.choices().size() != 1) continue;
            var value = part.choices().iterator().next();
            if (value.raw_type() == null) candidates.computeIfAbsent(new Key(type, value.id()),
                ignored -> new ArrayList<>()).add(holder);
        }
    }

    static Set<ResourceLocation> unwrap(ResourceLocation id) {
        var ids = new LinkedHashSet<ResourceLocation>();
        if (id == null || groupedPath(id.getPath()) != null) return ids;
        String path = id.getPath();
        if (!BRIDGES.contains(id.getNamespace()) && !path.startsWith("/")) return ids;
        if (path.startsWith("/")) path = path.substring(1);
        String[] parts = path.split("/", 3);
        if (!path.isEmpty()) ids.add(id.withPath(path));
        if (parts.length >= 2) {
            String tail = path.substring(parts[0].length() + 1);
            if (!tail.isEmpty()) {
                ids.add(id.withPath(tail));
                ids.add(ResourceLocation.tryBuild(parts[0], tail));
            }
        }
        if (parts.length == 3 && !parts[2].isEmpty()) ids.add(ResourceLocation.tryBuild(parts[1], parts[2]));
        ids.remove(null);
        ids.remove(id);
        return ids;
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
        if (direct != null) return emit(direct, card, emi);
        var fallback = List.of(new Match(null, card.slots()));
        if (isTable(category)) return fallback;
        var wrapped = unwrap(card.id()).stream()
            .map(id -> paths.getOrDefault(id.getPath(), Map.of()).get(id.getNamespace()))
            .filter(Objects::nonNull).distinct().toList();
        if (wrapped.size() == 1) return emit(wrapped.getFirst(), card, emi);
        if (wrapped.size() > 1) return fallback;
        var inputs = card.slots().stream().filter(s -> s.role().equals("input")).toList();
        var outputs = card.slots().stream().filter(s -> s.role().equals("output")).toList();
        if (inputs.isEmpty() || outputs.isEmpty()) return fallback;
        boolean items = outputs.size() == 1 && card.slots().stream()
            .allMatch(s -> s.role().equals("catalyst") || s.kind().startsWith("item"));
        if (card.id() != null && groupedPath(card.id().getPath()) != null) {
            var grouped = items ? groupedHolder(category, card, outputs.getFirst()) : null;
            return grouped == null ? fallback : emit(grouped, card, emi);
        }
        var signature = RecipeSignature.from(category, card.slots());
        if (signature == null) return fallback;
        var exact = signatures.getOrDefault(signature, List.of()).stream()
            .filter(h -> fitsGrid(h, card, inputs, outputs)).toList();
        if (exact.size() == 1) return emit(exact.getFirst(), card, emi);
        if (!exact.isEmpty()) return fallback;
        var split = splitVariants(category, card);
        if (!split.isEmpty()) return split.stream().filter(m -> !emi || used.add(m.holder().id())).toList();
        if (!emi || !items) return fallback;
        return group(category, card, inputs, outputs.getFirst(), fallback);
    }

    // A single varying slot can be expanded without assuming a relation between independent tags.
    private List<Match> splitVariants(String category, Card card) {
        int varying = -1;
        for (int i = 0; i < card.slots().size(); i++) {
            var slot = card.slots().get(i);
            if (slot.role().equals("catalyst") || slot.variants().size() < 2) continue;
            if (varying >= 0) return List.of();
            varying = i;
        }
        if (varying < 0) return List.of();
        var slot = card.slots().get(varying);
        var matches = new ArrayList<Match>();
        for (var choice : slot.variants()) {
            var slots = new ArrayList<>(card.slots());
            slots.set(varying, Slot.create(slot.x(), slot.y(), slot.width(), slot.height(), slot.role(),
                List.of(choice), null, choice.count(), slot.chance()));
            var holders = signatures.getOrDefault(RecipeSignature.from(category, slots), List.of());
            if (holders.size() != 1 || holders.getFirst().value() instanceof ShapedRecipe) return List.of();
            var holder = holders.getFirst();
            if (card.id() != null && !BRIDGES.contains(card.id().getNamespace())
                && !card.id().getNamespace().equals(holder.id().getNamespace())) return List.of();
            matches.add(new Match(holder, slots));
        }
        return matches;
    }

    private List<Match> emit(RecipeHolder<?> holder, Card card, boolean emi) {
        if (emi && !used.add(holder.id())) return List.of();
        return List.of(new Match(holder, card.slots()));
    }

    private boolean fitsGrid(RecipeHolder<?> holder, Card card, List<Slot> inputs, List<Slot> outputs) {
        if (!(holder.value() instanceof ShapedRecipe)) return true;
        try {
            return outputs.size() == 1 && specialize(card, inputs, outputs.getFirst(), holder.value()) != null;
        } catch (Exception | LinkageError ignored) {
            return false;
        }
    }

    private List<Match> group(String category, Card card, List<Slot> inputs, Slot output, List<Match> fallback) {
        if (card.slots().stream().noneMatch(s -> !s.role().equals("catalyst") && s.variants().size() > 1))
            return fallback;
        var matches = new ArrayList<Match>();
        for (String id : output.variants().stream().map(Variant::id).distinct().toList()) {
            for (var holder : candidates.getOrDefault(new Key(category, id), List.of())) {
                if (card.id() != null && !BRIDGES.contains(card.id().getNamespace())
                    && !card.id().getNamespace().equals(holder.id().getNamespace())) continue;
                try {
                    var slots = specialize(card, inputs, output, holder.value());
                    if (slots == null) continue;
                    var signature = RecipeSignature.from(category, slots);
                    if (signature != null && signatures.getOrDefault(signature, List.of()).contains(holder))
                        matches.add(new Match(holder, slots));
                } catch (Exception | LinkageError ignored) {
                    // Unsupported custom ingredient.
                }
            }
        }
        if (!covers(card.slots(), matches.stream().map(Match::slots).toList())) return fallback;
        return matches.stream().filter(m -> used.add(m.holder().id())).toList();
    }

    static boolean covers(List<Slot> shown, List<List<Slot>> matches) {
        if (matches.size() < 2) return false;
        boolean distinct = false;
        for (int i = 0; i < shown.size(); i++) {
            if (shown.get(i).role().equals("catalyst")) continue;
            var union = new HashSet<Variant>();
            boolean disjoint = true;
            for (var slots : matches) {
                for (var v : slots.get(i).variants()) if (!union.add(v)) disjoint = false;
            }
            if (!union.equals(Set.copyOf(shown.get(i).variants()))) return false;
            distinct |= disjoint;
        }
        return distinct;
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
