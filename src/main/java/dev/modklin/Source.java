package dev.modklin;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.*;
import net.minecraft.world.item.ItemStack;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.client.gui.GuiGraphics;

interface Source {
    record Category(String id, Supplier<Layout> load) {}
    record Layout(String title, int width, int height, String icon, List<String> stations,
                  List<Supplier<Card>> recipes) {}
    record Card(ResourceLocation id, ResourceLocation backing, int width, int height, List<Slot> slots, Consumer<GuiGraphics> draw) {}
    record Variant(String id, long count, JsonElement components, String components_error, String raw_type) {
        static Variant item(ItemStack stack) {
            return of(BuiltInRegistries.ITEM.getKey(stack.getItem()), stack.getCount(), stack.getComponentsPatch(), null);
        }

        static Variant of(ResourceLocation id, long count, DataComponentPatch patch, String type) {
            if (patch.isEmpty()) return new Variant(id.toString(), count, null, null, type);
            try {
                var ops = RegistryOps.create(JsonOps.INSTANCE, Minecraft.getInstance().level.registryAccess());
                var json = DataComponentPatch.CODEC.encodeStart(ops, patch).getOrThrow();
                return new Variant(id.toString(), count, json, null, type);
            } catch (Exception | LinkageError e) {
                return new Variant(id.toString(), count, null, e.toString(), type);
            }
        }
    }

    record Slot(int x, int y, int width, int height, String role, String kind,
                List<String> entries, long count, double chance, String raw_type, List<Variant> variants) {
        static Slot create(int x, int y, int width, int height, String role, List<Variant> values,
                           String tag, long count, double chance) {
            var types = values.stream().map(Variant::raw_type).distinct().toList();
            String type = types.size() == 1 ? types.getFirst() : "mixed";
            String kind = type == null ? "item" : type.equals("fluid") ? "fluid" : "other";
            if (tag != null && !kind.equals("other")) kind += "_tag";
            var entries = tag == null ? values.stream().map(Variant::id).distinct().toList() : List.of(tag);
            return new Slot(x, y, width, height, role, kind, entries, count, chance,
                kind.equals("other") ? type : null, values.stream().distinct().toList());
        }

        public Slot {
            chance = Double.isFinite(chance) ? Math.clamp(chance, 0, 1) : 1;
        }
    }
}
