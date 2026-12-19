package dev.modklin.bridge.mixin;

import dev.modklin.bridge.CaptureScope;
import java.lang.reflect.Method;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(targets = "mezz.jei.library.gui.ingredients.RecipeSlot", remap = false)
public abstract class RecipeSlotMixin {
    private static volatile Method modklin$getRoleMethod;

    private static boolean modklin$isRenderOnly(Object slot) {
        try {
            Method method = modklin$getRoleMethod;
            if (method == null) {
                method = slot.getClass().getMethod("getRole");
                modklin$getRoleMethod = method;
            }
            Object role = method.invoke(slot);
            return role instanceof Enum<?> e && "RENDER_ONLY".equals(e.name());
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
    }

    @Inject(
        method = "drawIngredient(Lnet/minecraft/client/gui/GuiGraphics;Lmezz/jei/api/ingredients/ITypedIngredient;II)V",
        at = @At("HEAD"),
        cancellable = true,
        require = 0,
        remap = false
    )
    private void modklin$suppressSlotIngredient(CallbackInfo ci) {
        if (CaptureScope.suppressSlots() && !modklin$isRenderOnly(this)) {
            CaptureScope.recordHit();
            ci.cancel();
        }
    }
}
