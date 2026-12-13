package dev.modklin;

import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.recipe.*;
import dev.emi.emi.api.stack.*;
import dev.emi.emi.api.widget.*;
import java.util.*;
import java.util.function.Supplier;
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
            boolean fluid = stacks.getFirst().getKey() instanceof Fluid;
            String role = slot.getRecipe() != null ? "output" :
                recipe.getCatalysts().contains(ingredient) ? "catalyst" : "input";
            String kind = fluid ? "fluid" : "item";
            List<String> entries;
            if (ingredient instanceof TagEmiIngredient tag && tag.key != null) {
                entries = List.of("#" + tag.key.location());
                if (!fluid) kind = "tag";
            } else {
                entries = stacks.stream().map(s -> s.getId().toString()).distinct().toList();
            }
            slots.add(new Slot(bounds.x(), bounds.y(), bounds.width(), bounds.height(), role,
                kind, entries, ingredient.getAmount(), ingredient.getChance()));
        }
        return new Card(Objects.toString(recipe.getId(), null), holder.width(), holder.height(), slots, g -> {
            for (var widget : holder.widgets()) {
                if (widget instanceof SlotWidget slot) slot.drawBackground(g, -1000, -1000, 0);
                else widget.render(g, -1000, -1000, 0);
            }
        });
    }
}
