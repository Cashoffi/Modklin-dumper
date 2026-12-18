package dev.modklin.bridge;

import com.google.gson.JsonArray;
import mezz.jei.api.*;
import mezz.jei.api.gui.ingredient.IRecipeSlotDrawable;
import mezz.jei.api.recipe.*;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.runtime.IJeiRuntime;
import mezz.jei.api.gui.ingredient.IRecipeSlotView;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import mezz.jei.api.gui.widgets.ISlottedRecipeWidget;
import net.minecraft.client.gui.navigation.ScreenPosition;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.material.Fluid;
import java.io.*;
import java.util.*;

abstract class JeiExport implements IModPlugin {
    record Liquid(Fluid fluid, int millibuckets) {
        String id() { return BuiltInRegistries.FLUID.getKey(fluid).toString(); }
    }

    abstract Liquid liquid(Object value, String category);

    @Override public ResourceLocation getPluginUid() {
        return ResourceLocation.fromNamespaceAndPath("modklin_bridge","viewer");
    }

    @Override public void onRuntimeUnavailable() {
        if (Job.provider(Job.mods.keySet(),false) == Job.Provider.JEI) Job.viewer = null;
    }

    @Override public void onRuntimeAvailable(IJeiRuntime runtime) {
        if (Job.provider(Job.mods.keySet(),false) != Job.Provider.JEI) return;
        Job.viewer = new Job.Viewer() {
            @Override public List<ItemStack> itemOrder() {
                var filter = runtime.getIngredientFilter();
                if (filter.getFilterText().isBlank()) return filter.getFilteredItemStacks();
                // A saved search must not promote a subset of items or change the user's filter.
                return List.copyOf(runtime.getIngredientManager().getAllIngredients(
                        mezz.jei.api.constants.VanillaTypes.ITEM_STACK));
            }

            @Override public void collect(Bridge bridge, BufferedWriter out, List<Bridge.Category> backgrounds) throws IOException {
                collectRecipes(runtime,bridge,out,backgrounds);
            }
        };
    }

    private void collectRecipes(IJeiRuntime runtime, Bridge bridge, BufferedWriter out,
                                List<Bridge.Category> backgrounds) throws IOException {
        IRecipeManager manager = runtime.getRecipeManager();
        for (IRecipeCategory<?> category : manager.createRecipeCategoryLookup().get().toList()) {
            try { export(manager,runtime.getJeiHelpers().getFocusFactory().getEmptyFocusGroup(),category,bridge,out,backgrounds); }
            catch (RuntimeException | LinkageError e) {
                bridge.partial("categories",e.toString());
                bridge.partial("recipes",e.toString());
            }
        }
    }

    private <T> void export(IRecipeManager manager, IFocusGroup focus, IRecipeCategory<T> category, Bridge bridge,
                                   BufferedWriter out, List<Bridge.Category> backgrounds) throws IOException {
        String id = category.getRecipeType().getUid().toString();
        if (Bridge.informationalCategory(id)) return;
        var bg = category.getBackground();
        Bridge.Category c = bridge.new Category("jei",id,category.getTitle().getString(),
                category.getWidth(),category.getHeight());
        List<T> recipes = manager.createRecipeLookup(category.getRecipeType()).get().toList();
        if (bg != null) c.draw = () -> bg.draw(Capture.graphics(),0,0);
        for (var entry : manager.createRecipeCatalystLookup(category.getRecipeType()).get().toList()) {
            Object catalyst = entry.getIngredient();
            if (catalyst instanceof ItemStack && !((ItemStack)catalyst).isEmpty()) {
                String item = Snapshot.item((ItemStack)catalyst);
                c.stations.add(Bridge.obj("kind","item","id",item));
                if (c.row.get("icon_item").isJsonNull()) c.row.addProperty("icon_item",item);
            } else {
                Liquid fluid = liquid(catalyst,id);
                if (fluid != null) c.stations.add(Bridge.obj("kind","fluid","id",fluid.id()));
            }
        }
        int index = 0;
        for (T recipe : recipes) {
            index++;
            try {
                ResourceLocation key = recipe instanceof RecipeHolder<?> vanilla
                        ? vanilla.id() : category.getRegistryName(recipe);
                String original = key == null ? null : key.toString();
                var layout = manager.createRecipeLayoutDrawable(category,recipe,focus)
                        .orElseThrow(() -> new IllegalStateException("Missing JEI layout"));
                layout.setPosition(0, 0);
                var offsets = new IdentityHashMap<IRecipeSlotDrawable, ScreenPosition>();
                // JEI 19.21 predates getWidgets. Newer releases expose lazy scroll grids.
                try {
                    var widgets = (List<?>)mezz.jei.api.gui.IRecipeLayoutDrawable.class.getMethod("getWidgets").invoke(layout);
                    for (var widget : widgets) {
                        if (!(widget instanceof ISlottedRecipeWidget grid)) continue;
                        for (int y = 0; y < category.getHeight(); y += 6) {
                            for (int x = 0; x < category.getWidth(); x += 6) {
                                grid.getSlotUnderMouse(x,y).ifPresent(hit -> offsets.put(hit.slot(),hit.offset()));
                            }
                        }
                    }
                } catch (NoSuchMethodException ignored) {
                    // Older layouts expose only the slot rectangles.
                } catch (ReflectiveOperationException e) {
                    bridge.partial("categories",id+": "+e);
                }
                var view = layout.getRecipeSlotsView();
                JsonArray slots = new JsonArray();
                for (var slot : view.getSlotViews()) add(bridge,slots,slot,id,offsets.getOrDefault(slot,new ScreenPosition(0,0)));
                Runnable fullLayout = () -> {
                    // Render widgets as well as the static drawable, without baking in ingredients.
                    try {
                        for (var slot : view.getSlotViews()) {
                            if (slot instanceof IRecipeSlotDrawable drawable) {
                                drawable.clearDisplayOverrides();
                                drawable.createDisplayOverrides();
                            }
                        }
                        layout.setPosition(0,0);
                        layout.drawRecipe(Capture.graphics(),-100,-100);
                    } finally {
                        for (var slot : view.getSlotViews())
                            if (slot instanceof IRecipeSlotDrawable drawable) drawable.clearDisplayOverrides();
                    }
                };
                Runnable categoryOnly = () -> {
                    var graphics = Capture.graphics();
                    if (bg != null) bg.draw(graphics,0,0);
                    category.draw(recipe,view,graphics,-100,-100);
                };
                boolean useLayout = bg == null || id.startsWith("mekanism:")
                        || bridge.types.getOrDefault(original,"").startsWith("mekanism:");
                Runnable background = useLayout ? fullLayout : categoryOnly;
                if (c.row.getAsJsonArray("slots").size() == 0) c.draw = background;
                c.display(out,original,slots,background,category.getWidth(),category.getHeight(),
                        recipe instanceof RecipeHolder<?> holder ? holder.value() : recipe);
                if (c.draw == background) c.alternateDraw = useLayout ? categoryOnly : fullLayout;
            } catch (RuntimeException | LinkageError e) {
                bridge.error(out,id+"/"+index,e);
            }
        }
        if (c.draw != null) backgrounds.add(c);
        else bridge.partial("categories",id+": no drawable layout");
    }

    private void add(Bridge bridge, JsonArray slots, IRecipeSlotView slot, String category, ScreenPosition offset) {
        if (slot.getRole() == RecipeIngredientRole.RENDER_ONLY) return;
        if (!(slot instanceof IRecipeSlotDrawable drawable))
            throw new IllegalStateException("JEI slot without geometry");
        Rect2i r = drawable.getRect();
        boolean input = slot.getRole() != RecipeIngredientRole.OUTPUT;
        String kind = "item";
        var variants = new Snapshot.Variants();
        List<String> entries = new ArrayList<>();
        long count = 1;
        for (var ingredient : slot.getAllIngredients().toList()) {
            Object value = ingredient.getIngredient();
            if (value instanceof ItemStack stack && !stack.isEmpty()) {
                entries.add(Snapshot.item(stack));
                variants.add(bridge,stack);
                count = stack.getCount();
            } else {
                Liquid fluid = liquid(value,category);
                if (fluid == null) {
                    String chemical = Chemicals.id(value);
                    if (chemical == null) {
                        bridge.warn("Unsupported JEI ingredient in "+category);
                        continue;
                    }
                    try {
                        count = ((Number)value.getClass().getMethod("getAmount").invoke(value)).longValue();
                        kind = "chemical";
                        entries.add(chemical);
                    } catch (ReflectiveOperationException | RuntimeException e) {
                        bridge.warn("JEI chemical: "+e);
                    }
                    continue;
                }
                kind = "fluid";
                entries.add(fluid.id());
                count = fluid.millibuckets();
            }
        }
        int x = r.getX()+offset.x(), y = r.getY()+offset.y();
        int pad = r.getWidth()==16 && r.getHeight()==16 && x>0 && y>0 ? 1 : 0;
        var row = Bridge.slot(kind,input,slots.size(),x-pad,y-pad,
                r.getWidth()+2*pad,r.getHeight()+2*pad,entries,count);
        variants.attach(row);
        slots.add(row);
        if (!input && !entries.isEmpty()) {
            try {
                for (Component line : drawable.getTooltip()) RecipeOutputs.tooltip(row,line.getString());
            } catch (RuntimeException | LinkageError ignored) { }
        }
    }
}
