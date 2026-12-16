package dev.modklin;

import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.recipe.*;
import dev.emi.emi.api.stack.*;
import dev.emi.emi.api.widget.*;
import java.util.*;
import java.util.function.Supplier;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.material.Fluid;

final class EmiSource implements Source {
    static List<Category> categories() {
        var manager = EmiApi.getRecipeManager();
        var result = new ArrayList<Category>();
        for (var category : manager.getCategories()) {
            result.add(new Category(category.getId().toString(), () -> {
                var stations = manager.getWorkstations(category).stream()
                    .flatMap(i -> i.getEmiStacks().stream()).filter(s -> s.getKey() instanceof Item)
                    .map(s -> s.getId().toString()).distinct().toList();
                String icon = category.icon instanceof EmiStack s && s.getKey() instanceof Item
                    ? s.getId().toString() : null;
                var recipes = new ArrayList<Supplier<Card>>();
                for (var recipe : manager.getRecipes(category)) recipes.add(() -> card(recipe));
                return new Layout(category.getName().getString(), 0, 0, icon, stations, recipes);
            }));
        }
        return result;
    }

    private record Holder(int width, int height, List<Widget> widgets) implements WidgetHolder {
        public int getWidth() { return width; }
        public int getHeight() { return height; }
        public <T extends Widget> T add(T widget) {
            widgets.add(widget);
            return widget;
        }
    }

    private static Card card(EmiRecipe recipe) {
        var holder = new Holder(recipe.getDisplayWidth(), recipe.getDisplayHeight(), new ArrayList<>());
        recipe.addWidgets(holder);
        var slots = new ArrayList<Slot>();
        for (var widget : holder.widgets()) {
            if (!(widget instanceof SlotWidget slot)) continue;
            var ingredient = slot.getStack();
            if (ingredient.isEmpty()) continue;
            var bounds = slot.getBounds();
            var stacks = ingredient.getEmiStacks();
            if (stacks.isEmpty()) continue;
            String role = slot.getRecipe() != null ? "output" :
                recipe.getCatalysts().contains(ingredient) ? "catalyst" : "input";
            String tag = ingredient instanceof TagEmiIngredient t && t.key != null ? "#" + t.key.location() : null;
            var values = stacks.stream().map(s -> {
                String type = s.getKey() instanceof Item ? null : s.getKey() instanceof Fluid ? "fluid" :
                    s.getClass().getName();
                long amount = ingredient instanceof EmiStack || s.getAmount() == 1 ? ingredient.getAmount() : s.getAmount();
                return Variant.of(s.getId(), amount, s.getComponentChanges(), type);
            }).toList();
            slots.add(Slot.create(bounds.x(), bounds.y(), bounds.width(), bounds.height(), role,
                values, tag, ingredient.getAmount(), ingredient.getChance()));
        }
        ResourceLocation backing = null;
        try {
            var real = recipe.getBackingRecipe();
            if (real != null) backing = real.id();
        } catch (Exception | LinkageError ignored) {
            // Some plugins cannot supply a backing holder. Still try the viewer ID and slots.
        }
        return new Card(recipe.getId(), backing, holder.width(), holder.height(), slots, g -> {
            for (var widget : holder.widgets()) {
                if (widget instanceof SlotWidget slot) slot.drawBackground(g, -1000, -1000, 0);
                else widget.render(g, -1000, -1000, 0);
            }
        });
    }
}
