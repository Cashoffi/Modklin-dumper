package dev.modklin.bridge;

import com.google.gson.JsonObject;
import net.minecraft.core.Registry;
import net.minecraft.network.chat.Component;

// Keep Mekanism types out of class signatures on clients without the mod.
final class Chemicals {
    @SuppressWarnings("unchecked")
    static Registry<Object> registry() throws ReflectiveOperationException {
        return (Registry<Object>)Class.forName("mekanism.api.MekanismAPI").getField("CHEMICAL_REGISTRY").get(null);
    }

    static void describe(Object value, JsonObject row) {
        try {
            Class<?> type = Class.forName("mekanism.api.chemical.Chemical");
            row.addProperty("name",((Component)type.getMethod("getTextComponent").invoke(value)).getString());
            row.addProperty("tint",(Integer)type.getMethod("getTint").invoke(value));
            row.addProperty("texture",type.getMethod("getIcon").invoke(value).toString());
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    static String id(Object value) {
        if (value == null || !Job.mods.containsKey("mekanism")) return null;
        try {
            if (value instanceof net.minecraft.core.Holder<?> holder) value = holder.value();
            Class<?> stack = Class.forName("mekanism.api.chemical.ChemicalStack");
            if (stack.isInstance(value)) value = stack.getMethod("getChemical").invoke(value);
            if (!Class.forName("mekanism.api.chemical.Chemical").isInstance(value)) return null;
            return registry().getResourceKey(value).map(k -> k.location().toString()).orElse(null);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            return null;
        }
    }
}
