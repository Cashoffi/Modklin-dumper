package dev.modklin.bridge;

import com.google.gson.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.crafting.RecipeHolder;
import com.mojang.serialization.JsonOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.SmithingRecipe;

import java.io.*;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import static dev.modklin.bridge.Bridge.obj;

final class Snapshot {
    final Bridge bridge;
    final Path dir;
    final JsonArray registry = new JsonArray();

    Snapshot(Bridge bridge, Path dir) {
        this.bridge = bridge;
        this.dir = dir;
    }

    static String item(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    static final class Variants {
        private final JsonArray rows = new JsonArray();
        private boolean detailed;

        void add(Bridge bridge, ItemStack stack) {
            var row = obj("id",item(stack),"count",stack.getCount());
            var patch = stack.getComponentsPatch();
            if (!patch.isEmpty()) {
                detailed = true;
                try {
                    var ops = Minecraft.getInstance().level.registryAccess().createSerializationContext(JsonOps.INSTANCE);
                    row.add("components",net.minecraft.core.component.DataComponentPatch.CODEC.encodeStart(ops,patch).getOrThrow());
                } catch (RuntimeException | LinkageError e) {
                    row.addProperty("components_error",e.toString());
                    bridge.warn("Item components "+item(stack)+": "+e);
                }
            }
            rows.add(row);
        }

        JsonObject attach(JsonObject slot) {
            if (slot != null && detailed) slot.add("variants",rows);
            return slot;
        }
    }

    void client(Minecraft mc) throws IOException {
        JsonArray names = new JsonArray(), tabs = new JsonArray();
        String lang = mc.getLanguageManager().getSelected();
        Set<String> tabOrder = new LinkedHashSet<>();
        BuiltInRegistries.FLUID.keySet().forEach(id -> registry.add(obj("kind","fluid","id",id.toString())));
        BuiltInRegistries.RECIPE_TYPE.keySet().forEach(id -> registry.add(obj("kind","recipe_type","id",id.toString())));
        BuiltInRegistries.RECIPE_SERIALIZER.keySet().forEach(id -> registry.add(obj("kind","recipe_serializer","id",id.toString())));
        try {
            CreativeModeTabs.tryRebuildTabContents(mc.level.enabledFeatures(), mc.player.hasPermissions(2), mc.level.registryAccess());
        } catch (RuntimeException | LinkageError e) { bridge.partial("creative_tabs",e.toString()); }
        for (CreativeModeTab tab : BuiltInRegistries.CREATIVE_MODE_TAB) {
            if (tab == null) continue;
            try {
                var stacks = tab.getDisplayItems();
                Set<String> entries = new LinkedHashSet<>();
                for (ItemStack stack : stacks) if (!stack.isEmpty()) entries.add(item(stack));
                if (tab.getType() == CreativeModeTab.Type.CATEGORY) tabOrder.addAll(entries);
                tabs.add(obj("id",BuiltInRegistries.CREATIVE_MODE_TAB.getKey(tab).toString(),"name",tab.getDisplayName().getString(),
                        "icon_item",item(tab.getIconItem()),"entries",entries));
            } catch (RuntimeException | LinkageError e) { bridge.partial("creative_tabs",e.toString()); }
        }
        Set<String> viewerOrder = new LinkedHashSet<>();
        if (Job.viewer != null) {
            try {
                for (ItemStack stack : Job.viewer.itemOrder()) if (!stack.isEmpty()) viewerOrder.add(item(stack));
            } catch (RuntimeException | LinkageError e) {
                viewerOrder.clear();
                bridge.warn("Item order unavailable: " + e);
            }
        }
        Set<String> ids = new LinkedHashSet<>();
        BuiltInRegistries.ITEM.forEach(i -> ids.add(BuiltInRegistries.ITEM.getKey(i).toString()));
        int index = 0;
        for (String id : Bridge.itemOrder(ids,viewerOrder,tabOrder)) {
            ResourceLocation key = ResourceLocation.parse(id);
            var value = BuiltInRegistries.ITEM.get(key);
            registry.add(obj("kind","item","id",id,"sort_order",index++));
            // Wall variants can return the standing block's item under a different id.
            if (BuiltInRegistries.BLOCK.containsKey(key) && BuiltInRegistries.BLOCK.get(key).asItem() == value)
                registry.add(obj("kind","block","id",id));
            String name;
            try {
                name = value.getDefaultInstance().getHoverName().getString();
            } catch (RuntimeException | LinkageError e) {
                bridge.partial("names",id + ": " + e);
                try { name = value.getDescription().getString(); }
                catch (RuntimeException | LinkageError ignored) { name = id; }
            }
            names.add(obj("kind","item","id",id,"language",lang,"name",name));
        }
        try {
            materials("fluids",BuiltInRegistries.FLUID,Job.fluidInfo);
        } catch (RuntimeException | LinkageError e) {
            bridge.caps.add("fluids",obj("status","unavailable","reason",e.toString()));
        }
        if (Job.mods.containsKey("mekanism")) {
            try {
                bridge.mekanismEnergy = MekanismEnergy.load(bridge);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                bridge.warn("Mekanism energy unavailable: "+e);
            }
            try {
                materials("chemicals",Chemicals.registry(),Chemicals::describe);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                bridge.caps.add("chemicals",obj("status","unavailable","reason",e.toString()));
            }
        }
        var enchantments = mc.level.registryAccess().registryOrThrow(Registries.ENCHANTMENT);
        enchantments.entrySet().forEach(entry -> {
            var value = entry.getValue();
            var row = obj("kind","enchantment","id",entry.getKey().location().toString(),
                    "name",value.description().getString(),"language",lang,"max_level",value.getMaxLevel());
            row.add("supported_items",Bridge.JSON.toJsonTree(value.definition().supportedItems().stream()
                    .flatMap(h -> h.unwrapKey().stream()).map(k -> k.location().toString()).sorted().toList()));
            row.add("exclusive_set",Bridge.JSON.toJsonTree(value.exclusiveSet().stream()
                    .flatMap(h -> h.unwrapKey().stream()).map(k -> k.location().toString()).sorted().toList()));
            registry.add(row);
        });
        Publisher.json(dir,"registries.json",registry);
        Publisher.json(dir,"names.json",names);
        Publisher.json(dir,"creative_tabs.json",tabs);
    }

    private <T> void materials(String section, Registry<T> values,
                               java.util.function.BiConsumer<T,JsonObject> describe) throws IOException {
        JsonArray rows = new JsonArray();
        for (var entry : values.entrySet()) {
            String id = entry.getKey().location().toString();
            if (section.equals("chemicals")) bridge.chemicalIds.add(id);
            var row = obj("id",id,"name",id,"tags",new JsonArray(),"tint",-1,"texture",null);
            rows.add(row);
            try {
                values.wrapAsHolder(entry.getValue()).tags().map(t -> t.location().toString())
                        .sorted().forEach(row.getAsJsonArray("tags")::add);
                describe.accept(entry.getValue(),row);
            } catch (RuntimeException | LinkageError e) {
                bridge.partial(section,id+": "+e);
            }
        }
        Publisher.json(dir,section+".json",rows);
    }

    private <T> void tags(JsonArray rows, String kind, Registry<T> registry) {
        registry.getTags().forEach(pair -> {
            TagKey<T> key = pair.getFirst();
            List<String> entries = new ArrayList<>();
            pair.getSecond().forEach(holder -> entries.add(registry.getKey(holder.value()).toString()));
            rows.add(obj("registry",kind,"id",key.location().toString(),"tag","#"+key.location(),"entries",entries));
        });
    }

    private JsonObject data(ResourceManager packs, ResourceLocation id, String folder) throws IOException {
        if (packs == null) return null;
        ResourceLocation path = ResourceLocation.fromNamespaceAndPath(id.getNamespace(),folder+"/"+id.getPath()+".json");
        Resource resource = packs.getResource(path).orElse(null);
        if (resource == null) return null;
        try (Reader input = new InputStreamReader(resource.open(),StandardCharsets.UTF_8)) {
            return new JsonParser().parse(input).getAsJsonObject();
        }
    }

    void server(MinecraftServer server, RecipeManager manager, RegistryAccess access) throws IOException {
        JsonArray rows = new JsonArray();
        tags(rows,"item",BuiltInRegistries.ITEM);
        tags(rows,"block",BuiltInRegistries.BLOCK);
        tags(rows,"fluid",BuiltInRegistries.FLUID);
        Publisher.json(dir,"tags.json",rows);
        ResourceManager packs = null;
        if (server != null) {
            packs = server.getResourceManager();
        } else bridge.partial("recipes","Only synchronized recipes are available");
        try (BufferedWriter out = Files.newBufferedWriter(dir.resolve("recipes.ndjson"))) {
            for (RecipeHolder<?> holder : manager.getRecipes()) {
                String id = "unknown";
                try {
                    id = holder.id().toString();
                    JsonObject raw;
                    try {
                        raw = data(packs,holder.id(),"recipe");
                        if (raw == null) raw = data(packs,holder.id(),"recipes");
                        if (raw == null) raw = Recipe.CODEC.encodeStart(access.createSerializationContext(JsonOps.INSTANCE),
                                holder.value()).result().map(JsonElement::getAsJsonObject).orElse(null);
                    } catch (IOException | RuntimeException | LinkageError e) {
                        bridge.partial("recipes",id+": "+e);
                        raw = null;
                    }
                    boolean fallback = raw == null;
                    if (fallback) raw = new JsonObject();
                    JsonArray slots;
                    try {
                        slots = layout(holder.value(),fallback ? raw : null,access);
                    } catch (RuntimeException | ReflectiveOperationException | LinkageError e) {
                        // Custom recipes can expose JSON but reject vanilla ingredient/result queries.
                        if (fallback) {
                            bridge.error(out,id,e);
                            continue;
                        }
                        bridge.partial("recipes",id+": "+e);
                        slots = new JsonArray();
                    }
                    if (!raw.has("type")) raw.addProperty("type",
                            Objects.requireNonNull(BuiltInRegistries.RECIPE_SERIALIZER.getKey(holder.value().getSerializer())).toString());
                    boolean special = holder.value().isSpecial() || holder.value() instanceof CustomRecipe;
                    var station = BuiltInRegistries.RECIPE_TYPE.getKey(holder.value().getType());
                    bridge.manager(out,id,raw,slots,special,holder.value(),Objects.toString(station,null));
                } catch (RuntimeException | LinkageError e) {
                    bridge.error(out,id,e);
                }
            }
        }
        try (BufferedWriter out = Files.newBufferedWriter(dir.resolve("loot_tables.ndjson"))) {
            if (packs == null) bridge.partial("loot_tables","Server packs unavailable");
            if (server != null) for (ResourceLocation id : server.reloadableRegistries().getKeys(Registries.LOOT_TABLE)) {
                JsonObject raw = null;
                try {
                    raw = data(packs,id,"loot_table");
                    if (raw == null) {
                        var registries = server.reloadableRegistries();
                        var table = registries.getLootTable(ResourceKey.create(Registries.LOOT_TABLE,id));
                        raw = LootTable.DIRECT_CODEC.encodeStart(access.createSerializationContext(JsonOps.INSTANCE),
                                table).getOrThrow().getAsJsonObject();
                    }
                }
                catch (RuntimeException | IOException e) { bridge.partial("loot_tables",id+": "+e); }
                out.write(Bridge.JSON.toJson(obj("id",id.toString(),"raw_json",raw)));
                out.newLine();
            }
        }
    }

    private JsonArray layout(Recipe<?> recipe, JsonObject fallback, RegistryAccess access)
            throws ReflectiveOperationException {
        List<Ingredient> inputs = new ArrayList<>(recipe.getIngredients());
        if (inputs.isEmpty() && recipe instanceof SmithingRecipe) {
            for (Field f : recipe.getClass().getDeclaredFields()) if (f.getType()==Ingredient.class) {
                f.setAccessible(true);
                inputs.add((Ingredient)f.get(recipe));
            }
        }
        JsonArray ingredients = new JsonArray(), slots = new JsonArray();
        int width = recipe instanceof ShapedRecipe ? ((ShapedRecipe)recipe).getWidth() : 3;
        for (int n=0; n<inputs.size(); n++) {
            Ingredient input = inputs.get(n);
            if (input == Ingredient.EMPTY) {
                ingredients.add(JsonNull.INSTANCE);
                continue;
            }
            List<String> entries = new ArrayList<>();
            var variants = new Variants();
            for (ItemStack choice : input.getItems()) if (!choice.isEmpty()) {
                entries.add(item(choice));
                variants.add(bridge,choice);
            }
            if (fallback != null) ingredients.add(Ingredient.CODEC.encodeStart(access.createSerializationContext(JsonOps.INSTANCE),input).result().orElse(JsonNull.INSTANCE));
            if (!entries.isEmpty()) slots.add(variants.attach(Bridge.slot("item",true,n,n%width*18,n/width*18,18,18,entries,1)));
        }
        ItemStack result = recipe.getResultItem(access);
        if (!result.isEmpty()) {
            var variants = new Variants();
            variants.add(bridge,result);
            slots.add(variants.attach(Bridge.slot("item",false,0,Math.max(90,width*18+18),18,
                18,18,Collections.singletonList(item(result)),result.getCount())));
        }
        if (fallback != null) {
            fallback.add("ingredients",ingredients);
            if (recipe instanceof ShapedRecipe) {
                fallback.addProperty("width",width);
                fallback.addProperty("height",((ShapedRecipe)recipe).getHeight());
            }
            if (!result.isEmpty()) fallback.add("result",ItemStack.CODEC
                    .encodeStart(access.createSerializationContext(JsonOps.INSTANCE),result)
                    .result().orElse(obj("id",item(result),"count",result.getCount())));
        }
        return slots;
    }
}
