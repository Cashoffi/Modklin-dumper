package dev.modklin.bridge;

import mezz.jei.api.fabric.ingredients.fluids.IJeiFluidIngredient;

// Instantiated by JEI through the jei_mod_plugin entrypoint only.
public final class JeiViewer extends JeiExport {
    @Override Liquid liquid(Object value, String category) {
        if (!(value instanceof IJeiFluidIngredient stack) || stack.getAmount() <= 0) return null;
        return new Liquid(stack.getFluidVariant().getFluid(),FluidAmounts.jeiFabric(stack.getAmount(),category,Job.mods.get("create")));
    }
}
