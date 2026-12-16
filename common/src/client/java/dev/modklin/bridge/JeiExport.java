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
import net.minecraft.world.item.crafting.Recipe;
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
        return new ResourceLocation("modklin_bridge","viewer");
    }

    @Override public void onRuntimeAvailable(IJeiRuntime runtime) {
        Job.viewer = (bridge,out,backgrounds) -> {
            IRecipeManager manager = runtime.getRecipeManager();
            for (IRecipeCategory<?> category : manager.createRecipeCategoryLookup().get().toList()) {
                try { export(manager,runtime.getJeiHelpers().getFocusFactory().getEmptyFocusGroup(),category,bridge,out,backgrounds); }
                catch (RuntimeException | LinkageError e) {
                    bridge.partial("categories",e.toString());
                    bridge.partial("recipes",e.toString());
                }
            }
        };
    }

    private <T> void export(IRecipeManager manager, IFocusGroup focus, IRecipeCategory<T> category, Bridge bridge,
                                   BufferedWriter out, List<Bridge.Category> backgrounds) throws IOException {
        var bg = category.getBackground();
        String id = category.getRecipeType().getUid().toString();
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
                ResourceLocation key = recipe instanceof Recipe<?> vanilla
                        ? vanilla.getId() : category.getRegistryName(recipe);
                String original = key == null ? null : key.toString();
                var layout = manager.createRecipeLayoutDrawable(category,recipe,focus)
                        .orElseThrow(() -> new IllegalStateException("Missing JEI layout"));
                var view = layout.getRecipeSlotsView();
                JsonArray slots = new JsonArray();
                for (var slot : view.getSlotViews()) add(slots,slot,id);
                Runnable background = () -> {
                    var graphics = Capture.graphics();
                    if (bg == null) {
                        // Later JEI 15 builds use widgets instead of a static drawable.
                        // Hide ingredients on this private export layout only.
                        try {
                            for (var slot : view.getSlotViews()) {
                                if (slot instanceof IRecipeSlotDrawable drawable) {
                                    drawable.clearDisplayOverrides();
                                    drawable.createDisplayOverrides();
                                }
                            }
                            layout.setPosition(0,0);
                            layout.drawRecipe(graphics,-100,-100);
                            return;
                        } catch (RuntimeException | LinkageError e) {
                            bridge.partial("categories",id+": "+e);
                        }
                    } else bg.draw(graphics,0,0);
                    try { category.draw(recipe,view,graphics,-100,-100); }
                    catch (RuntimeException | LinkageError e) { bridge.partial("categories",id+": "+e); }
                };
                if (c.row.getAsJsonArray("slots").size() == 0) c.draw = background;
                c.display(out,original,slots,background);
            } catch (RuntimeException | LinkageError e) {
                bridge.error(out,id+"/"+index,e);
            }
        }
        if (c.draw != null) backgrounds.add(c);
        else bridge.partial("categories",id+": no drawable layout");
    }

    private void add(JsonArray slots, IRecipeSlotView slot, String category) {
        if (slot.getRole() == RecipeIngredientRole.RENDER_ONLY) return;
        if (!(slot instanceof IRecipeSlotDrawable drawable))
            throw new IllegalStateException("JEI slot without geometry");
        Rect2i r = drawable.getRect();
        boolean input = slot.getRole() != RecipeIngredientRole.OUTPUT;
        String kind = "item";
        List<String> entries = new ArrayList<>();
        int count = 1;
        for (var ingredient : slot.getAllIngredients().toList()) {
            Object value = ingredient.getIngredient();
            if (value instanceof ItemStack stack && !stack.isEmpty()) {
                entries.add(Snapshot.item(stack));
                count = stack.getCount();
            } else {
                Liquid fluid = liquid(value,category);
                if (fluid == null) continue;
                kind = "fluid";
                entries.add(fluid.id());
                count = fluid.millibuckets();
            }
        }
        int pad = r.getWidth()==16 && r.getHeight()==16 ? 1 : 0;
        var row = Bridge.slot(kind,input,slots.size(),r.getX()-pad,r.getY()-pad,
                r.getWidth()+2*pad,r.getHeight()+2*pad,entries,count);
        slots.add(row);
        if (!input && !entries.isEmpty()) {
            try {
                for (Component line : drawable.getTooltip()) RecipeOutputs.tooltip(row,line.getString());
            } catch (RuntimeException | LinkageError ignored) { }
        }
    }
}
