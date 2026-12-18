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
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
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

    static Map<String,List<String>> variants(Bridge bridge, EmiIngredient ingredient) {
        return variants(bridge,ingredient,Collections.newSetFromMap(new IdentityHashMap<>()),null);
    }

    private static Map<String,List<String>> variants(Bridge bridge, EmiIngredient ingredient, Set<EmiIngredient> seen, Snapshot.Variants items) {
        Map<String,List<String>> groups = new LinkedHashMap<>();
        if (!seen.add(ingredient) || seen.size() > 64) {
            bridge.warn("Recursive EMI ingredient");
            return groups;
        }
        try {
            for (var stack : ingredient.getEmiStacks()) {
                try {
                    if (stack.isEmpty()) continue;
                    Object key = stack.getKey();
                    String kind, id;
                    if (key instanceof Item item) {
                        kind = "item";
                        if (items != null) items.add(bridge,stack.getItemStack());
                        id = BuiltInRegistries.ITEM.getResourceKey(item).orElseThrow().location().toString();
                    } else if (key instanceof Fluid fluid) {
                        kind = "fluid";
                        id = BuiltInRegistries.FLUID.getResourceKey(fluid).orElseThrow().location().toString();
                    } else if (key instanceof EmiIngredient nested && nested != stack && nested != ingredient) {
                        variants(bridge,nested,seen,items).forEach((k,v) -> groups.computeIfAbsent(k,x -> new ArrayList<>()).addAll(v));
                        continue;
                    } else {
                        kind = "chemical";
                        id = Chemicals.id(key);
                        if (id == null) {
                            bridge.warn("Unsupported EMI stack "+stack.getClass().getName());
                            continue;
                        }
                    }
                    var entries = groups.computeIfAbsent(kind,k -> new ArrayList<>());
                    if (!entries.contains(id)) entries.add(id);
                } catch (RuntimeException | LinkageError e) {
                    bridge.warn("EMI stack: "+e);
                }
            }
        } catch (RuntimeException | LinkageError e) {
            bridge.warn("EMI ingredient: "+e);
        }
        seen.remove(ingredient);
        return groups;
    }

    @Override public List<ItemStack> itemOrder() {
        return EmiApi.getIndexStacks().stream().filter(stack -> stack.getKey() instanceof Item)
                .map(EmiStack::getItemStack).toList();
    }

    @Override public void collect(Bridge bridge, BufferedWriter out, List<Bridge.Category> backgrounds)
            throws IOException {
        var manager = EmiApi.getRecipeManager();
        for (var category : manager.getCategories()) {
            String id = category.getId().toString();
            try {
                var c = bridge.new Category("emi",id,category.getName().getString(),0,0);
                if (category.icon instanceof EmiStack icon) {
                    var items = variants(bridge,icon).get("item");
                    if (items != null) c.row.addProperty("icon_item",items.getFirst());
                }
                for (var station : manager.getWorkstations(category)) {
                    variants(bridge,station).forEach((kind,keys) -> {
                        for (String key : keys) {
                            var entry = Bridge.obj("kind",kind,"id",key);
                            if (!c.stations.contains(entry)) c.stations.add(entry);
                            if (kind.equals("item") && c.row.get("icon_item").isJsonNull())
                                c.row.addProperty("icon_item",key);
                        }
                    });
                }
                int index = 0;
                for (var recipe : manager.getRecipes(category)) {
                    index++;
                    try { display(bridge,c,out,recipe); }
                    catch (RuntimeException | LinkageError e) { bridge.error(out,id+"/"+index,e); }
                }
                if (c.draw != null) backgrounds.add(c);
                else if (!id.equals("emi:ingredient") && index > 0)
                    bridge.partial("categories",id+": no drawable layout");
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
            try {
                var ingredient = slot.getStack();
                var bounds = slot.getBounds();
                var items = new Snapshot.Variants();
                var groups = variants(bridge,ingredient,Collections.newSetFromMap(new IdentityHashMap<>()),items);
                if (groups.isEmpty() && ingredient.getEmiStacks().isEmpty()) {
                    String kind = "item";
                    if (ingredient instanceof dev.emi.emi.api.stack.TagEmiIngredient tag) {
                        var registry = tag.key.registry().location().toString();
                        if (registry.equals("minecraft:fluid")) kind = "fluid";
                        if (registry.equals("mekanism:chemical")) kind = "chemical";
                    }
                    groups.put(kind,List.of());
                }
                boolean output = slot.getRecipe() != null;
                boolean catalyst = !output && ((slot instanceof Slot s && s.isCatalyst()) || catalysts.contains(ingredient));
                int index = slots.size();
                for (var group : groups.entrySet()) {
                    String kind = group.getKey();
                    var stacks = ingredient.getEmiStacks();
                    long amount = ingredient.getAmount();
                    if (amount == 1 && stacks.size() == 1) amount = stacks.getFirst().getAmount();
                    if (kind.equals("fluid") && droplets) amount = FluidAmounts.millibuckets(amount);
                    var row = Bridge.slot(kind,!output,index,bounds.x(),bounds.y(),
                            bounds.width(),bounds.height(),group.getValue(),amount);
                    if (kind.equals("item")) items.attach(row);
                    if (ingredient instanceof dev.emi.emi.api.stack.TagEmiIngredient tag && !kind.equals("item")) {
                        row.remove("id");
                        row.addProperty("tag",tag.key.location().toString());
                    }
                    if (catalyst) row.addProperty("role","catalyst");
                    float chance = ingredient.getChance();
                    if (chance == 1 && stacks.size() == 1) chance = stacks.getFirst().getChance();
                    if ((output || chance != 1) && Float.isFinite(chance)) row.addProperty("chance",chance);
                    slots.add(row);
                }
            } catch (RuntimeException | LinkageError e) {
                bridge.warn(category.id+" EMI slot: "+e);
            }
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
        category.display(out,original,slots,holder::draw,holder.width(),holder.height(),recipe);
    }
}
