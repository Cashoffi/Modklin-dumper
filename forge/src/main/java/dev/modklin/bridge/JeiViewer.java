package dev.modklin.bridge;

import com.google.gson.JsonArray;
import com.mojang.blaze3d.matrix.MatrixStack;
import mezz.jei.api.*;
import mezz.jei.api.gui.IRecipeLayout;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.*;
import mezz.jei.api.recipe.*;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.renderer.Rectangle2d;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.crafting.IRecipe;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.registry.Registry;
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
            for (IRecipeCategory<?> category : manager.getRecipeCategories()) {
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
        IDrawable bg = category.getBackground();
        String id = category.getUid().toString();
        Bridge.Category c = bridge.new Category("jei",id,category.getTitle(),bg.getWidth(),bg.getHeight());
        List<T> recipes = manager.getRecipes(category);
        T first = recipes.isEmpty() ? null : recipes.get(0);
        c.draw = () -> {
            MatrixStack pose = new MatrixStack();
            bg.draw(pose,0,0);
            if (first != null) {
                try { category.draw(first,pose,0,0); }
                catch (RuntimeException | LinkageError e) { bridge.partial("categories",id+": "+e); }
            }
        };
        backgrounds.add(c);
        for (Object catalyst : manager.getRecipeCatalysts(category)) {
            if (catalyst instanceof ItemStack && !((ItemStack)catalyst).isEmpty()) {
                String item = Snapshot.item((ItemStack)catalyst);
                c.stations.add(Bridge.obj("kind","item","id",item));
                if (c.row.get("icon_item").isJsonNull()) c.row.addProperty("icon_item",item);
            } else if (catalyst instanceof FluidStack) {
                c.stations.add(Bridge.obj("kind","fluid","id",Registry.FLUID.getKey(((FluidStack)catalyst).getFluid()).toString()));
            }
        }
        IFocus<ItemStack> focus = manager.createFocus(IFocus.Mode.INPUT,new ItemStack(Items.CRAFTING_TABLE));
        int index = 0;
        for (T recipe : recipes) {
            index++;
            try {
                String original = recipe instanceof IRecipe ? ((IRecipe<?>)recipe).getId().toString() : null;
                if (bridge.types.containsKey(original)) {
                    c.link(bridge.types.get(original));
                    if (c.row.getAsJsonArray("slots").size()>0 && bridge.types.get(original).startsWith("minecraft:")) continue;
                }
                IRecipeLayout view = manager.createRecipeLayoutDrawable(category,recipe,focus);
                JsonArray slots = new JsonArray();
                slots(slots,view.getItemStacks(),"item");
                slots(slots,view.getFluidStacks(),"fluid");
                c.display(out,original,slots);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                bridge.error(out,id+"/"+index,e);
            }
        }
    }

    private static void slots(JsonArray slots, IGuiIngredientGroup<?> group, String kind)
            throws ReflectiveOperationException {
        for (Map.Entry<Integer,? extends IGuiIngredient<?>> entry : new TreeMap<>(group.getGuiIngredients()).entrySet()) {
            IGuiIngredient<?> slot = entry.getValue();
            Rectangle2d r = (Rectangle2d)slot.getClass().getMethod("getRect").invoke(slot);
            List<String> entries = new ArrayList<>();
            int count = 1;
            for (Object value : slot.getAllIngredients()) {
                if (value instanceof ItemStack) {
                    ItemStack stack = (ItemStack)value;
                    if (stack.isEmpty()) continue;
                    entries.add(Snapshot.item(stack));
                    count = stack.getCount();
                } else if (value instanceof FluidStack) {
                    FluidStack fluid = (FluidStack)value;
                    if (fluid.isEmpty()) continue;
                    entries.add(Registry.FLUID.getKey(fluid.getFluid()).toString());
                    count = fluid.getAmount();
                }
            }
            slots.add(Bridge.slot(kind,slot.isInput(),entry.getKey(),r.getX(),r.getY(),r.getWidth(),r.getHeight(),entries,count));
        }
    }
}
