package dev.modklin.bridge;

import com.google.gson.*;
import mezz.jei.api.*;
import mezz.jei.api.gui.*;
import mezz.jei.api.recipe.*;
import net.minecraft.client.Minecraft;
import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;

import java.awt.Rectangle;
import java.lang.reflect.Field;
import java.io.*;
import java.nio.file.*;
import java.util.*;

@JEIPlugin
public final class JeiPlugin implements IModPlugin {
    @Override
    public void onRuntimeAvailable(IJeiRuntime runtime) {
        RenderJob.categories = () -> {
            IRecipeRegistry registry = runtime.getRecipeRegistry();
            List<RenderJob.Category> tasks = new ArrayList<>();
            for (IRecipeCategory<?> category : registry.getRecipeCategories()) {
                tasks.add((rows, capture, dir, index, machines) ->
                        export(registry, category, rows, capture, dir, index, machines));
            }
            return tasks;
        };
    }

    private static <T extends IRecipeWrapper> void export(IRecipeRegistry registry, IRecipeCategory<T> category,
            JsonArray rows, Capture capture, Path dir, int index, MachineRecipes machines) throws Exception {
        String id = category.getUid();
        JsonObject row = Bridge.category(id, category.getTitle(), 0, 0);
        rows.add(row);
        try {
            recipes(registry, category, row, dir, machines);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (RuntimeException | LinkageError e) {
            machines.partial("Cannot read JEI category " + id + ": " + e);
            throw e;
        }
        IDrawable bg = category.getBackground();
        int w = bg.getWidth(), h = bg.getHeight();
        row.addProperty("width", w);
        row.addProperty("height", h);
        for (Object catalyst : registry.getRecipeCatalysts(category)) {
            if (catalyst instanceof ItemStack && !((ItemStack) catalyst).isEmpty()) {
                row.getAsJsonArray("workstations").add(Snapshot.stack((ItemStack) catalyst));
            } else if (catalyst instanceof FluidStack) {
                FluidStack fluid = (FluidStack) catalyst;
                row.getAsJsonArray("workstations").add(Bridge.obj("kind", "fluid", "id", fluid.getFluid().getName()));
            }
        }
        try {
            IDrawable icon = category.getIcon();
            if (icon != null) {
                Field field = icon.getClass().getDeclaredField("ingredient");
                field.setAccessible(true);
                Object item = field.get(icon);
                if (item instanceof ItemStack) row.add("icon_item", Snapshot.stack((ItemStack) item));
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            // Texture-only drawables have no corresponding item.
        }
        String path = "backgrounds/" + index + "_" + id.replaceAll("[^A-Za-z0-9._-]", "_") + ".png";
        Minecraft mc = Minecraft.getMinecraft();
        capture.save(dir.resolve(path), w, h, 2, () -> {
            bg.draw(mc, 0, 0);
            category.drawExtras(mc);
        });
        row.addProperty("background_png", path);
    }

    private static <T extends IRecipeWrapper> void recipes(IRecipeRegistry registry, IRecipeCategory<T> category,
            JsonObject row, Path dir, MachineRecipes machines) throws Exception {
        String id = category.getUid();
        // The one-argument overload lists all wrappers without filtering by a particular stack.
        List<T> wrappers = registry.getRecipeWrappers(category);
        if (wrappers.isEmpty()) return;
        IFocus<ItemStack> focus = registry.createFocus(IFocus.Mode.INPUT, new ItemStack(Blocks.CRAFTING_TABLE));
        if ("minecraft.crafting".equals(id) || "minecraft.smelting".equals(id)) {
            layout(registry.createRecipeLayoutDrawable(category, wrappers.get(0), focus), row, null);
            return;
        }
        try (BufferedWriter out = Files.newBufferedWriter(dir.resolve("recipes.ndjson"), StandardOpenOption.APPEND)) {
            for (int i = 0; i < wrappers.size(); i++) {
                int index = i;
                machines.write(out, id, index, recipe -> {
                    IRecipeLayout view = registry.createRecipeLayoutDrawable(category, wrappers.get(index), focus);
                    layout(Objects.requireNonNull(view, "JEI layout unavailable"), row, recipe);
                });
            }
        }
    }

    private static void layout(IRecipeLayout view, JsonObject row, MachineRecipes.Recipe recipe)
            throws ReflectiveOperationException {
        JsonArray template = row.getAsJsonArray("slots").size() == 0 ? new JsonArray() : null;
        slots(template, view.getItemStacks(), "item", recipe);
        slots(template, view.getFluidStacks(), "fluid", recipe);
        if (template != null && (recipe == null || (recipe.inputs.size() > 0 && recipe.outputs.size() > 0)))
            row.add("slots", template);
    }

    private static void slots(JsonArray template, IGuiIngredientGroup<?> group, String kind,
            MachineRecipes.Recipe recipe) throws ReflectiveOperationException {
        for (Map.Entry<Integer, ? extends IGuiIngredient<?>> entry : new TreeMap<>(group.getGuiIngredients()).entrySet()) {
            IGuiIngredient<?> slot = entry.getValue();
            // The public JEI 4 interface omits geometry. GuiIngredient exposes it in both 4.16 and 4.24.
            Rectangle r = (Rectangle) slot.getClass().getMethod("getRect").invoke(slot);
            JsonObject pos = Bridge.obj("kind", kind, "index", entry.getKey(), "role", slot.isInput() ? "input" : "output",
                    "x", r.x, "y", r.y, "width", r.width, "height", r.height);
            if (template != null) template.add(pos);
            if (recipe == null) continue;
            JsonArray choices = new JsonArray();
            for (Object value : slot.getAllIngredients()) {
                if (value instanceof ItemStack) {
                    ItemStack stack = (ItemStack) value;
                    if (!stack.isEmpty()) choices.add(Snapshot.stack(stack));
                } else if (value instanceof FluidStack) {
                    FluidStack fluid = (FluidStack) value;
                    JsonObject stack = Bridge.obj("id", fluid.getFluid().getName(), "count", fluid.amount,
                            "amount", fluid.amount);
                    if (fluid.tag != null) stack.addProperty("nbt", fluid.tag.toString());
                    choices.add(stack);
                } else throw new IllegalArgumentException("Invalid JEI " + kind + " ingredient");
            }
            recipe.add(pos, choices);
        }
    }
}
