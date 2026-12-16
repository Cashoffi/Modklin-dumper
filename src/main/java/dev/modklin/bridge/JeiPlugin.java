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
import java.nio.file.Path;
import java.util.*;

@JEIPlugin
public final class JeiPlugin implements IModPlugin {
    @Override
    public void onRuntimeAvailable(IJeiRuntime runtime) {
        RenderJob.categories = () -> {
            IRecipeRegistry registry = runtime.getRecipeRegistry();
            List<RenderJob.Category> tasks = new ArrayList<>();
            for (IRecipeCategory<?> category : registry.getRecipeCategories()) {
                tasks.add((rows, capture, dir, index) -> export(registry, category, rows, capture, dir, index));
            }
            return tasks;
        };
    }

    private static <T extends IRecipeWrapper> void export(IRecipeRegistry registry, IRecipeCategory<T> category,
            JsonArray rows, Capture capture, Path dir, int index) throws Exception {
        String id = category.getUid();
        JsonObject row = Bridge.category(id, category.getTitle(), 0, 0);
        rows.add(row);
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
        List<T> wrappers = registry.getRecipeWrappers(category);
        if (!wrappers.isEmpty()) {
            // JEI 4 requires a valid focus even for a layout without a search filter.
            IRecipeLayout layout = registry.createRecipeLayoutDrawable(category, wrappers.get(0),
                    registry.createFocus(IFocus.Mode.INPUT, new ItemStack(Blocks.CRAFTING_TABLE)));
            JsonArray slots = row.getAsJsonArray("slots");
            slots(slots, layout.getItemStacks(), "item");
            slots(slots, layout.getFluidStacks(), "fluid");
        }
        String path = "backgrounds/" + index + "_" + id.replaceAll("[^A-Za-z0-9._-]", "_") + ".png";
        Minecraft mc = Minecraft.getMinecraft();
        capture.save(dir.resolve(path), w, h, 2, () -> {
            bg.draw(mc, 0, 0);
            category.drawExtras(mc);
        });
        row.addProperty("background_png", path);
    }

    private static void slots(JsonArray slots, IGuiIngredientGroup<?> group, String kind)
            throws ReflectiveOperationException {
        for (Map.Entry<Integer, ? extends IGuiIngredient<?>> entry : new TreeMap<>(group.getGuiIngredients()).entrySet()) {
            IGuiIngredient<?> slot = entry.getValue();
            // The public JEI 4 interface omits geometry. GuiIngredient exposes it in both 4.16 and 4.24.
            Rectangle r = (Rectangle) slot.getClass().getMethod("getRect").invoke(slot);
            slots.add(Bridge.obj("kind", kind, "index", entry.getKey(), "role", slot.isInput() ? "input" : "output",
                    "x", r.x, "y", r.y, "width", r.width, "height", r.height));
        }
    }
}
