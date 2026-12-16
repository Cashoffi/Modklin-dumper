package dev.modklin.bridge;

import mezz.jei.api.fabric.ingredients.fluids.IJeiFluidIngredient;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;

// Instantiated by JEI through the jei_mod_plugin entrypoint only.
public final class JeiViewer extends JeiExport {
    @Override Liquid liquid(Object value) {
        if (!(value instanceof IJeiFluidIngredient stack) || stack.getAmount() <= 0) return null;
        long mb = stack.getAmount() / (FluidConstants.BUCKET / 1000);
        return new Liquid(stack.getFluid(),(int)Math.max(1,Math.min(Integer.MAX_VALUE,mb)));
    }
}
