package dev.modklin.bridge;

import com.google.gson.JsonArray;
import dev.emi.emi.api.EmiApi;
import dev.emi.emi.api.recipe.EmiRecipe;
import dev.emi.emi.api.stack.EmiIngredient;
import dev.emi.emi.api.stack.EmiStack;
import dev.emi.emi.api.widget.*;
import java.io.BufferedWriter;
import java.io.IOException;
import java.util.*;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.material.Fluid;

final class EmiViewer implements Job.Viewer {
    private final boolean droplets;

    EmiViewer(boolean droplets) {
        this.droplets = droplets;
    }

    // EMI exposes catalyst(boolean) but no public getter.
    private static final class Slot extends SlotWidget {
        Slot(EmiIngredient ingredient, int x, int y) { super(ingredient,x,y); }
        boolean isCatalyst() { return catalyst; }
    }

    private record Holder(int width, int height, List<Widget> widgets) implements WidgetHolder {
        public int getWidth() { return width; }
        public int getHeight() { return height; }
        public <T extends Widget> T add(T widget) {
            widgets.add(widget);
            return widget;
        }

        @Override public SlotWidget addSlot(EmiIngredient ingredient, int x, int y) {
            return add(new Slot(ingredient,x,y));
        }

        void draw() {
            var graphics = Capture.graphics();
            for (Widget widget : widgets) {
                if (widget instanceof SlotWidget slot) slot.drawBackground(graphics,-1000,-1000,0);
                else widget.render(graphics,-1000,-1000,0);
            }
        }
    }

    @Override public void collect(Bridge bridge, BufferedWriter out, List<Bridge.Category> backgrounds)
            throws IOException {
        var manager = EmiApi.getRecipeManager();
        for (var category : manager.getCategories()) {
            String id = category.getId().toString();
            try {
                var c = bridge.new Category("emi",id,category.getName().getString(),0,0);
                if (category.icon instanceof EmiStack icon && icon.getKey() instanceof Item)
                    c.row.addProperty("icon_item",icon.getId().toString());
                for (var station : manager.getWorkstations(category)) {
                    for (var stack : station.getEmiStacks()) {
                        if (stack.isEmpty()) continue;
                        String key = stack.getId().toString();
                        String kind = stack.getKey() instanceof Fluid ? "fluid" : "item";
                        var entry = Bridge.obj("kind",kind,"id",key);
                        if (!c.stations.contains(entry)) c.stations.add(entry);
                        if (kind.equals("item") && c.row.get("icon_item").isJsonNull())
                            c.row.addProperty("icon_item",key);
                    }
                }
                int index = 0;
                for (var recipe : manager.getRecipes(category)) {
                    index++;
                    try { display(bridge,c,out,recipe); }
                    catch (RuntimeException | LinkageError e) { bridge.error(out,id+"/"+index,e); }
                }
                if (c.draw != null) backgrounds.add(c);
                else bridge.partial("categories",id+": no drawable layout");
            } catch (RuntimeException | LinkageError e) {
                bridge.partial("categories",id+": "+e);
                bridge.partial("recipes",id+": "+e);
            }
        }
    }

    void display(Bridge bridge, Bridge.Category category, BufferedWriter out, EmiRecipe recipe) throws IOException {
        var holder = new Holder(recipe.getDisplayWidth(),recipe.getDisplayHeight(),new ArrayList<>());
        recipe.addWidgets(holder);
        JsonArray slots = new JsonArray();
        var catalysts = recipe.getCatalysts();
        for (Widget widget : holder.widgets()) {
            if (!(widget instanceof SlotWidget slot)) continue;
            var ingredient = slot.getStack();
            var bounds = slot.getBounds();
            var stacks = ingredient.getEmiStacks();
            boolean fluid = !stacks.isEmpty() && stacks.getFirst().getKey() instanceof Fluid;
            var entries = stacks.stream().filter(s -> !s.isEmpty())
                    .map(s -> s.getId().toString()).distinct().toList();
            long amount = ingredient.getAmount();
            if (amount == 1 && !stacks.isEmpty()) amount = stacks.getFirst().getAmount();
            int count = fluid && droplets ? FluidAmounts.millibuckets(amount) : Math.toIntExact(amount);
            boolean output = slot.getRecipe() != null;
            var row = Bridge.slot(fluid ? "fluid" : "item",!output,slots.size(),
                    bounds.x(),bounds.y(),bounds.width(),bounds.height(),entries,count);
            if (!output && ((slot instanceof Slot s && s.isCatalyst()) || catalysts.contains(ingredient)))
                row.addProperty("role","catalyst");
            float chance = ingredient.getChance();
            if (chance == 1 && stacks.size() == 1) chance = stacks.getFirst().getChance();
            if (output || chance != 1) row.addProperty("chance",chance);
            slots.add(row);
        }
        String original = Objects.toString(recipe.getId(),null);
        // TMRV wraps a JEI registry name as /namespace/path via EmiUtil.subId.
        String prefix = "toomanyrecipeviewers:/";
        if (original != null && !bridge.types.containsKey(original) && original.startsWith(prefix)) {
            String candidate = original.substring(prefix.length()).replaceFirst("/",":");
            if (bridge.types.containsKey(candidate)) original = candidate;
        }
        if (!bridge.types.containsKey(original)) {
            try {
                var backing = recipe.getBackingRecipe();
                if (backing != null && bridge.types.containsKey(backing.id().toString()))
                    original = backing.id().toString();
            } catch (RuntimeException | LinkageError ignored) { /* Optional plugin lookup. */ }
        }
        category.display(out,original,slots,holder::draw,holder.width(),holder.height());
    }
}
