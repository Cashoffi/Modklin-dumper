package dev.modklin.bridge;

import com.google.gson.*;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Registry;
import net.minecraft.core.NonNullList;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerResources;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.tags.TagCollection;
import net.minecraft.tags.TagContainer;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.UpgradeRecipe;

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
        return Registry.ITEM.getKey(stack.getItem()).toString();
    }

    void client(Minecraft mc) throws IOException {
        JsonArray names = new JsonArray(), tabs = new JsonArray();
        String lang = mc.getLanguageManager().getSelected().getCode();
        Registry.ITEM.forEach(i -> {
            String id = Registry.ITEM.getKey(i).toString();
            registry.add(obj("kind","item","id",id));
            try {
                names.add(obj("kind","item","id",id,"language",lang,"name",new ItemStack(i).getHoverName().getString()));
            } catch (RuntimeException | LinkageError e) { bridge.partial("names", id + ": " + e); }
        });
        Registry.BLOCK.keySet().forEach(id -> registry.add(obj("kind","block","id",id.toString())));
        Registry.FLUID.keySet().forEach(id -> registry.add(obj("kind","fluid","id",id.toString())));
        Registry.RECIPE_TYPE.keySet().forEach(id -> registry.add(obj("kind","recipe_type","id",id.toString())));
        Registry.RECIPE_SERIALIZER.keySet().forEach(id -> registry.add(obj("kind","recipe_serializer","id",id.toString())));
        for (CreativeModeTab tab : CreativeModeTab.TABS) {
            if (tab == null) continue;
            try {
                NonNullList<ItemStack> stacks = NonNullList.create();
                tab.fillItemList(stacks);
                Set<String> entries = new LinkedHashSet<>();
                for (ItemStack stack : stacks) if (!stack.isEmpty()) entries.add(item(stack));
                tabs.add(obj("id",String.valueOf(tab.getId()),"name",tab.getDisplayName().getString(),
                        "icon_item",item(tab.getIconItem()),"entries",entries));
            } catch (RuntimeException | LinkageError e) { bridge.partial("creative_tabs",e.toString()); }
        }
        Publisher.json(dir,"registries.json",registry);
        Publisher.json(dir,"names.json",names);
        Publisher.json(dir,"creative_tabs.json",tabs);
    }

    private <T> void tags(JsonArray rows, String kind, Registry<T> registry, TagCollection<T> tags) {
        tags.getAllTags().forEach((id,tag) -> {
            List<String> entries = new ArrayList<>();
            for (T value : tag.getValues()) entries.add(registry.getKey(value).toString());
            rows.add(obj("registry",kind,"id",id.toString(),"tag","#"+id,"entries",entries));
        });
    }

    // 1.16 has no public MinecraftServer accessor for the active pack resources.
    private ResourceManager resources(MinecraftServer server) throws ReflectiveOperationException {
        for (Field f : MinecraftServer.class.getDeclaredFields()) {
            if (f.getType() == ServerResources.class) {
                f.setAccessible(true);
                return ((ServerResources)f.get(server)).getResourceManager();
            }
        }
        throw new NoSuchFieldException("ServerResources");
    }

    private JsonObject data(ResourceManager packs, ResourceLocation id, String folder) throws IOException {
        if (packs == null) return null;
        ResourceLocation path = new ResourceLocation(id.getNamespace(),folder+"/"+id.getPath()+".json");
        if (!packs.hasResource(path)) return null;
        try (Resource r = packs.getResource(path);
             Reader input = new InputStreamReader(r.getInputStream(),StandardCharsets.UTF_8)) {
            return new JsonParser().parse(input).getAsJsonObject();
        }
    }

    void server(MinecraftServer server, RecipeManager manager, TagContainer tags) throws IOException {
        JsonArray rows = new JsonArray();
        tags(rows,"item",Registry.ITEM,tags.getItems());
        tags(rows,"fluid",Registry.FLUID,tags.getFluids());
        Publisher.json(dir,"tags.json",rows);
        ResourceManager packs = null;
        if (server != null) {
            try { packs = resources(server); }
            catch (ReflectiveOperationException | RuntimeException e) { bridge.partial("recipes",e.toString()); }
        } else bridge.partial("recipes","Only synchronized recipes are available");
        try (BufferedWriter out = Files.newBufferedWriter(dir.resolve("recipes.ndjson"))) {
            for (Recipe<?> recipe : manager.getRecipes()) {
                String id = "unknown";
                try {
                    id = recipe.getId().toString();
                    JsonObject raw;
                    try { raw = data(packs,recipe.getId(),"recipes"); }
                    catch (IOException e) {
                        bridge.error(out,id,e);
                        continue;
                    }
                    encode(out,recipe,raw);
                } catch (RuntimeException | ReflectiveOperationException | LinkageError e) {
                    bridge.error(out,id,e);
                }
            }
        }
        try (BufferedWriter out = Files.newBufferedWriter(dir.resolve("loot_tables.ndjson"))) {
            if (packs == null) bridge.partial("loot_tables","Server packs unavailable");
            if (server != null) for (ResourceLocation id : server.getLootTables().getIds()) {
                JsonObject raw = null;
                try { raw = data(packs,id,"loot_tables"); }
                catch (RuntimeException | IOException e) { bridge.partial("loot_tables",id+": "+e); }
                out.write(Bridge.JSON.toJson(obj("id",id.toString(),"raw_json",raw)));
                out.newLine();
            }
        }
    }

    private void encode(BufferedWriter out, Recipe<?> recipe, JsonObject raw)
            throws ReflectiveOperationException, IOException {
        String type = Objects.requireNonNull(Registry.RECIPE_SERIALIZER.getKey(recipe.getSerializer())).toString();
        List<Ingredient> inputs = new ArrayList<>(recipe.getIngredients());
        if (inputs.isEmpty() && recipe instanceof UpgradeRecipe) {
            for (Field f : UpgradeRecipe.class.getDeclaredFields()) if (f.getType()==Ingredient.class) {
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
            for (ItemStack choice : input.getItems()) if (!choice.isEmpty()) entries.add(item(choice));
            if (raw == null) ingredients.add(input.toJson());
            if (!entries.isEmpty()) slots.add(Bridge.slot("item",true,n,n%width*18,n/width*18,18,18,entries,1));
        }
        ItemStack result = recipe.getResultItem();
        if (!result.isEmpty()) slots.add(Bridge.slot("item",false,0,Math.max(90,width*18+18),18,
                18,18,Collections.singletonList(item(result)),result.getCount()));
        if (raw == null) {
            raw = obj("ingredients",ingredients);
            if (recipe instanceof ShapedRecipe) {
                raw.addProperty("width",width);
                raw.addProperty("height",((ShapedRecipe)recipe).getHeight());
            }
            if (!result.isEmpty()) raw.add("result",obj("item",item(result),"count",result.getCount()));
        }
        if (!raw.has("type")) raw.addProperty("type",type);
        bridge.manager(out,recipe.getId().toString(),raw,slots);
    }
}
