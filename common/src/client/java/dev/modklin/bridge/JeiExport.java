package dev.modklin.bridge;

import com.google.gson.JsonArray;
import com.mojang.blaze3d.vertex.PoseStack;
import mezz.jei.api.*;
import mezz.jei.api.gui.ingredient.IRecipeSlotTooltipCallback;
import mezz.jei.api.recipe.*;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.runtime.IJeiRuntime;
import mezz.jei.api.gui.IRecipeLayoutDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotView;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.Registry;
import net.minecraft.world.level.material.Fluid;
import java.io.*;
import java.util.*;

abstract class JeiExport implements IModPlugin {
    record Liquid(Fluid fluid, int millibuckets) {
        String id() { return Registry.FLUID.getKey(fluid).toString(); }
    }

    abstract Liquid liquid(Object value);

    @Override public ResourceLocation getPluginUid() {
        return new ResourceLocation("modklin_bridge","viewer");
    }

    @Override public void onRuntimeAvailable(IJeiRuntime runtime) {
        Job.viewer = (bridge,out,backgrounds) -> {
            IRecipeManager manager = runtime.getRecipeManager();
            for (IRecipeCategory<?> category : manager.createRecipeCategoryLookup().get().toList()) {
                try { export(manager,category,bridge,out,backgrounds); }
                catch (RuntimeException | LinkageError e) {
                    bridge.partial("categories",e.toString());
                    bridge.partial("recipes",e.toString());
                }
            }
        };
    }

    private <T> void export(IRecipeManager manager, IRecipeCategory<T> category, Bridge bridge,
                                   BufferedWriter out, List<Bridge.Category> backgrounds) throws IOException {
        var bg = category.getBackground();
        String id = category.getRecipeType().getUid().toString();
        int width = bg != null ? bg.getWidth() : (int)call(category,"getWidth");
        int height = bg != null ? bg.getHeight() : (int)call(category,"getHeight");
        Bridge.Category c = bridge.new Category("jei",id,category.getTitle().getString(),width,height);
        List<T> recipes = manager.createRecipeLookup(category.getRecipeType()).get().toList();
        if (bg != null) c.draw = () -> bg.draw(new PoseStack(),0,0);
        for (var entry : manager.createRecipeCatalystLookup(category.getRecipeType()).get().toList()) {
            Object catalyst = entry.getIngredient();
            if (catalyst instanceof ItemStack && !((ItemStack)catalyst).isEmpty()) {
                String item = Snapshot.item((ItemStack)catalyst);
                c.stations.add(Bridge.obj("kind","item","id",item));
                if (c.row.get("icon_item").isJsonNull()) c.row.addProperty("icon_item",item);
            } else {
                Liquid fluid = liquid(catalyst);
                if (fluid != null) c.stations.add(Bridge.obj("kind","fluid","id",fluid.id()));
            }
        }
        int index = 0;
        for (T recipe : recipes) {
            index++;
            try {
                String original = recipe instanceof Recipe ? ((Recipe<?>)recipe).getId().toString() : null;
                if (bridge.types.containsKey(original)) {
                    c.link(bridge.types.get(original));
                    if (c.row.getAsJsonArray("slots").size()>0 && bridge.types.get(original).startsWith("minecraft:")) continue;
                }
                var layout = manager.createRecipeLayoutDrawable(category,recipe,null);
                var view = slots(layout);
                if (c.row.getAsJsonArray("slots").size()==0) {
                    c.draw = () -> {
                        var pose = new PoseStack();
                        if (bg != null) {
                            bg.draw(pose,0,0);
                            try { category.draw(recipe,view,pose,-100,-100); }
                            catch (RuntimeException | LinkageError e) { bridge.partial("categories",id+": "+e); }
                        } else {
                            // New JEI categories draw frames and arrows as layout widgets.
                            // This layout belongs only to the export. Hide its ingredients.
                            layout.setPosition(0,0);
                            for (var slot : view.getSlotViews()) {
                                call(slot,"clearDisplayOverrides");
                                call(slot,"createDisplayOverrides");
                            }
                            layout.drawRecipe(pose,-100,-100);
                        }
                    };
                }
                JsonArray slots = new JsonArray();
                for (var slot : view.getSlotViews()) add(slots,slot);
                c.display(out,original,slots);
            } catch (RuntimeException | LinkageError e) {
                bridge.error(out,id+"/"+index,e);
            }
        }
        if (c.draw != null) backgrounds.add(c);
        else bridge.partial("categories",id+": no drawable layout");
    }

    // JEI 9 and Fabric 10.2 use a legacy wrapper. Later builds expose slots directly
    // and moved both concrete layout and slot classes to different packages.
    private static Object call(Object target, String method) {
        try {
            Class<?> api = target instanceof IRecipeCategory<?> ? IRecipeCategory.class : target.getClass();
            return api.getMethod(method).invoke(target);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("JEI "+method,e);
        }
    }

    private static IRecipeSlotsView slots(IRecipeLayoutDrawable layout) {
        try {
            var field = layout.getClass().getDeclaredField("recipeLayout");
            field.setAccessible(true);
            return (IRecipeSlotsView)call(call(field.get(layout),"getRecipeSlots"),"getView");
        } catch (NoSuchFieldException modern) {
            return (IRecipeSlotsView)call(layout,"getRecipeSlotsView");
        } catch (IllegalAccessException e) {
            throw new IllegalStateException("Unsupported JEI layout",e);
        }
    }

    private void add(JsonArray slots, IRecipeSlotView slot) {
        Object rect = call(slot,"getRect");
        Rect2i r = rect instanceof Rect2i nativeRect ? nativeRect :
                new Rect2i((int)call(rect,"getX"),(int)call(rect,"getY"),
                        (int)call(rect,"getWidth"),(int)call(rect,"getHeight"));
        if (slot.getRole() == RecipeIngredientRole.RENDER_ONLY) return;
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
                Liquid fluid = liquid(value);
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
            if (rect instanceof Rect2i) {
                try {
                    for (Object line : (List<?>)call(slot,"getTooltip"))
                        RecipeOutputs.tooltip(row,((Component)line).getString());
                } catch (RuntimeException | LinkageError ignored) { }
                return;
            }
            // JEI 9 and Fabric 10.2 expose callbacks for registration only.
            try {
                var field = slot.getClass().getDeclaredField("tooltipCallbacks");
                field.setAccessible(true);
                List<Component> lines = new ArrayList<>();
                lines.add(new net.minecraft.network.chat.TextComponent(""));
                for (Object callback : (List<?>)field.get(slot)) {
                    try { ((IRecipeSlotTooltipCallback)callback).onTooltip(slot,lines); }
                    catch (RuntimeException | LinkageError ignored) { }
                }
                for (Component line : lines) RecipeOutputs.tooltip(row,line.getString());
            } catch (ReflectiveOperationException | RuntimeException ignored) { }
        }
    }
}
