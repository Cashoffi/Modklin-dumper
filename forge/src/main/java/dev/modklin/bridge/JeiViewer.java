package dev.modklin.bridge;

import com.google.gson.JsonArray;
import com.mojang.blaze3d.vertex.PoseStack;
import mezz.jei.api.*;
import mezz.jei.api.gui.ingredient.IRecipeSlotTooltipCallback;
import mezz.jei.api.recipe.*;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.runtime.IJeiRuntime;
import mezz.jei.gui.recipes.RecipeLayout;
import mezz.jei.gui.ingredients.RecipeSlot;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.Registry;
import net.minecraftforge.fluids.FluidStack;
import java.io.*;
import java.util.*;

@JeiPlugin
public final class JeiViewer implements IModPlugin {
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

    private static <T> void export(IRecipeManager manager, IRecipeCategory<T> category, Bridge bridge,
                                   BufferedWriter out, List<Bridge.Category> backgrounds) throws IOException {
        var bg = category.getBackground();
        String id = category.getUid().toString();
        Bridge.Category c = bridge.new Category("jei",id,category.getTitle().getString(),bg.getWidth(),bg.getHeight());
        List<T> recipes = manager.createRecipeLookup(category.getRecipeType()).get().toList();
        T first = recipes.isEmpty() ? null : recipes.get(0);
        c.draw = () -> {
            PoseStack pose = new PoseStack();
            bg.draw(pose,0,0);
            if (first != null) {
                try {
                    var layout = layout(manager,category,first);
                    category.draw(first,layout.getRecipeSlots().getView(),pose,-100,-100);
                }
                catch (RuntimeException | LinkageError e) { bridge.partial("categories",id+": "+e); }
            }
        };
        backgrounds.add(c);
        for (Object catalyst : manager.getRecipeCatalysts(category,false)) {
            if (catalyst instanceof ItemStack && !((ItemStack)catalyst).isEmpty()) {
                String item = Snapshot.item((ItemStack)catalyst);
                c.stations.add(Bridge.obj("kind","item","id",item));
                if (c.row.get("icon_item").isJsonNull()) c.row.addProperty("icon_item",item);
            } else if (catalyst instanceof FluidStack) {
                c.stations.add(Bridge.obj("kind","fluid","id",Registry.FLUID.getKey(((FluidStack)catalyst).getFluid()).toString()));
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
                var view = layout(manager,category,recipe);
                JsonArray slots = new JsonArray();
                for (RecipeSlot slot : view.getRecipeSlots().getSlots()) add(slots,slot);
                c.display(out,original,slots);
            } catch (RuntimeException | LinkageError e) {
                bridge.error(out,id+"/"+index,e);
            }
        }
    }

    // JEI 9 returns a legacy wrapper even for categories using the new builder.
    private static <T> RecipeLayout<?> layout(IRecipeManager manager, IRecipeCategory<T> category, T recipe) {
        var wrapper = manager.createRecipeLayoutDrawable(category,recipe,null);
        try {
            var field = wrapper.getClass().getDeclaredField("recipeLayout");
            field.setAccessible(true);
            return (RecipeLayout<?>)field.get(wrapper);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Unsupported JEI layout",e);
        }
    }

    private static void add(JsonArray slots, RecipeSlot slot) {
        var r = slot.getRect();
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
            } else if (value instanceof FluidStack fluid && !fluid.isEmpty()) {
                kind = "fluid";
                entries.add(Registry.FLUID.getKey(fluid.getFluid()).toString());
                count = fluid.getAmount();
            }
        }
        int pad = r.getWidth()==16 && r.getHeight()==16 ? 1 : 0;
        var row = Bridge.slot(kind,input,slots.size(),r.getX()-pad,r.getY()-pad,
                r.getWidth()+2*pad,r.getHeight()+2*pad,entries,count);
        slots.add(row);
        if (!input && !entries.isEmpty()) {
            // JEI 9 exposes callbacks for registration only.
            try {
                var field = RecipeSlot.class.getDeclaredField("tooltipCallbacks");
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
