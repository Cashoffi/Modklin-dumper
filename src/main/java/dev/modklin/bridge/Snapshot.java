package dev.modklin.bridge;

import com.google.gson.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.I18n;
import net.minecraft.creativetab.CreativeTabs;
import net.minecraft.item.*;
import net.minecraft.util.*;
import net.minecraft.world.storage.loot.LootTableList;
import net.minecraftforge.common.ForgeVersion;
import net.minecraftforge.fluids.FluidRegistry;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fml.common.Loader;
import net.minecraftforge.fml.common.registry.ForgeRegistries;
import net.minecraftforge.oredict.OreDictionary;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import static dev.modklin.bridge.Bridge.obj;

final class Snapshot {
    final JsonObject manifest;
    final MachineRecipes machines;
    final JsonArray registries = new JsonArray(), names = new JsonArray(), tabs = new JsonArray();
    private final String language;

    Snapshot(Minecraft mc) {
        language = mc.getLanguageManager().getCurrentLanguage().getLanguageCode();
        Map<String, String> mods = new TreeMap<>();
        Loader.instance().getActiveModList().forEach(m -> mods.put(m.getModId(), m.getVersion()));
        manifest = Bridge.manifest(UUID.randomUUID().toString(), ForgeVersion.getVersion(),
                mc.isIntegratedServerRunning(), mods);
        machines = new MachineRecipes(manifest);
    }

    private void incomplete(String section, String reason) {
        JsonObject cap = manifest.getAsJsonObject("capabilities").getAsJsonObject(section);
        cap.addProperty("status", "partial");
        if (!cap.has("reason")) cap.addProperty("reason", reason);
    }

    static JsonObject stack(ItemStack value) {
        if (value.isEmpty()) throw new IllegalArgumentException("Empty stack");
        ResourceLocation id = Objects.requireNonNull(value.getItem().getRegistryName());
        JsonObject row = Bridge.stack(id.toString(), value.getMetadata(), value.getCount());
        if (value.hasTagCompound()) row.addProperty("nbt", value.getTagCompound().toString());
        return row;
    }

    private void items() {
        Set<String> seen = new HashSet<>();
        for (Item item : ForgeRegistries.ITEMS) {
            if (item == net.minecraft.init.Items.AIR) {
                registries.add(obj("kind", "item", "id", "minecraft:air", "legacy_meta", 0));
                continue;
            }
            NonNullList<ItemStack> variants = NonNullList.create();
            try {
                item.getSubItems(CreativeTabs.SEARCH, variants);
            } catch (RuntimeException | LinkageError e) {
                incomplete("registries", "Subitems: " + item.getRegistryName());
            }
            if (variants.isEmpty()) variants.add(new ItemStack(item));
            for (ItemStack value : variants) {
                if (value.isEmpty()) continue;
                JsonObject row = stack(value);
                if (!seen.add(row.toString())) continue;
                row.addProperty("kind", "item");
                registries.add(row);
                try {
                    names.add(obj("kind", "item", "id", row.get("id"), "legacy_meta", value.getMetadata(),
                            "language", language, "name", value.getDisplayName()));
                } catch (RuntimeException | LinkageError e) {
                    incomplete("names", "Display name: " + row.get("id"));
                }
            }
        }
    }

    private void creativeTabs() {
        for (CreativeTabs tab : CreativeTabs.CREATIVE_TAB_ARRAY) {
            if (tab == null) continue;
            try {
                NonNullList<ItemStack> contents = NonNullList.create();
                tab.displayAllRelevantItems(contents);
                JsonArray entries = new JsonArray();
                for (ItemStack value : contents) if (!value.isEmpty()) entries.add(stack(value));
                tabs.add(obj("id", tab.getTabLabel(), "name",
                        net.minecraft.client.resources.I18n.format(tab.getTranslationKey()), "entries", entries));
            } catch (RuntimeException | LinkageError e) {
                incomplete("creative_tabs", e.toString());
            }
        }
    }

    private void register(String kind, Object key, java.util.function.Supplier<String> display) {
        String id = key.toString();
        JsonObject row = obj("kind", kind, "id", id);
        if ("fluid".equals(kind)) row.addProperty("id_kind", "legacy_fluid_registry");
        registries.add(row);
        try {
            names.add(obj("kind", kind, "id", id, "language", language, "name", display.get()));
        } catch (RuntimeException | LinkageError e) {
            incomplete("names", "Display name: " + id);
        }
    }

    void write(Path dir) throws IOException {
        items();
        ForgeRegistries.BLOCKS.forEach(b -> register("block", b.getRegistryName(), b::getLocalizedName));
        ForgeRegistries.ENTITIES.forEach(e -> register("entity", e.getRegistryName(),
                () -> I18n.format("entity." + e.getName() + ".name")));
        ForgeRegistries.BIOMES.forEach(b -> register("biome", b.getRegistryName(), b::getBiomeName));
        FluidRegistry.getRegisteredFluids().forEach((id, fluid) -> register("fluid", id,
                () -> fluid.getLocalizedName(new FluidStack(fluid, 1000))));
        creativeTabs();
        Publisher.json(dir, "registries.json", registries);
        Publisher.json(dir, "names.json", names);
        Publisher.json(dir, "creative_tabs.json", tabs);

        JsonArray tags = new JsonArray();
        Recipes recipes = new Recipes();
        for (String name : OreDictionary.getOreNames()) {
            List<ItemStack> ores = OreDictionary.getOres(name);
            recipes.oreNames.put(ores, name);
            JsonArray entries = new JsonArray();
            for (ItemStack ore : ores) if (!ore.isEmpty()) entries.add(stack(ore));
            machines.registerOre(name, entries);
            tags.add(Bridge.ore(name, entries));
        }
        Publisher.json(dir, "tags.json", tags);
        if (!recipes.write(dir.resolve("recipes.ndjson"))) {
            incomplete("recipes", "Some recipes could not be represented. See individual records.");
        }
        try (BufferedWriter out = Files.newBufferedWriter(dir.resolve("loot_tables.ndjson"))) {
            for (ResourceLocation id : LootTableList.getAll()) {
                out.write(obj("id", id.toString()).toString());
                out.newLine();
            }
        }
    }
}
