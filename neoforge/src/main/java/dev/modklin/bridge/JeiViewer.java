package dev.modklin.bridge;

import mezz.jei.api.JeiPlugin;
import net.neoforged.neoforge.fluids.FluidStack;

@JeiPlugin
public final class JeiViewer extends JeiExport {
    @Override Liquid liquid(Object value, String category) {
        return value instanceof FluidStack stack && !stack.isEmpty()
                ? new Liquid(stack.getFluid(),stack.getAmount()) : null;
    }
}
