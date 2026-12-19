package dev.modklin.bridge.mixin;

import dev.modklin.bridge.CaptureScope;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "mezz.jei.library.gui.ingredients.RecipeSlot", remap = false)
public abstract class RecipeSlotMixin {
    @Inject(
        method = "drawIngredient(Lnet/minecraft/client/gui/GuiGraphics;Lmezz/jei/api/ingredients/ITypedIngredient;II)V",
        at = @At("HEAD"),
        cancellable = true,
        require = 0,
        remap = false
    )
    private void modklin$suppressSlotIngredient(CallbackInfo ci) {
        if (CaptureScope.suppressSlots()) {
            CaptureScope.recordHit();
            ci.cancel();
        }
    }
}
