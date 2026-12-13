package dev.modklin;

import java.util.*;
import java.util.function.Supplier;
import mezz.jei.api.*;
import mezz.jei.api.gui.ingredient.IRecipeSlotDrawable;
import mezz.jei.api.gui.widgets.ISlottedRecipeWidget;
import mezz.jei.api.ingredients.ITypedIngredient;
import net.minecraft.client.gui.navigation.ScreenPosition;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;

@JeiPlugin
public final class JeiSource implements IModPlugin, Source {
    private static volatile IJeiRuntime runtime;

    public ResourceLocation getPluginUid() {
        return ResourceLocation.fromNamespaceAndPath("modklin_bridge", "jei");
    }

    public void onRuntimeAvailable(IJeiRuntime value) { runtime = value; }
    public void onRuntimeUnavailable() { runtime = null; }

    static List<Category> categories() {
        var api = runtime;
        if (api == null) throw new IllegalStateException("JEI ещё не готов");
        var result = new ArrayList<Category>();
        api.getRecipeManager().createRecipeCategoryLookup().includeHidden().get().forEach(c ->
            result.add(new Category(c.getRecipeType().getUid().toString(), () -> layout(api, c))));
        return result;
    }

    private static String item(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    private static <T> Variant custom(IJeiRuntime api, ITypedIngredient<T> typed) {
        var value = typed.getIngredient();
        String type = value.getClass().getName();
        try {
            var helper = api.getIngredientManager().getIngredientHelper(typed.getType());
            return new Variant(helper.getResourceLocation(value).toString(), helper.getAmount(value), null, null, type);
        } catch (Exception | LinkageError ignored) {
            return new Variant(type, 1, null, null, type);
        }
    }

    // IDrawable has no public stack accessor. Only inspect JEI's standard ingredient icon.
    private static String icon(IRecipeCategory<?> category) {
        try {
            var drawable = category.getIcon();
            if (drawable == null || !drawable.getClass().getSimpleName().equals("DrawableIngredient")) return null;
            var field = drawable.getClass().getDeclaredField("typedIngredient");
            if (field.trySetAccessible() && field.get(drawable) instanceof ITypedIngredient<?> typed
                && typed.getIngredient() instanceof ItemStack stack) return item(stack);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // An icon is optional and its implementation varies by JEI version.
        }
        return null;
    }

    @SuppressWarnings("removal") // JEI 19 still exposes slot dimensions only via getRect().
    private static <T> Layout layout(IJeiRuntime api, IRecipeCategory<T> category) {
        var manager = api.getRecipeManager();
        var type = category.getRecipeType();
        var stations = manager.createRecipeCatalystLookup(type).includeHidden().getItemStack()
            .map(JeiSource::item).distinct().toList();
        var recipes = new ArrayList<Supplier<Card>>();
        var focus = api.getJeiHelpers().getFocusFactory().getEmptyFocusGroup();
        manager.createRecipeLookup(type).includeHidden().get().forEach(recipe -> recipes.add(() -> {
            var layout = manager.createRecipeLayoutDrawable(category, recipe, focus).orElseThrow();
            layout.setPosition(0, 0);
            var offsets = new IdentityHashMap<IRecipeSlotDrawable, ScreenPosition>();
            List<mezz.jei.api.gui.widgets.IRecipeWidget> widgets;
            try {
                widgets = layout.getWidgets();
            } catch (NoSuchMethodError olderJei) {
                widgets = List.of();
            }
            for (var widget : widgets) {
                if (!(widget instanceof ISlottedRecipeWidget grid)) continue;
                var area = grid.getScreenRectangle();
                if (area == null) continue;
                // Hit testing also positions lazy slots in JEI scroll grids.
                for (int y = 0; y < Math.min(area.height(), category.getHeight()); y += 6) {
                    for (int x = 0; x < Math.min(area.width(), category.getWidth()); x += 6) {
                        grid.getSlotUnderMouse(x, y).ifPresent(hit -> offsets.put(hit.slot(), hit.offset()));
                    }
                }
            }
            var slots = new ArrayList<Slot>();
            var views = layout.getRecipeSlotsView().getSlotViews();
            for (var view : views) {
                if (!(view instanceof IRecipeSlotDrawable slot)) continue;
                var rect = slot.getRect();
                var values = new ArrayList<Variant>();
                for (var typed : view.getAllIngredients().toList()) {
                    if (typed == null) continue;
                    if (typed.getIngredient() instanceof ItemStack stack) {
                        if (!stack.isEmpty()) values.add(Variant.item(stack));
                    } else if (typed.getIngredient() instanceof FluidStack fluid) {
                        if (!fluid.isEmpty()) values.add(Variant.of(BuiltInRegistries.FLUID.getKey(fluid.getFluid()),
                            fluid.getAmount(), fluid.getComponentsPatch(), "fluid"));
                    } else values.add(custom(api, typed));
                }
                if (values.isEmpty()) continue;
                Optional<? extends net.minecraft.tags.TagKey<?>> tag;
                try {
                    tag = view.getTagKey();
                } catch (NoSuchMethodError olderJei) {
                    tag = Optional.empty();
                }
                String role = switch (view.getRole()) {
                    case OUTPUT -> "output";
                    case CATALYST -> "catalyst";
                    default -> "input";
                };
                var offset = offsets.getOrDefault(slot, new ScreenPosition(0, 0));
                slots.add(Slot.create(rect.getX() + offset.x(), rect.getY() + offset.y(), rect.getWidth(), rect.getHeight(),
                    role, values, tag.map(k -> "#" + k.location()).orElse(null), values.getFirst().count(), 1));
            }
            return new Card(category.getRegistryName(recipe),
                recipe instanceof net.minecraft.world.item.crafting.RecipeHolder<?> h ? h.id() : null,
                category.getWidth(), category.getHeight(), slots, g -> {
                    for (var view : views) {
                        if (view instanceof IRecipeSlotDrawable slot) {
                            slot.clearDisplayOverrides();
                            slot.createDisplayOverrides();
                        }
                    }
                    layout.drawRecipe(g, -1000, -1000);
                });
        }));
        return new Layout(category.getTitle().getString(), category.getWidth(), category.getHeight(),
            icon(category), stations, recipes);
    }
}

