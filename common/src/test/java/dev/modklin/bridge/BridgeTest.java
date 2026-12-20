package dev.modklin.bridge;

import com.google.gson.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import static org.junit.Assert.*;
import static dev.modklin.bridge.Bridge.obj;

public class BridgeTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();
    private final Bridge b = new Bridge("neoforge","21.1.219",Collections.singletonMap("demo","1"),true);

    @Test public void componentVariantsSurviveOutputAndIdentity() {
        var slot = Bridge.slot("item",false,0,0,0,18,18,List.of("minecraft:enchanted_book"),1);
        var slots = new JsonArray();
        slots.add(slot);
        var variants = new JsonArray();
        slot.add("variants",variants);
        for (int level : List.of(3,4)) {
            variants.add(obj("id","minecraft:enchanted_book","count",1,"components",
                    obj("minecraft:stored_enchantments",obj("levels",obj("demo:ward",level,"minecraft:protection",2)),
                            "demo:custom",42)));
        }
        var output = RecipeOutputs.read(obj("type","demo:test"),slots).get(0).getAsJsonObject();
        assertEquals(variants,parse(Bridge.JSON.toJson(output)).get("variants"));
        String signature = Bridge.signature(slots);
        variants.remove(0);
        assertNotEquals(signature,Bridge.signature(slots));
    }

    private JsonObject parse(String line) {
        return new JsonParser().parse(line).getAsJsonObject();
    }

    @Test public void orderUsesRealItemsOnceAndKeepsRegistryTail() {
        var ids = new LinkedHashSet<>(List.of("minecraft:air","demo:z","minecraft:stone","demo:a",
                "demo:wood","minecraft:oak_log"));
        var tabs = List.of("demo:wood","minecraft:oak_log","minecraft:stone","minecraft:oak_log");
        assertEquals(List.of("minecraft:oak_log","minecraft:stone","demo:wood","demo:z","demo:a"),
                Bridge.itemOrder(ids,List.of(),tabs));
        var viewer = List.of("minecraft:air","minecraft:melon_stem","minecraft:blue_wall_banner",
                "demo:wood","minecraft:stone","demo:wood");
        assertEquals(List.of("demo:wood","minecraft:stone","minecraft:oak_log","demo:z","demo:a"),
                Bridge.itemOrder(ids,viewer,tabs));
    }

    @Test public void vanillaOutputsIgnoreEquipmentPercentages() throws IOException {
        for (String type : List.of("smithing_transform","smithing_trim","crafting_shaped","crafting_shapeless",
                "smelting","blasting","smoking","campfire_cooking","stonecutting")) {
            String id = "minecraft:netherite_helmet_smithing";
            String item = "minecraft:netherite_helmet";
            JsonObject raw = obj("type","minecraft:"+type,"result",obj("id",item));
            JsonArray layout = new JsonArray();
            layout.add(Bridge.slot("item",true,0,0,0,18,18,List.of("minecraft:diamond_helmet"),1));
            layout.add(Bridge.slot("item",false,1,36,0,18,18,List.of(item),1));
            RecipeOutputs.tooltip(layout.get(1).getAsJsonObject(),"+10% Knockback Resistance");
            Path file = temp.newFile().toPath();
            try (BufferedWriter out = Files.newBufferedWriter(file)) {
                b.manager(out,id,raw,new JsonArray());
                b.new Category("jei","minecraft:smithing","Smithing",72,18).display(out,id,layout);
            }
            b.applyLayouts(file);
            JsonObject row = parse(Files.readString(file));
            assertEquals(raw,row.get("raw_json"));
            assertFalse(row.getAsJsonArray("slots").get(1).getAsJsonObject().has("chance"));
            assertEquals(1.0,row.getAsJsonArray("outputs").get(0).getAsJsonObject().get("chance").getAsDouble(),0);
        }
    }

    @Test public void stationAndLayoutDoNotReplaceTheSerializer() throws IOException {
        var raw = obj("type","example:carry_data","pattern",List.of("A"),"key",obj("A",obj("item","demo:a")),
                "result",obj("id","demo:b"),"custom_flag",true);
        var file = temp.newFile().toPath();
        try (var writer = Files.newBufferedWriter(file)) {
            b.manager(writer,"demo:grid",raw,new JsonArray(),false,null,"minecraft:crafting");
            var slots = new JsonArray();
            slots.add(Bridge.slot("item",true,0,0,0,18,18,List.of("demo:a"),1));
            slots.add(Bridge.slot("item",false,1,90,18,18,18,List.of("demo:b"),1));
            b.new Category("jei","minecraft:crafting","Table",116,54).display(writer,"demo:grid",slots);
        }
        b.applyLayouts(file);
        var row = parse(Files.readString(file));
        assertEquals("minecraft:crafting",row.get("station_type").getAsString());
        assertEquals("minecraft:crafting",row.get("category_id").getAsString());
        assertEquals(raw.get("type"),row.get("recipe_type"));
        assertEquals(raw,row.get("raw_json"));
    }

    @Test public void fluidTankWinsOverSameNamedChemical() throws IOException {
        String id = "mekanism:lithium";
        b.chemicalIds.add(id);
        var slots = new JsonArray();
        slots.add(Bridge.slot("fluid",false,0,156,2,16,58,List.of(id),1));
        var data = new StringWriter();
        try (var writer = new BufferedWriter(data)) {
            b.manager(writer,"demo:fluid",obj("type","demo:machine","output",obj("id",id,"amount",1)),slots);
        }
        var row = parse(data.toString());
        assertEquals(1,row.getAsJsonArray("slots").size());
        assertEquals(1,row.getAsJsonArray("outputs").size());
        assertEquals("fluid",row.getAsJsonArray("outputs").get(0).getAsJsonObject().get("kind").getAsString());
    }

    @Test public void rotaryRecipeDistinguishesIdenticalRegistryKeys() throws IOException {
        String steam = "mekanism:steam";
        b.chemicalIds.add(steam);
        var raw = obj("type","mekanism:rotary","chemical_input",obj("chemical",steam,"amount",1),
                "chemical_output",obj("id",steam,"amount",1),"fluid_input",obj("tag","c:steam","amount",1),
                "fluid_output",obj("id",steam,"amount",1));
        var data = new StringWriter();
        try (var writer = new BufferedWriter(data)) { b.manager(writer,"demo:rotary",raw,new JsonArray()); }
        var recipe = parse(data.toString());
        var slots = recipe.getAsJsonArray("slots");
        assertEquals(4,slots.size());
        assertEquals("c:steam",slots.get(2).getAsJsonObject().get("tag").getAsString());
        var outputs = recipe.getAsJsonArray("outputs");
        assertEquals(2,outputs.size());
        assertEquals("chemical",outputs.get(0).getAsJsonObject().get("kind").getAsString());
        assertEquals("fluid",outputs.get(1).getAsJsonObject().get("kind").getAsString());
    }

    @Test public void mekanismEnergySurvivesViewerLayoutAndPreservesPackJson() throws IOException {
        b.mekanismEnergy = new MekanismEnergy(Map.of("reaction",5L,"nucleosynthesizing",100_000L),2.5);
        var quartz = obj("type","mekanism:nucleosynthesizing","duration",500,"per_tick_usage",false,
                "chemical_input",obj("amount",2,"chemical","mekanism:antimatter"),
                "item_input",obj("count",1,"item","minecraft:light_gray_wool"),
                "output",obj("count",1,"id","minecraft:quartz_block"));
        var pellet = obj("type","mekanism:reaction","duration",60,"energy_required",1000,
                "chemical_input",obj("amount",10,"chemical","mekanism:oxygen"),
                "fluid_input",obj("amount",50,"tag","c:ethene"),
                "item_input",obj("count",1,"item","mekanism:substrate"),
                "item_output",obj("count",1,"id","mekanism:hdpe_pellet"));
        for (var raw : List.of(quartz,pellet)) {
            String type = raw.get("type").getAsString();
            String id = raw == quartz ? type+"/quartz_block" : type+"/substrate/ethene_oxygen";
            long expected = raw == quartz ? 20_000_000L : 24_120L;
            Path file = temp.newFile().toPath();
            try (var writer = Files.newBufferedWriter(file)) {
                b.manager(writer,id,raw,new JsonArray());
                JsonArray layout = new JsonArray();
                layout.add(Bridge.slot("item",true,0,20,20,18,18,List.of(raw.getAsJsonObject("item_input").get("item").getAsString()),1));
                String product = raw.getAsJsonObject(raw == quartz ? "output" : "item_output").get("id").getAsString();
                layout.add(Bridge.slot("item",false,1,100,20,18,18,List.of(product),1));
                b.new Category("jei",type,"Machine",160,80).display(writer,id,layout);
            }
            assertEnergy(parse(Files.readString(file)),raw,expected);
            b.applyLayouts(file);
            assertEnergy(parse(Files.readString(file)),raw,expected);
        }
    }

    private void assertEnergy(JsonObject row, JsonObject raw, long expected) {
        assertEquals(raw,row.get("raw_json"));
        int found = 0;
        for (var element : row.getAsJsonArray("slots")) {
            var slot = element.getAsJsonObject();
            if (!"energy".equals(slot.get("kind").getAsString())) continue;
            found++;
            assertEquals("input",slot.get("role").getAsString());
            assertEquals("FE",slot.get("unit").getAsString());
            assertEquals(expected,slot.get("amount").getAsLong());
            assertEquals(expected,slot.get("count").getAsLong());
        }
        assertEquals(expected == 0 ? 0 : 1,found);
    }

    @Test public void machineRatesUsePackConversionAndRespectPassiveRecipes() throws IOException {
        b.mekanismEnergy = new MekanismEnergy(Map.of("reaction",8L,"sawing",12L,"rotary",40L,"separating",80L),4);
        var cases = Map.of("reaction",120L,"sawing",600L,"rotary",10L,"separating",60L,
                "activating",0L,"evaporating",0L,"unknown",0L);
        for (var entry : cases.entrySet()) {
            var raw = obj("type","mekanism:"+entry.getKey());
            if (entry.getKey().equals("reaction")) raw.addProperty("duration",60);
            if (entry.getKey().equals("separating")) raw.addProperty("energy_multiplier",3);
            var data = new StringWriter();
            try (var writer = new BufferedWriter(data)) { b.manager(writer,"demo:test",raw,new JsonArray()); }
            assertEnergy(parse(data.toString()),raw,entry.getValue());
        }
    }

    @Test public void nucleosynthesizingKeepsTheCategoryThatSuppliedItsSlots() throws IOException {
        String id = "mekanism:nucleosynthesizing/quartz_block";
        String type = "mekanism:nucleosynthesizing";
        var file = temp.newFile().toPath();
        try (var writer = Files.newBufferedWriter(file)) {
            b.manager(writer,id,obj("type",type,"output",obj("id","minecraft:quartz_block")),new JsonArray());
            for (String category : List.of("demo:machine",type)) {
                var layout = new JsonArray();
                layout.add(Bridge.slot("chemical",true,0,1,0,16,46,List.of("mekanism:antimatter"),2));
                layout.add(Bridge.slot("item",true,1,20,20,18,18,List.of("minecraft:stone"),1));
                layout.add(Bridge.slot("item",true,2,0,49,18,18,List.of("mekanism:basic_chemical_tank"),1));
                layout.add(Bridge.slot("item",false,3,category.equals(type) ? 145 : 120,20,18,18,
                        List.of("minecraft:quartz_block"),1));
                b.new Category("jei",category,"Machine",166,70).display(writer,id,layout,() -> {});
            }
        }
        b.applyLayouts(file);
        var recipe = parse(Files.readString(file));
        assertEquals(type,recipe.get("category_id").getAsString());
        assertEquals(145,recipe.getAsJsonArray("slots").get(3).getAsJsonObject().get("x").getAsInt());
    }

    @Test public void rotaryLayoutUsesOnlyTheDirectionOfItsBackground() throws IOException {
        String id = "mekanism:rotary/uranium_oxide";
        String key = "mekanism:uranium_oxide";
        var raw = obj("type","mekanism:rotary","chemical_input",obj("chemical",key,"amount",1),
                "chemical_output",obj("id",key,"amount",1),"fluid_input",obj("tag","c:uranium_oxide","amount",1),
                "fluid_output",obj("id",key,"amount",1));
        for (String first : List.of("chemical","fluid")) {
            var bridge = new Bridge("neoforge","test",Map.of(),true);
            var file = temp.newFile().toPath();
            String second = first.equals("chemical") ? "fluid" : "chemical";
            try (var writer = Files.newBufferedWriter(file)) {
                bridge.manager(writer,id,raw,new JsonArray());
                for (String input : List.of(first,second)) {
                    var layout = new JsonArray();
                    String output = input.equals(first) ? second : first;
                    layout.add(Bridge.slot(input,true,0,20,4,16,58,List.of(key),1));
                    layout.add(Bridge.slot(output,false,1,128,4,16,58,List.of(key),1));
                    var category = bridge.new Category("jei","demo:from_"+input,"Rotary",160,70);
                    Runnable draw = () -> {};
                    category.display(writer,id,layout,draw);
                    assertSame(draw,category.draw);
                    assertEquals(2,category.row.getAsJsonArray("slots").size());
                }
            }
            bridge.applyLayouts(file);
            var recipe = parse(Files.readString(file));
            assertEquals(raw,recipe.get("raw_json"));
            assertEquals("demo:from_"+first,recipe.get("category_id").getAsString());
            assertEquals(2,recipe.getAsJsonArray("slots").size());
            assertEquals(1,recipe.getAsJsonArray("outputs").size());
            assertEquals(second,recipe.getAsJsonArray("outputs").get(0).getAsJsonObject().get("kind").getAsString());
        }
    }

    @Test public void viewerLayoutKeepsMachineResourcesAndSkipsUnknownStacks() throws IOException {
        var raw = obj("type","demo:machine","energy_input",900,
                "chemical_input",obj("chemical","demo:gas","amount",7),
                "outputs",List.of(obj("type","demo:custom","id","demo:unknown","amount",42),
                        obj("id","demo:gas","amount",2,"chance",1.1)));
        b.chemicalIds.add("demo:gas");
        var file = temp.newFile().toPath();
        try (var writer = Files.newBufferedWriter(file)) {
            b.manager(writer,"demo:recipe",raw,new JsonArray());
            JsonArray display = new JsonArray();
            display.add(Bridge.slot("chemical",false,0,20,10,16,16,List.of("demo:gas"),2));
            b.new Category("jei","demo:machine","Machine",60,40).display(writer,"demo:recipe",display);
        }
        b.applyLayouts(file);
        var recipe = parse(Files.readString(file));
        assertEquals(3,recipe.getAsJsonArray("slots").size());
        var outputs = recipe.getAsJsonArray("outputs");
        assertEquals(1,outputs.size());
        assertEquals("chemical",outputs.get(0).getAsJsonObject().get("kind").getAsString());
        assertEquals(1.1,outputs.get(0).getAsJsonObject().get("chance").getAsDouble(),0);
        assertEquals("complete",b.caps.getAsJsonObject("recipes").get("status").getAsString());
        assertTrue(b.caps.getAsJsonObject("recipes").has("warnings"));
    }

    @Test public void optionalRegistriesAndMachineSlots() throws IOException {
        assertEquals(1,b.manifest.get("bridge_schema_version").getAsInt());
        assertEquals("ok",b.caps.getAsJsonObject("fluids").get("status").getAsString());
        var absent = b.caps.getAsJsonObject("chemicals");
        assertEquals("unavailable",absent.get("status").getAsString());
        assertTrue(absent.get("reason").getAsString().contains("Mekanism"));
        var raw = obj("type","demo:machine","inputs",List.of(
                obj("fluid","minecraft:water","amount",500),obj("chemical","#c:oxygen","amount",42),
                obj("kind","custom","amount",3)),"energy",5000000000L,
                "outputs",List.of(obj("chemical","mekanism:steam","amount",10,"chance",2.5),
                        obj("kind","energy","amount",300),obj("fluid","demo:oil","amount",80)));
        var data = new StringWriter();
        try (var writer = new BufferedWriter(data)) { b.manager(writer,"demo:steam",raw,new JsonArray()); }
        var recipe = parse(data.toString());
        assertEquals(raw,recipe.get("raw_json"));
        var slots = recipe.getAsJsonArray("slots");
        assertEquals(6,slots.size());
        assertEquals("minecraft:water",slots.get(0).getAsJsonObject().get("id").getAsString());
        assertEquals(500,slots.get(0).getAsJsonObject().get("amount").getAsInt());
        assertEquals("c:oxygen",slots.get(1).getAsJsonObject().get("tag").getAsString());
        assertEquals(5000000000L,slots.get(2).getAsJsonObject().get("amount").getAsLong());
        var outputs = recipe.getAsJsonArray("outputs");
        assertEquals(3,outputs.size());
        assertEquals("chemical",outputs.get(0).getAsJsonObject().get("kind").getAsString());
        assertEquals(2.5,outputs.get(0).getAsJsonObject().get("chance").getAsDouble(),0);
        assertTrue(b.caps.getAsJsonObject("recipes").has("warnings"));
        boolean energy = false;
        for (var output : outputs) if ("energy".equals(output.getAsJsonObject().get("kind").getAsString())) {
            assertEquals(300,output.getAsJsonObject().get("amount").getAsInt());
            energy = true;
        }
        assertTrue(energy);
    }

    @Test public void assemblyKeepsWeightsAndComponents() throws IOException {
        var raw = obj("type","create:sequenced_assembly","results",List.of(
                obj("id","demo:gear","components",obj("minecraft:damage",3),"chance",120),
                obj("id","demo:scrap","weight",5)));
        Path file = temp.newFile().toPath();
        try (var writer = Files.newBufferedWriter(file)) {
            b.manager(writer,"demo:assembly",raw,new JsonArray());
            JsonArray display = new JsonArray();
            display.add(Bridge.slot("item",false,0,12,8,18,18,List.of("demo:gear"),1));
            RecipeOutputs.tooltip(display.get(0).getAsJsonObject(),"96%");
            b.new Category("jei","create:sequenced_assembly","Assembly",60,40)
                    .display(writer,"demo:assembly",display);
        }
        b.applyLayouts(file);
        var row = parse(Files.readString(file));
        assertEquals(raw,row.get("raw_json"));
        var outputs = row.getAsJsonArray("outputs");
        assertEquals(120,outputs.get(0).getAsJsonObject().get("chance").getAsDouble(),0);
        assertEquals(5,outputs.get(1).getAsJsonObject().get("chance").getAsDouble(),0);
    }

    @Test public void fluidStackCodecUsesIdAndAmount() throws IOException {
        var raw = obj("type","create:mixing","fluid_results",List.of(obj("id","demo:oil","amount",81000)));
        for (var loader : List.of("fabric","neoforge")) {
            var bridge = new Bridge(loader,"test",Map.of(),true);
            JsonArray slots = new JsonArray();
            slots.add(Bridge.slot("fluid",false,0,0,0,18,18,List.of("demo:oil"),1));
            Path file = temp.newFile().toPath();
            try (var writer = Files.newBufferedWriter(file)) {
                bridge.manager(writer,"demo:mix",raw,slots);
            }
            var row = parse(Files.readString(file));
            assertEquals(raw,row.get("raw_json"));
            for (String field : List.of("outputs","slots")) {
                var fluid = row.getAsJsonArray(field).get(0).getAsJsonObject();
                assertEquals("fluid",fluid.get("kind").getAsString());
                assertEquals(fluid.get("count"),fluid.get("amount"));
                assertEquals(loader.equals("fabric") ? 1000 : 81000,fluid.get("count").getAsInt());
            }
        }
    }

    @Test public void manifest() {
        for (String loader : Arrays.asList("neoforge","fabric")) {
            Bridge bridge = new Bridge(loader,"1",Collections.singletonMap("demo","1"),true);
            JsonObject m = parse(Bridge.JSON.toJson(bridge.manifest));
            assertEquals(1,m.get("bridge_schema_version").getAsInt());
            assertEquals("1.21.1",m.get("mc_version").getAsString());
            assertEquals("registry_tags",m.get("tag_system").getAsString());
            assertEquals(loader,m.getAsJsonObject("loader").get("id").getAsString());
            JsonObject caps = m.getAsJsonObject("capabilities");
            assertEquals("unavailable",caps.getAsJsonObject("categories").get("status").getAsString());
            for (String name : Arrays.asList("registries.json","names.json","recipes.ndjson","loot_tables.ndjson",
                    "tags.json","creative_tabs.json"))
                assertEquals(name,caps.getAsJsonObject(name.split("[.]")[0]).get("file").getAsString());
            assertFalse(m.toString().contains("legacy_meta"));
        }
    }

    @Test public void paths() {
        JsonObject icons = b.caps.getAsJsonObject("icons");
        assertEquals(64,icons.get("size").getAsInt());
        assertEquals("icons/items/<namespace>/<path>.png",icons.get("item_pattern").getAsString());
        assertEquals("icons/fluids/<namespace>/<path>.png",icons.get("fluid_pattern").getAsString());
        assertEquals("icons/items/a/b/c.png",Bridge.icon("item","a:b/c"));
        assertEquals("icons/fluids/demo/oil.png",Bridge.icon("fluid","demo:oil"));
        assertThrows(IllegalArgumentException.class,() -> Bridge.icon("item","a:../b"));
    }

    private JsonArray slots(String fluid) {
        JsonArray slots = new JsonArray();
        slots.add(Bridge.slot("fluid",true,0,2,4,16,32,Collections.singletonList(fluid),500));
        slots.add(Bridge.slot("item",false,1,65,10,18,18,Collections.singletonList("demo:dust"),2));
        return slots;
    }

    private JsonArray washing(int... xs) {
        JsonArray layout = new JsonArray();
        layout.add(Bridge.slot("item",true,0,xs.length == 1 ? 20 : 15,47,18,18,List.of("minecraft:gravel"),1));
        for (int x : xs)
            layout.add(Bridge.slot("item",false,layout.size(),x,47,18,18,List.of("demo:out"+x),1));
        return layout;
    }

    @Test public void nativeMillingLayoutWinsEvenWithEmptyCompatTag() throws IOException {
        for (String viewer : List.of("jei","emi")) checkMilling(viewer);
    }

    private void checkMilling(String viewer) throws IOException {
        for (boolean nativeFirst : List.of(false,true)) {
            for (boolean empty : List.of(false,true)) {
                Bridge bridge = new Bridge("fabric","test",Map.of(),true);
                String type = "create:milling";
                String id = empty ? "create:milling/compat/botania/orange_petal" : "create:milling/terracotta";
                String result = empty ? "minecraft:orange_dye" : "minecraft:red_sand";
                JsonObject raw = obj("type",type,"ingredients",List.of(empty
                        ? obj("tag","botania:petals/orange") : obj("item","minecraft:terracotta")),
                        "results",List.of(obj("item",result)));
                JsonArray fallback = new JsonArray();
                fallback.add(Bridge.slot("item",false,0,90,18,18,18,List.of(result),1));
                JsonArray mill = new JsonArray();
                mill.add(Bridge.slot("item",true,0,14,8,18,18,empty ? List.of() : List.of("minecraft:terracotta"),1));
                mill.add(Bridge.slot("item",false,1,138,26,18,18,List.of(result),1));
                JsonArray crusher = new JsonArray();
                crusher.add(Bridge.slot("item",true,0,50,2,18,18,List.of("minecraft:terracotta"),1));
                crusher.add(Bridge.slot("item",false,1,79,77,18,18,List.of(result),1));
                Path file = temp.newFile().toPath();
                try (BufferedWriter out = Files.newBufferedWriter(file)) {
                    bridge.manager(out,id,raw,fallback);
                    for (boolean nativeStation : List.of(nativeFirst,!nativeFirst)) {
                        String station = nativeStation ? type : "create:crushing";
                        bridge.new Category(viewer,station,station,177,nativeStation ? 53 : 100)
                                .display(out,id,nativeStation ? mill : crusher);
                    }
                }
                bridge.applyLayouts(file);
                JsonObject row = parse(Files.readString(file));
                assertEquals(raw,row.get("raw_json"));
                assertEquals(mill,row.get("slots"));
                for (JsonElement element : bridge.categories) {
                    JsonObject category = element.getAsJsonObject();
                    assertEquals(category.get("id").getAsString().equals(type),
                            category.getAsJsonArray("recipe_types").contains(new JsonPrimitive(type)));
                }
            }
        }
    }

    @Test public void jeiUsesOneCompleteWashingLayout() throws IOException {
        Path dir = temp.newFolder().toPath();
        Path file = dir.resolve("recipes.ndjson");
        Bridge.Category c = b.new Category("jei","create:fan_washing","Bulk Washing",178,72);
        Runnable background = () -> {};
        JsonArray single = washing(141), pair = washing(131,150);
        try (BufferedWriter out = Files.newBufferedWriter(file)) {
            b.manager(out,"demo:single",obj("type","create:splashing"),single);
            b.manager(out,"demo:pair",obj("type","create:splashing"),single);
            c.display(out,"demo:single",single,() -> {});
            c.display(out,"demo:pair",pair,background);
            c.display(out,null,washing(32,100,150),() -> {});
            c.display(out,null,washing(131,141,150),() -> {});
            c.display(out,null,washing(140),() -> {});
        }
        b.applyLayouts(file);
        List<String> rows = Files.readAllLines(file);
        assertEquals(single,parse(rows.get(0)).get("slots"));
        assertEquals(pair,parse(rows.get(1)).get("slots"));
        assertSame(background,c.draw);
        Publisher.json(dir,"categories.json",b.categories);
        JsonArray template = new JsonParser().parse(Files.readString(dir.resolve("categories.json")))
                .getAsJsonArray().get(0).getAsJsonObject().getAsJsonArray("slots");
        assertEquals(3,template.size());
        assertEquals(15,template.get(0).getAsJsonObject().get("x").getAsInt());
        assertEquals(131,template.get(1).getAsJsonObject().get("x").getAsInt());
        assertEquals(150,template.get(2).getAsJsonObject().get("x").getAsInt());
    }

    @Test public void viewerAndManager() throws IOException {
        for (String viewer : Arrays.asList("rei","jei")) {
            Path dir = temp.newFolder().toPath();
            Bridge.Category c = b.new Category(viewer,"demo:washer","Washer",100,45);
            c.row.addProperty("background_png","backgrounds/0_demo_washer.png");
            c.stations.add(obj("id","demo:machine"));
            Path recipes = dir.resolve("recipes.ndjson");
            try (BufferedWriter out = Files.newBufferedWriter(recipes)) {
                b.manager(out,"demo:id",obj("type","demo:wash","power",50),slots("demo:water"));
                c.display(out,"demo:id",slots("demo:other"));
                c.display(out,null,slots("demo:water"));
                c.display(out,null,slots("demo:oil"));
                c.display(out,null,slots("demo:oil"));
            }
            b.applyLayouts(recipes);
            List<String> rows = Files.readAllLines(recipes);
            assertTrue(rows.get(0).contains("demo:other"));
            assertEquals(2,rows.size());
            assertEquals(50,parse(rows.get(0)).getAsJsonObject("raw_json").get("power").getAsInt());
            JsonObject r = parse(rows.get(1));
            assertEquals(viewer,r.get("source").getAsString());
            assertEquals("demo:washer",r.get("category_id").getAsString());
            assertEquals(500,r.getAsJsonArray("slots").get(0).getAsJsonObject().get("count").getAsInt());
            Publisher.json(dir,"categories.json",b.categories);
            JsonObject category = new JsonParser().parse(Files.readAllLines(dir.resolve("categories.json")).get(0))
                    .getAsJsonArray().get(0).getAsJsonObject();
            assertTrue(category.getAsJsonArray("recipe_types").contains(r.getAsJsonObject("raw_json").get("type")));
            assertTrue(category.getAsJsonArray("recipe_types").contains(new JsonPrimitive("demo:wash")));
            assertEquals(2,category.getAsJsonArray("slots").size());
            assertFalse(category.getAsJsonArray("slots").get(0).getAsJsonObject().has("entries"));
        }
    }

    @Test public void isolatedFailure() throws IOException {
        Path file = temp.newFile().toPath();
        try (BufferedWriter out = Files.newBufferedWriter(file)) {
            Bridge.Category c = b.new Category("jei","demo:bad","Broken",80,54);
            Exception failure = assertThrows(IllegalArgumentException.class,() -> c.display(out,null,new JsonArray()));
            b.error(out,"demo:bad",failure);
            b.manager(out,"demo:ok",obj("type","minecraft:smithing"),slots("demo:water"));
        }
        List<String> records = Files.readAllLines(file);
        assertEquals("error",parse(records.get(0)).get("status").getAsString());
        assertEquals("demo:ok",parse(records.get(1)).get("id").getAsString());
        assertEquals("partial",b.caps.getAsJsonObject("recipes").get("status").getAsString());
    }

    @Test public void iconsOnly() throws IOException {
        Path root = temp.newFolder().toPath(), old = Files.createDirectory(root.resolve("dump"));
        Path pending = Files.createTempDirectory(root,"pending-");
        Files.write(old.resolve("recipes.ndjson"),Collections.singletonList("preserved"));
        Files.createDirectory(pending.resolve("icons"));
        Publisher.json(pending,"manifest.json",new Bridge(b.manifest,"neoforge").manifest);
        Publisher.commit(pending,true);
        assertEquals("preserved",Files.readAllLines(old.resolve("recipes.ndjson")).get(0));
        assertTrue(Files.isDirectory(old.resolve("icons")));
        assertThrows(IOException.class,() -> new Bridge(b.manifest,"fabric"));
    }

    @Test public void translations() throws IOException {
        Path dir = Paths.get("src/main/resources/assets/modklin_bridge/lang");
        assertEquals(2,Objects.requireNonNull(dir.toFile().list()).length);
        for (String lang : Arrays.asList("en_us","ru_ru")) {
            JsonObject messages = parse(String.join("",Files.readAllLines(dir.resolve(lang+".json"))));
            JsonObject expected = new JsonObject();
            for (String line : Files.readAllLines(Paths.get("src/test/resources/1.12.2",lang+".lang"))) {
                String[] pair = line.split("=",2);
                expected.addProperty(pair[0],pair[1]);
            }
            assertEquals(10,expected.entrySet().size());
            assertEquals(expected,messages);
        }
    }

    @Test public void thermalOutputsSurviveLayoutReplacement() throws IOException {
        JsonObject raw = obj("type","thermal:insolator","boostable",true,"locked",false,
                "result",Arrays.asList(obj("item","demo:seed","chance",2.5),
                        obj("item","demo:dust","chance",1.1),obj("item","demo:leaf","chance",0.25),
                        obj("fluid","demo:oil","amount",500)));
        Path path = temp.newFile().toPath();
        try (BufferedWriter out = Files.newBufferedWriter(path)) {
            b.manager(out,"demo:id",raw,new JsonArray());
            Bridge.Category category = b.new Category("jei","thermal:machine","Machine",100,45);
            JsonArray display = slots("demo:water");
            RecipeOutputs.tooltip(display.get(1).getAsJsonObject(),"50%");
            category.display(out,"demo:id",display);
            assertTrue(category.recipeTypes.contains(new JsonPrimitive("thermal:insolator")));
            assertTrue(category.recipeTypes.contains(new JsonPrimitive("thermal:machine")));
        }
        b.applyLayouts(path);
        JsonObject row = parse(Files.readAllLines(path).get(0));
        assertEquals(raw,row.get("raw_json"));
        JsonArray outputs = row.getAsJsonArray("outputs");
        assertEquals(1.1,row.getAsJsonArray("slots").get(1).getAsJsonObject().get("chance").getAsDouble(),0);
        assertEquals(4,outputs.size());
        double[] expected = {2.5,1.1,0.25,1.0};
        for (int i=0;i<expected.length;i++) {
            JsonPrimitive chance = outputs.get(i).getAsJsonObject().getAsJsonPrimitive("chance");
            assertTrue(chance.isNumber());
            assertEquals(expected[i],chance.getAsDouble(),0);
        }
        assertEquals(2,outputs.get(1).getAsJsonObject().get("count").getAsInt());
        assertEquals(500,outputs.get(3).getAsJsonObject().get("count").getAsInt());
    }

    @Test public void createChancesFollowOutputsWhenViewerReordersThem() throws IOException {
        for (String viewer : List.of("jei","emi","rei")) {
            Bridge bridge = new Bridge("fabric","test",Map.of(),true);
            JsonObject raw = obj("type","create:milling","results",List.of(
                    obj("item","demo:flour","chance",1.0),obj("item","demo:seed","chance",0.25)));
            JsonArray layout = new JsonArray();
            layout.add(Bridge.slot("item",true,0,0,0,18,18,List.of("demo:grain"),1));
            layout.add(Bridge.slot("item",false,1,36,0,18,18,List.of("demo:seed"),1));
            layout.add(Bridge.slot("item",false,2,54,0,18,18,List.of("demo:flour"),1));
            RecipeOutputs.tooltip(layout.get(1).getAsJsonObject(),"100%");
            RecipeOutputs.tooltip(layout.get(2).getAsJsonObject(),"5%");
            Path file = temp.newFile().toPath();
            try (BufferedWriter out = Files.newBufferedWriter(file)) {
                bridge.manager(out,"demo:mill",raw,new JsonArray());
                bridge.new Category(viewer,"create:milling","Mill",72,18).display(out,"demo:mill",layout);
            }
            bridge.applyLayouts(file);
            JsonObject row = parse(Files.readString(file));
            assertEquals(raw,row.get("raw_json"));
            JsonArray slots = row.getAsJsonArray("slots");
            assertEquals(0.25,slots.get(1).getAsJsonObject().get("chance").getAsDouble(),0);
            assertEquals(1.0,slots.get(2).getAsJsonObject().get("chance").getAsDouble(),0);
            assertEquals(0.25,row.getAsJsonArray("outputs").get(1).getAsJsonObject().get("chance").getAsDouble(),0);
        }
    }

    @Test public void viewerChanceIsOnlyAFallback() {
        JsonArray slots = new JsonArray();
        JsonObject slot = Bridge.slot("item",false,0,1,1,18,18,List.of("demo:seed"),1);
        RecipeOutputs.tooltip(slot,"Chance 12,5%");
        slots.add(slot);
        for (double chance : new double[]{0.25,1.0,2.5,1.1}) {
            JsonObject raw = obj("results",List.of(obj("item","demo:seed","chance",chance)));
            assertEquals(chance,RecipeOutputs.read(raw,slots).get(0).getAsJsonObject().get("chance").getAsDouble(),0);
        }
        assertEquals(2.5,RecipeOutputs.read(obj("chance",2.5),slots)
                .get(0).getAsJsonObject().get("chance").getAsDouble(),0);
        assertEquals(0.125,RecipeOutputs.read(obj("result","demo:seed"),slots)
                .get(0).getAsJsonObject().get("chance").getAsDouble(),0);
    }

    @Test public void createFluidVolumesSurviveViewerMerge() throws IOException {
        for (String loader : List.of("fabric","neoforge")) {
            boolean fabric = loader.equals("fabric");
            Bridge bridge = new Bridge(loader,"test",Map.of(),true);
            JsonObject raw = obj("type","create:mixing","ingredients",List.of(
                    obj("item","create:wheat_flour"),obj("fluid","minecraft:water","amount",fabric ? 81000 : 1000),
                    obj("fluid","minecraft:lava","amount",fabric ? 8100 : 100)),
                    "results",List.of(obj("fluid","create:tea","amount",fabric ? 27000 : 333)));
            String original = raw.toString();
            JsonArray display = new JsonArray();
            display.add(Bridge.slot("fluid",true,0,0,0,18,18,List.of("minecraft:lava"),78));
            display.add(Bridge.slot("fluid",true,1,20,0,18,18,List.of("minecraft:water"),753));
            display.add(Bridge.slot("fluid",false,2,60,0,18,18,List.of("create:tea"),253));
            Path file = temp.newFile().toPath();
            try (BufferedWriter out = Files.newBufferedWriter(file)) {
                bridge.manager(out,"create:test",raw,new JsonArray());
                bridge.new Category("jei","create:mixing","Mixing",100,45)
                        .display(out,"create:test",display);
            }
            bridge.applyLayouts(file);
            JsonObject row = parse(Files.readString(file));
            assertEquals(original,row.get("raw_json").toString());
            JsonArray merged = row.getAsJsonArray("slots");
            assertEquals(100,merged.get(0).getAsJsonObject().get("count").getAsInt());
            assertEquals(1000,merged.get(1).getAsJsonObject().get("count").getAsInt());
            assertEquals(333,merged.get(2).getAsJsonObject().get("count").getAsInt());
            assertEquals(333,row.getAsJsonArray("outputs").get(0).getAsJsonObject().get("count").getAsInt());
        }
    }

    @Test public void fabricFluidUnitsDependOnSource() {
        assertEquals(1000,FluidAmounts.millibuckets(81000));
        assertEquals(100,FluidAmounts.millibuckets(8100));
        assertEquals(2,FluidAmounts.millibuckets(122));
        assertEquals(1000,FluidAmounts.jeiFabric(61000,"create:automatic_brewing","0.5.1-i-build.1630"));
        assertEquals(100,FluidAmounts.jeiFabric(6325,"create:compacting","0.5.1-i"));
        assertEquals(100,FluidAmounts.jeiFabric(8100,"other:mixing","0.5.1-i"));
        assertEquals(1000,FluidAmounts.jeiFabric(81000,"create:mixing",null));
    }

    @Test public void sawmillChanceFollowsSawdustWithOrWithoutViewer() throws IOException {
        String id = "mekanism:sawing/planks";
        String stick = "minecraft:stick", dust = "mekanism:sawdust";
        JsonObject raw = obj("type","mekanism:sawing","input",obj("count",1,"tag","minecraft:planks"),
                "main_output",obj("count",6,"id",stick),"secondary_chance",0.25,
                "secondary_output",obj("count",1,"id",dust));
        for (String viewer : List.of("none","jei","emi","rei")) {
            Bridge bridge = new Bridge("neoforge","test",Map.of(),true);
            Path file = temp.newFile().toPath();
            try (BufferedWriter out = Files.newBufferedWriter(file)) {
                bridge.manager(out,id,raw,new JsonArray());
                if (!viewer.equals("none")) {
                    JsonArray layout = new JsonArray();
                    for (String item : viewer.equals("jei") ? List.of(stick,dust) : List.of(dust,stick)) {
                        var slot = Bridge.slot("item",false,layout.size(),18*layout.size(),0,18,18,List.of(item),1);
                        RecipeOutputs.tooltip(slot,"25%");
                        layout.add(slot);
                    }
                    bridge.new Category(viewer,"mekanism:sawing","Sawing",72,18).display(out,id,layout);
                }
            }
            bridge.applyLayouts(file);
            var row = parse(Files.readString(file));
            assertEquals(raw,row.get("raw_json"));
            var outputs = row.getAsJsonArray("outputs");
            assertEquals(stick,outputs.get(0).getAsJsonObject().get("id").getAsString());
            assertEquals(dust,outputs.get(1).getAsJsonObject().get("id").getAsString());
            for (var rows : List.of(outputs,row.getAsJsonArray("slots"))) {
                assertEquals(2,rows.size());
                for (var element : rows) {
                    var product = element.getAsJsonObject();
                    boolean primary = stick.equals(product.getAsJsonArray("entries").get(0).getAsString());
                    assertEquals(primary ? 6 : 1,product.get("count").getAsInt());
                    assertEquals(primary ? 1.0 : 0.25,product.get("chance").getAsDouble(),0);
                }
            }
        }
    }

    @Test public void secondaryOnlyDoesNotPassChanceToExtraViewerProducts() {
        var raw = obj("secondaryOutput",obj("id","demo:dust"),"secondaryChance",1.1);
        var slots = new JsonArray();
        slots.add(Bridge.slot("item",false,0,0,0,18,18,List.of("demo:extra"),1));
        var outputs = RecipeOutputs.read(raw,slots);
        assertEquals(1.1,outputs.get(0).getAsJsonObject().get("chance").getAsDouble(),0);
        assertEquals(1.0,outputs.get(1).getAsJsonObject().get("chance").getAsDouble(),0);
    }

    @Test public void chanceSources() {
        JsonObject raw = obj("result","demo:dust","chance",0.25,"secondary_output",obj("item","demo:seed"),
                "secondaryChance",1.1);
        JsonArray outputs = RecipeOutputs.read(raw,new JsonArray());
        assertEquals(0.25,outputs.get(0).getAsJsonObject().get("chance").getAsDouble(),0);
        assertEquals(1.1,outputs.get(1).getAsJsonObject().get("chance").getAsDouble(),0);
        raw = obj("results",Arrays.asList(obj("item","demo:dust","probability","25%"),
                obj("item","demo:dust","chance",2.5)));
        outputs = RecipeOutputs.read(raw,new JsonArray());
        assertEquals(0.25,outputs.get(0).getAsJsonObject().get("chance").getAsDouble(),0);
        assertEquals(2.5,outputs.get(1).getAsJsonObject().get("chance").getAsDouble(),0);
    }

    @Test public void craftingLayoutPublishedEvenWithoutNewDisplays() throws IOException {
        StringWriter text = new StringWriter();
        try (BufferedWriter out = new BufferedWriter(text)) {
            b.manager(out,"demo:id",obj("type","minecraft:crafting_shaped"),slots("demo:water"));
            Bridge.Category c = b.new Category("jei","minecraft:crafting","Crafting",90,90);
            c.display(out,"demo:id",slots("demo:water"));
            c.display(out,null,slots("demo:water"));
            assertEquals(1,b.categories.size());
            assertTrue(c.recipeTypes.contains(new JsonPrimitive("minecraft:crafting_shaped")));
            assertTrue(c.recipeTypes.contains(new JsonPrimitive("minecraft:crafting_shapeless")));
            c.display(out,null,slots("demo:oil"));
            assertEquals(1,b.categories.size());
            assertEquals(3,c.recipeTypes.size());
            assertEquals("minecraft:crafting",c.recipeTypes.get(0).getAsString());
        }
        assertEquals(2,text.toString().split(System.lineSeparator()).length);
    }

    @Test public void neoforgeCustomIngredientsExpandWithoutWarnings() throws IOException {
        JsonObject raw = obj("type","minecraft:crafting_shapeless","ingredients",List.of(
                obj("type","neoforge:components","items","minecraft:potion",
                        "components",obj("minecraft:potion_contents",obj("potion","minecraft:water")),"strict",true),
                obj("type","neoforge:compound","children",List.of(
                        obj("item","minecraft:coal"),obj("item","minecraft:charcoal"))),
                obj("type","neoforge:intersection","children",List.of(
                        List.of(obj("item","minecraft:iron_ingot"),obj("item","minecraft:gold_ingot")),
                        List.of(obj("item","minecraft:gold_ingot"),obj("item","minecraft:copper_ingot")))),
                obj("type","neoforge:difference",
                        "base",List.of(obj("item","minecraft:oak_planks"),obj("item","minecraft:spruce_planks")),
                        "subtracted",obj("item","minecraft:oak_planks"))),
                "result",obj("id","minecraft:chest","count",1));
        StringWriter data = new StringWriter();
        try (BufferedWriter writer = new BufferedWriter(data)) {
            b.manager(writer,"demo:neoforge_custom",raw,new JsonArray());
        }
        JsonObject row = parse(data.toString());
        assertEquals(raw,row.get("raw_json"));
        JsonArray slots = row.getAsJsonArray("slots");
        assertEquals(4,slots.size());
        assertEquals(List.of("minecraft:potion"),entryList(slots.get(0).getAsJsonObject()));
        assertEquals(List.of("minecraft:coal","minecraft:charcoal"),entryList(slots.get(1).getAsJsonObject()));
        assertEquals(List.of("minecraft:gold_ingot"),entryList(slots.get(2).getAsJsonObject()));
        assertEquals(List.of("minecraft:spruce_planks"),entryList(slots.get(3).getAsJsonObject()));
        assertFalse(b.caps.getAsJsonObject("recipes").has("warnings"));
        assertEquals("complete",b.caps.getAsJsonObject("recipes").get("status").getAsString());

        // When Snapshot.layout already resolved Ingredient.getItems() into slots, Resources must not duplicate them.
        Bridge withLayout = new Bridge("neoforge","21.1.219",Map.of(),true);
        JsonArray existing = new JsonArray();
        existing.add(Bridge.slot("item",true,0,0,0,18,18,List.of("minecraft:potion"),1));
        existing.add(Bridge.slot("item",true,1,18,0,18,18,List.of("minecraft:coal","minecraft:charcoal"),1));
        existing.add(Bridge.slot("item",true,2,36,0,18,18,List.of("minecraft:gold_ingot"),1));
        existing.add(Bridge.slot("item",true,3,54,0,18,18,List.of("minecraft:spruce_planks"),1));
        existing.add(Bridge.slot("item",false,4,90,18,18,18,List.of("minecraft:chest"),1));
        StringWriter layoutData = new StringWriter();
        try (BufferedWriter writer = new BufferedWriter(layoutData)) {
            withLayout.manager(writer,"demo:neoforge_custom_layout",raw,existing);
        }
        assertEquals(5,parse(layoutData.toString()).getAsJsonArray("slots").size());
        assertFalse(withLayout.caps.getAsJsonObject("recipes").has("warnings"));
        assertEquals("complete",withLayout.caps.getAsJsonObject("recipes").get("status").getAsString());
    }

    private static List<String> entryList(JsonObject slot) {
        List<String> list = new ArrayList<>();
        for (JsonElement e : slot.getAsJsonArray("entries")) list.add(e.getAsString());
        return list;
    }

    @Test public void informationalJeiCategoriesAreSkippedWithoutPartial() throws IOException {
        StringWriter text = new StringWriter();
        JsonArray inputOnly = new JsonArray();
        inputOnly.add(Bridge.slot("item",true,0,0,0,18,18,List.of("minecraft:coal"),1));
        try (BufferedWriter out = new BufferedWriter(text)) {
            for (String categoryId : List.of("jei:information","minecraft:fuel","minecraft:compostable",
                    "minecraft:grindstone","minecraft:tag_recipes/block/1","jei:tag_recipes/item")) {
                Bridge.Category c = b.new Category("jei",categoryId,categoryId,80,54);
                c.display(out,null,new JsonArray());
                c.display(out,null,inputOnly);
            }
        }
        assertEquals("",text.toString());
        assertFalse(b.caps.getAsJsonObject("recipes").has("warnings"));
        assertFalse(b.caps.getAsJsonObject("recipes").has("reason"));
        assertEquals("complete",b.caps.getAsJsonObject("recipes").get("status").getAsString());
    }

    @Test public void emptySpecialRecipesAreFilteredUnlessViewerProvidesDisplay() throws IOException {
        Path file = temp.newFile().toPath();
        JsonArray normalSlots = new JsonArray();
        normalSlots.add(Bridge.slot("item",true,0,0,0,18,18,List.of("minecraft:oak_planks"),1));
        normalSlots.add(Bridge.slot("item",false,1,90,18,18,18,List.of("minecraft:oak_button"),1));

        try (BufferedWriter out = Files.newBufferedWriter(file)) {
            for (String specialId : List.of("create:item_copying","mekanism:bin_extract",
                    "mekanism:bin_insert","mekanism:clear_configuration","minecraft:crafting_decorated_pot")) {
                b.manager(out,specialId,obj("type",specialId,"category","misc"),new JsonArray(),true);
            }
            b.manager(out,"demo:special_with_viewer",obj("type","demo:special_viewer"),new JsonArray(),true);
            b.manager(out,"demo:special_with_slots",obj("type","demo:special_slots"),normalSlots,true);
            b.manager(out,"minecraft:oak_button",obj("type","minecraft:crafting_shapeless",
                    "result",obj("id","minecraft:oak_button","count",1)),normalSlots,false);

            b.new Category("jei","minecraft:crafting","Crafting",90,90)
                    .display(out,"demo:special_with_viewer",normalSlots);
        }
        b.applyLayouts(file);
        List<String> lines = Files.readAllLines(file);
        assertEquals(3,lines.size());
        Set<String> ids = new HashSet<>();
        for (String line : lines) ids.add(parse(line).get("id").getAsString());
        assertEquals(Set.of("demo:special_with_viewer","demo:special_with_slots","minecraft:oak_button"),ids);
        assertEquals("complete",b.caps.getAsJsonObject("recipes").get("status").getAsString());
    }

    @Test public void nativeNamespaceCategoryBeatsForeignCompatCategoryRegardlessOfOrder() throws IOException {
        Path file = temp.newFile().toPath();
        JsonArray foreignSlots = new JsonArray();
        foreignSlots.add(Bridge.slot("item",true,0,35,36,18,18,List.of("demo:input"),1));
        foreignSlots.add(Bridge.slot("fluid",true,1,119,6,18,18,List.of("other_mod:xp"),50));
        foreignSlots.add(Bridge.slot("item",false,2,141,36,18,18,List.of("demo:output"),1));

        JsonArray nativeSlots = new JsonArray();
        nativeSlots.add(Bridge.slot("item",true,0,5,5,18,18,List.of("demo:input"),1));
        nativeSlots.add(Bridge.slot("item",false,1,36,5,18,18,List.of("demo:output"),1));

        try (BufferedWriter out = Files.newBufferedWriter(file)) {
            b.manager(out,"demo:infusion/by_type",
                    obj("type","alpha:infusion","result",obj("id","demo:output","count",1)),
                    new JsonArray(),false,null,"alpha:infusion");
            b.manager(out,"demo:infusion/by_station",
                    obj("type","beta:special_infusion","result",obj("id","demo:output","count",1)),
                    new JsonArray(),false,null,"alpha:infusion");

            var foreign = b.new Category("jei","other_mod:infusing","Foreign Infusing",177,66);
            foreign.display(out,"demo:infusion/by_type",foreignSlots);
            foreign.display(out,"demo:infusion/by_station",foreignSlots);

            var nativeCat = b.new Category("jei","alpha:table","Native Table",170,56);
            nativeCat.display(out,"demo:infusion/by_type",nativeSlots);
            nativeCat.display(out,"demo:infusion/by_station",nativeSlots);
        }
        b.applyLayouts(file);
        Map<String,JsonObject> rows = new HashMap<>();
        for (String line : Files.readAllLines(file)) {
            JsonObject row = parse(line);
            rows.put(row.get("id").getAsString(),row);
        }
        assertEquals("alpha:table",rows.get("demo:infusion/by_type").get("category_id").getAsString());
        assertEquals(2,rows.get("demo:infusion/by_type").getAsJsonArray("slots").size());
        assertEquals("alpha:table",rows.get("demo:infusion/by_station").get("category_id").getAsString());
        assertEquals(2,rows.get("demo:infusion/by_station").getAsJsonArray("slots").size());
    }

    @Test public void uniqueSignatureAttachesViewerSlotsAndCategoryWhenOriginalIdMissing() throws IOException {
        Path file = temp.newFile().toPath();
        JsonArray fallbackSlots = new JsonArray();
        fallbackSlots.add(Bridge.slot("item",true,0,0,0,18,18,List.of("demo:ore"),1));
        fallbackSlots.add(Bridge.slot("fluid",false,1,90,72,18,18,List.of("demo:molten"),1000));

        JsonArray viewerSlots = new JsonArray();
        viewerSlots.add(Bridge.slot("item",true,0,25,46,18,18,List.of("demo:ore"),1));
        viewerSlots.add(Bridge.slot("fluid",false,1,71,23,16,64,List.of("demo:molten"),1000));

        try (BufferedWriter out = Files.newBufferedWriter(file)) {
            b.manager(out,"pack:melter/ore",
                    obj("type","demo:melter_raw","result",obj("id","demo:molten","amount",1000)),
                    fallbackSlots,false,null,"demo:melter");
            b.new Category("jei","demo:melter_view","Melter",138,98)
                    .display(out,null,viewerSlots);
        }
        b.applyLayouts(file);
        List<String> lines = Files.readAllLines(file);
        assertEquals(1,lines.size());
        JsonObject row = parse(lines.get(0));
        assertEquals("pack:melter/ore",row.get("id").getAsString());
        assertEquals("demo:melter_view",row.get("category_id").getAsString());
        assertEquals("signature",row.get("layout_match").getAsString());
        assertEquals(64,row.getAsJsonArray("slots").get(1).getAsJsonObject().get("height").getAsInt());
    }

    @Test public void ambiguousSignatureDoesNotAttachViewerSlots() throws IOException {
        Path file = temp.newFile().toPath();
        JsonArray fallbackSlots = new JsonArray();
        fallbackSlots.add(Bridge.slot("item",true,0,0,0,18,18,List.of("demo:ore"),1));
        fallbackSlots.add(Bridge.slot("fluid",false,1,90,72,18,18,List.of("demo:molten"),1000));

        JsonArray viewerSlots = new JsonArray();
        viewerSlots.add(Bridge.slot("item",true,0,25,46,18,18,List.of("demo:ore"),1));
        viewerSlots.add(Bridge.slot("fluid",false,1,71,23,16,64,List.of("demo:molten"),1000));

        try (BufferedWriter out = Files.newBufferedWriter(file)) {
            b.manager(out,"pack:melter/one",
                    obj("type","demo:melter_raw","result",obj("id","demo:molten","amount",1000)),
                    fallbackSlots,false,null,"demo:melter");
            b.manager(out,"pack:melter/two",
                    obj("type","demo:melter_raw","result",obj("id","demo:molten","amount",1000)),
                    fallbackSlots,false,null,"demo:melter");
            b.new Category("jei","demo:melter_view","Melter",138,98)
                    .display(out,null,viewerSlots);
        }
        b.applyLayouts(file);
        for (String line : Files.readAllLines(file)) {
            JsonObject row = parse(line);
            assertFalse(row.has("category_id"));
            assertFalse(row.has("layout_match"));
        }
    }

    @Test public void uniqueEmptySlotRecipeMatchesViewerLayoutWithoutGuessingAmbiguity() throws IOException {
        Path file = temp.newFile().toPath();
        JsonArray uniqueViewer = new JsonArray();
        uniqueViewer.add(Bridge.slot("item",true,0,10,10,18,18,List.of("demo:gem"),1));
        uniqueViewer.add(Bridge.slot("item",false,1,64,17,18,18,List.of("demo:pickaxe"),1));

        JsonArray dupViewer = new JsonArray();
        dupViewer.add(Bridge.slot("item",true,0,10,10,18,18,List.of("demo:dust"),1));
        dupViewer.add(Bridge.slot("item",false,1,64,17,18,18,List.of("demo:shared"),1));

        try (BufferedWriter out = Files.newBufferedWriter(file)) {
            b.manager(out,"demo:altar/pickaxe",
                    obj("type","demo:altar_crafting","outputs",List.of(obj("id","demo:pickaxe","count",1))),
                    new JsonArray(),false,null,"demo:altar_crafting");
            b.manager(out,"demo:altar/shared_a",
                    obj("type","demo:altar_crafting","outputs",List.of(obj("id","demo:shared","count",1))),
                    new JsonArray(),false,null,"demo:altar_crafting");
            b.manager(out,"demo:altar/shared_b",
                    obj("type","demo:altar_crafting","outputs",List.of(obj("id","demo:shared","count",1))),
                    new JsonArray(),false,null,"demo:altar_crafting");

            var cat = b.new Category("jei","demo:altar_crafting","Altar",148,220);
            cat.display(out,null,uniqueViewer);
            cat.display(out,null,dupViewer);
        }
        b.applyLayouts(file);
        Map<String,JsonObject> byId = new HashMap<>();
        for (String line : Files.readAllLines(file)) {
            JsonObject row = parse(line);
            byId.put(row.get("id").getAsString(),row);
        }
        JsonObject matched = byId.get("demo:altar/pickaxe");
        assertEquals("demo:altar_crafting",matched.get("category_id").getAsString());
        assertEquals("output_unique",matched.get("layout_match").getAsString());
        assertEquals(2,matched.getAsJsonArray("slots").size());

        assertFalse(byId.get("demo:altar/shared_a").has("category_id"));
        assertFalse(byId.get("demo:altar/shared_b").has("category_id"));
    }

    @Test public void incompleteRecipeWithOutputAndEnergyMatchesUniqueViewerLayout() throws IOException {
        Path file = temp.newFile().toPath();
        JsonArray outputAndEnergy = new JsonArray();
        outputAndEnergy.add(Bridge.slot("item",false,0,90,18,18,18,List.of("demo:empowered"),1));
        outputAndEnergy.add(Bridge.slot("energy",true,1,0,72,18,18,List.of(),50000));

        JsonArray energyOnly = new JsonArray();
        energyOnly.add(Bridge.slot("energy",true,0,0,54,18,18,List.of(),20));

        JsonArray viewerEmpower = new JsonArray();
        viewerEmpower.add(Bridge.slot("item",true,0,10,10,18,18,List.of("demo:base"),1));
        viewerEmpower.add(Bridge.slot("item",true,1,30,10,18,18,List.of("demo:mod_a"),1));
        viewerEmpower.add(Bridge.slot("item",false,2,100,10,18,18,List.of("demo:empowered"),1));

        JsonArray viewerCompress = new JsonArray();
        viewerCompress.add(Bridge.slot("item",true,0,45,53,18,18,List.of("demo:block"),1));
        viewerCompress.add(Bridge.slot("item",false,1,93,53,18,18,List.of("demo:plate"),9));

        JsonArray viewerAmbiguous = new JsonArray();
        viewerAmbiguous.add(Bridge.slot("item",true,0,10,10,18,18,List.of("demo:dust"),1));
        viewerAmbiguous.add(Bridge.slot("item",false,1,100,10,18,18,List.of("demo:dup"),1));

        try (BufferedWriter out = Files.newBufferedWriter(file)) {
            b.manager(out,"demo:empower/item",
                    obj("type","demo:empower","energy",50000,"result",obj("id","demo:empowered","count",1)),
                    outputAndEnergy,false,null,"demo:empower");
            b.manager(out,"demo:compress/plate",
                    obj("type","demo:compress","energy",20,"result",obj("id","demo:plate","count",9)),
                    energyOnly,false,null,"demo:compress");
            b.manager(out,"demo:empower/dup_a",
                    obj("type","demo:empower","energy",50000,"result",obj("id","demo:dup","count",1)),
                    outputAndEnergy,false,null,"demo:empower");
            b.manager(out,"demo:empower/dup_b",
                    obj("type","demo:empower","energy",50000,"result",obj("id","demo:dup","count",1)),
                    outputAndEnergy,false,null,"demo:empower");

            var empowerCat = b.new Category("jei","demo:empower","Empower",135,80);
            empowerCat.display(out,null,viewerEmpower);
            empowerCat.display(out,null,viewerAmbiguous);

            b.new Category("jei","demo:compress","Compress",180,110)
                    .display(out,null,viewerCompress);
        }
        b.applyLayouts(file);
        Map<String,JsonObject> byId = new HashMap<>();
        for (String line : Files.readAllLines(file)) {
            JsonObject row = parse(line);
            byId.put(row.get("id").getAsString(),row);
        }

        JsonObject empowered = byId.get("demo:empower/item");
        assertEquals("demo:empower",empowered.get("category_id").getAsString());
        assertEquals("output_unique",empowered.get("layout_match").getAsString());
        assertEquals(4,empowered.getAsJsonArray("slots").size());

        JsonObject compressed = byId.get("demo:compress/plate");
        assertEquals("demo:compress",compressed.get("category_id").getAsString());
        assertEquals("output_unique",compressed.get("layout_match").getAsString());
        assertEquals(3,compressed.getAsJsonArray("slots").size());

        assertFalse(byId.get("demo:empower/dup_a").has("category_id"));
        assertFalse(byId.get("demo:empower/dup_b").has("category_id"));
    }

    @Test public void nativeSignatureAndOutputMatchesOverrideForeignIdMatch() throws IOException {
        Path file = temp.newFile().toPath();
        JsonArray foreignSlots = new JsonArray();
        foreignSlots.add(Bridge.slot("item",true,0,35,36,18,18,List.of("demo:base"),1));
        foreignSlots.add(Bridge.slot("fluid",true,1,119,6,18,18,List.of("other_mod:xp"),50));
        foreignSlots.add(Bridge.slot("item",false,2,141,36,18,18,List.of("demo:result_sig"),1));

        JsonArray nativeSigSlots = new JsonArray();
        nativeSigSlots.add(Bridge.slot("item",true,0,5,5,18,18,List.of("demo:base"),1));
        nativeSigSlots.add(Bridge.slot("item",false,1,36,5,18,18,List.of("demo:result_sig"),1));

        JsonArray foreignOutSlots = new JsonArray();
        foreignOutSlots.add(Bridge.slot("item",true,0,35,36,18,18,List.of("demo:catalyst"),1));
        foreignOutSlots.add(Bridge.slot("item",false,1,141,36,18,18,List.of("demo:result_out"),1));

        JsonArray nativeOutSlots = new JsonArray();
        nativeOutSlots.add(Bridge.slot("item",true,0,10,10,18,18,List.of("demo:catalyst"),1));
        nativeOutSlots.add(Bridge.slot("item",false,1,120,10,18,18,List.of("demo:result_out"),1));

        try (BufferedWriter out = Files.newBufferedWriter(file)) {
            b.manager(out,"demo:infusion/sig",
                    obj("type","alpha:infusion","result",obj("id","demo:result_sig","count",1)),
                    nativeSigSlots,false,null,"alpha:infusion");
            b.manager(out,"demo:infusion/out",
                    obj("type","alpha:table","result",obj("id","demo:result_out","count",1)),
                    new JsonArray(),false,null,"alpha:table");

            var foreign = b.new Category("jei","other_mod:infusing","Foreign",177,66);
            foreign.display(out,"demo:infusion/sig",foreignSlots);
            foreign.display(out,"demo:infusion/out",foreignOutSlots);

            var nativeSig = b.new Category("jei","alpha:enchanting","Native Enchanting",170,56);
            nativeSig.display(out,null,nativeSigSlots);

            var nativeOut = b.new Category("jei","alpha:table","Native Table",170,56);
            nativeOut.display(out,null,nativeOutSlots);
        }
        b.applyLayouts(file);
        Map<String,JsonObject> byId = new HashMap<>();
        for (String line : Files.readAllLines(file)) {
            JsonObject row = parse(line);
            byId.put(row.get("id").getAsString(),row);
        }
        JsonObject sigRow = byId.get("demo:infusion/sig");
        assertEquals("alpha:enchanting",sigRow.get("category_id").getAsString());
        assertEquals("signature",sigRow.get("layout_match").getAsString());
        assertEquals(2,sigRow.getAsJsonArray("slots").size());

        JsonObject outRow = byId.get("demo:infusion/out");
        assertEquals("alpha:table",outRow.get("category_id").getAsString());
        assertEquals("output_unique",outRow.get("layout_match").getAsString());
        assertEquals(2,outRow.getAsJsonArray("slots").size());
    }

    @Test public void sameNamespaceIdMatchWithEmptyInputBeatsForeignCategory() throws IOException {
        Path file = temp.newFile().toPath();
        JsonArray foreignSlots = new JsonArray();
        foreignSlots.add(Bridge.slot("item",true,0,35,36,18,18,List.of("demo:in"),1));
        foreignSlots.add(Bridge.slot("item",false,1,141,36,18,18,List.of("demo:out"),1));

        JsonArray nativeSlots = new JsonArray();
        nativeSlots.add(Bridge.slot("item",true,0,5,5,18,18,List.of(),1));
        nativeSlots.add(Bridge.slot("item",false,1,36,5,18,18,List.of("demo:out"),1));

        try (BufferedWriter out = Files.newBufferedWriter(file)) {
            b.manager(out,"demo:infusion/empty",
                    obj("type","alpha:infusion","result",obj("id","demo:out","count",1)),
                    new JsonArray(),false,null,"alpha:infusion");
            b.new Category("jei","other_mod:infusing","Foreign",177,66)
                    .display(out,"demo:infusion/empty",foreignSlots);
            b.new Category("jei","alpha:enchanting","Native",170,56)
                    .display(out,"demo:infusion/empty",nativeSlots);
        }
        b.applyLayouts(file);
        JsonObject row = parse(Files.readString(file));
        assertEquals("alpha:enchanting",row.get("category_id").getAsString());
    }

    @Test public void physicalSignatureMatchesWhenManagerHasEnergyAndViewerDoesNot() throws IOException {
        Path file = temp.newFile().toPath();
        JsonArray managerSlots = new JsonArray();
        managerSlots.add(Bridge.slot("item",true,0,0,0,18,18,List.of("demo:ore"),1));
        managerSlots.add(Bridge.slot("fluid",true,1,18,0,18,18,List.of("demo:acid"),250));
        managerSlots.add(Bridge.slot("item",false,2,90,18,18,18,List.of("demo:lens"),1));
        managerSlots.add(Bridge.slot("energy",true,3,0,54,18,18,List.of(),6000));

        JsonArray viewerSlots = new JsonArray();
        viewerSlots.add(Bridge.slot("item",true,0,24,18,18,18,List.of("demo:ore"),1));
        viewerSlots.add(Bridge.slot("fluid",true,1,33,32,12,47,List.of("demo:acid"),250));
        viewerSlots.add(Bridge.slot("item",false,2,119,16,18,18,List.of("demo:lens"),1));

        try (BufferedWriter out = Files.newBufferedWriter(file)) {
            b.manager(out,"demo:chamber/lens",
                    obj("type","demo:chamber","output",obj("id","demo:lens","count",1)),
                    managerSlots,false,null,"demo:chamber");
            b.new Category("jei","demo:chamber","Chamber",160,82)
                    .display(out,null,viewerSlots);
        }
        b.applyLayouts(file);
        List<String> lines = Files.readAllLines(file);
        assertEquals(1,lines.size());
        JsonObject row = parse(lines.get(0));
        assertEquals("demo:chamber/lens",row.get("id").getAsString());
        assertEquals("demo:chamber",row.get("category_id").getAsString());
        assertEquals("signature",row.get("layout_match").getAsString());
        assertEquals(4,row.getAsJsonArray("slots").size());
        assertEquals(47,row.getAsJsonArray("slots").get(1).getAsJsonObject().get("height").getAsInt());
    }

    @Test public void uniqueCompleteRecipeMatchesOutputWhenViewerOmitsIdAndSignatureDiffers() throws IOException {
        Path file = temp.newFile().toPath();
        JsonObject rawUnique = obj("type","demo:chamber",
                "input",List.of(obj("tag","c:glass_panes")),
                "inputFluid",obj("id","demo:latex","amount",250),
                "output",obj("id","demo:brown_lens","count",1));
        JsonObject rawDupA = obj("type","demo:chamber",
                "input",List.of(obj("item","demo:a")),
                "output",obj("id","demo:shared_lens","count",1));
        JsonObject rawDupB = obj("type","demo:chamber",
                "input",List.of(obj("item","demo:b")),
                "output",obj("id","demo:shared_lens","count",1));

        JsonArray viewerUnique = new JsonArray();
        viewerUnique.add(Bridge.slot("item",true,0,24,18,18,18,List.of("minecraft:glass_pane","minecraft:brown_stained_glass_pane"),1));
        viewerUnique.add(Bridge.slot("fluid",true,1,33,32,12,47,List.of("demo:latex"),250));
        viewerUnique.add(Bridge.slot("item",false,2,119,16,18,18,List.of("demo:brown_lens"),1));

        JsonArray viewerDup = new JsonArray();
        viewerDup.add(Bridge.slot("item",true,0,24,18,18,18,List.of("demo:c"),1));
        viewerDup.add(Bridge.slot("item",false,1,119,16,18,18,List.of("demo:shared_lens"),1));

        try (BufferedWriter out = Files.newBufferedWriter(file)) {
            b.manager(out,"demo:chamber/brown_lens",rawUnique,new JsonArray(),false,null,"demo:chamber");
            b.manager(out,"demo:chamber/dup_a",rawDupA,new JsonArray(),false,null,"demo:chamber");
            b.manager(out,"demo:chamber/dup_b",rawDupB,new JsonArray(),false,null,"demo:chamber");
            var cat = b.new Category("jei","demo:chamber","Chamber",160,82);
            cat.display(out,null,viewerUnique);
            cat.display(out,null,viewerDup);
        }
        b.applyLayouts(file);
        Map<String,JsonObject> byId = new HashMap<>();
        for (String line : Files.readAllLines(file)) {
            JsonObject row = parse(line);
            byId.put(row.get("id").getAsString(),row);
        }
        JsonObject unique = byId.get("demo:chamber/brown_lens");
        assertEquals("demo:chamber",unique.get("category_id").getAsString());
        assertEquals("output_unique",unique.get("layout_match").getAsString());
        assertEquals(3,unique.getAsJsonArray("slots").size());
        assertEquals("fluid",unique.getAsJsonArray("slots").get(1).getAsJsonObject().get("kind").getAsString());
        assertFalse(byId.get("demo:chamber/dup_a").has("category_id"));
        assertFalse(byId.get("demo:chamber/dup_b").has("category_id"));
    }

    @Test public void inputFluidAndOutputFluidAreParsedAsFluidSlotsAndOutputs() throws IOException {
        JsonObject raw = obj("type","demo:chamber",
                "inputFluid",obj("id","demo:latex","amount",250),
                "outputFluid",obj("id","demo:rubber","amount",100));
        StringWriter data = new StringWriter();
        try (BufferedWriter out = new BufferedWriter(data)) {
            b.manager(out,"demo:chamber/fluids",raw,new JsonArray());
        }
        JsonObject row = parse(data.toString());
        JsonArray slots = row.getAsJsonArray("slots");
        assertEquals(2,slots.size());
        assertEquals("fluid",slots.get(0).getAsJsonObject().get("kind").getAsString());
        assertEquals("input",slots.get(0).getAsJsonObject().get("role").getAsString());
        assertEquals(250,slots.get(0).getAsJsonObject().get("amount").getAsInt());
        assertEquals("fluid",slots.get(1).getAsJsonObject().get("kind").getAsString());
        assertEquals("output",slots.get(1).getAsJsonObject().get("role").getAsString());
        assertEquals(100,slots.get(1).getAsJsonObject().get("amount").getAsInt());
        JsonArray outputs = row.getAsJsonArray("outputs");
        assertEquals(1,outputs.size());
        assertEquals("fluid",outputs.get(0).getAsJsonObject().get("kind").getAsString());
        assertEquals("demo:rubber",outputs.get(0).getAsJsonObject().get("id").getAsString());
        assertEquals(100,outputs.get(0).getAsJsonObject().get("amount").getAsInt());
    }

    @Test public void inputArrayOfTagsAndItemsIsParsedIntoInputSlots() throws IOException {
        JsonObject raw = obj("type","demo:chamber_machine",
                "input",List.of(
                        obj("tag","c:glass_panes"),
                        obj("tag","c:glass_panes"),
                        obj("item","minecraft:brown_dye")),
                "inputFluid",obj("fluid","demo:latex","amount",250),
                "output",obj("id","demo:brown_lens","count",1));
        StringWriter data = new StringWriter();
        try (BufferedWriter out = new BufferedWriter(data)) {
            b.manager(out,"demo:chamber_machine/brown_lens",raw,new JsonArray());
        }
        JsonObject row = parse(data.toString());
        JsonArray slots = row.getAsJsonArray("slots");
        assertEquals(4,slots.size());
        int itemInputs = 0, glassTags = 0, dyeItems = 0, fluidInputs = 0;
        for (JsonElement element : slots) {
            JsonObject slot = element.getAsJsonObject();
            String kind = slot.get("kind").getAsString();
            String role = slot.get("role").getAsString();
            if ("item".equals(kind) && "input".equals(role)) {
                itemInputs++;
                if (slot.has("tag") && "c:glass_panes".equals(slot.get("tag").getAsString())) glassTags++;
                if (slot.getAsJsonArray("entries").contains(new JsonPrimitive("minecraft:brown_dye"))) dyeItems++;
            } else if ("fluid".equals(kind) && "input".equals(role)) {
                fluidInputs++;
                assertEquals(250,slot.get("amount").getAsInt());
            }
        }
        assertEquals(3,itemInputs);
        assertEquals(2,glassTags);
        assertEquals(1,dyeItems);
        assertEquals(1,fluidInputs);
    }

    @Test public void sameNamespaceOutputUniqueMatchesWhenCategoryDiffersFromRecipeType() throws IOException {
        Path file = temp.newFile().toPath();
        JsonObject rawUnique = obj("type","alpha:dissolution_chamber",
                "input",List.of(obj("tag","c:glass_panes"),obj("tag","c:dyes/brown")),
                "inputFluid",obj("fluid","alpha:latex","amount",250),
                "output",obj("id","alpha:brown_lens","count",1));
        JsonObject rawAmbigA = obj("type","alpha:dissolution_chamber",
                "input",List.of(obj("item","alpha:a")),
                "output",obj("id","alpha:shared","count",1));
        JsonObject rawAmbigB = obj("type","alpha:other_machine",
                "input",List.of(obj("item","alpha:b")),
                "output",obj("id","alpha:shared","count",1));
        JsonObject rawProtected = obj("type","alpha:exact_type",
                "input",List.of(obj("tag","c:ingots/iron")),
                "output",obj("id","alpha:protected","count",1));

        JsonArray viewerUnique = new JsonArray();
        viewerUnique.add(Bridge.slot("item",true,0,23,10,18,18,List.of("minecraft:glass_pane","minecraft:brown_stained_glass_pane"),1));
        viewerUnique.add(Bridge.slot("item",true,1,69,32,18,18,List.of("minecraft:brown_dye"),1));
        viewerUnique.add(Bridge.slot("fluid",true,2,48,35,18,18,List.of("alpha:latex"),250));
        viewerUnique.add(Bridge.slot("item",false,3,118,15,18,18,List.of("alpha:brown_lens"),1));

        JsonArray viewerAmbig = new JsonArray();
        viewerAmbig.add(Bridge.slot("item",true,0,23,10,18,18,List.of("alpha:c"),1));
        viewerAmbig.add(Bridge.slot("item",false,1,118,15,18,18,List.of("alpha:shared"),1));

        JsonArray viewerExact = new JsonArray();
        viewerExact.add(Bridge.slot("item",true,0,12,12,18,18,List.of("minecraft:iron_ingot"),1));
        viewerExact.add(Bridge.slot("item",false,1,80,12,18,18,List.of("alpha:protected"),1));

        JsonArray viewerAlias = new JsonArray();
        viewerAlias.add(Bridge.slot("item",true,0,23,10,18,18,List.of("minecraft:iron_ingot"),1));
        viewerAlias.add(Bridge.slot("item",false,1,118,15,18,18,List.of("alpha:protected"),1));

        try (BufferedWriter out = Files.newBufferedWriter(file)) {
            b.manager(out,"alpha:dissolution_chamber/brown_lens",rawUnique,new JsonArray(),false,null,"alpha:dissolution_chamber");
            b.manager(out,"alpha:dissolution_chamber/shared",rawAmbigA,new JsonArray(),false,null,"alpha:dissolution_chamber");
            b.manager(out,"alpha:other_machine/shared",rawAmbigB,new JsonArray(),false,null,"alpha:other_machine");
            b.manager(out,"alpha:exact_type/protected",rawProtected,new JsonArray(),false,null,"alpha:exact_type");

            var aliasCat = b.new Category("jei","alpha:dissolution","Dissolution",160,82);
            aliasCat.display(out,null,viewerUnique);
            aliasCat.display(out,null,viewerAmbig);
            aliasCat.display(out,null,viewerAlias);

            var exactCat = b.new Category("jei","alpha:exact_type","Exact",120,60);
            exactCat.display(out,"alpha:exact_type/protected",viewerExact);
        }
        b.applyLayouts(file);
        Map<String,JsonObject> byId = new HashMap<>();
        for (String line : Files.readAllLines(file)) {
            JsonObject row = parse(line);
            byId.put(row.get("id").getAsString(),row);
        }

        JsonObject matched = byId.get("alpha:dissolution_chamber/brown_lens");
        assertEquals("alpha:dissolution",matched.get("category_id").getAsString());
        assertEquals("output_unique",matched.get("layout_match").getAsString());
        assertEquals(4,matched.getAsJsonArray("slots").size());

        assertFalse(byId.get("alpha:dissolution_chamber/shared").has("category_id"));
        assertFalse(byId.get("alpha:other_machine/shared").has("category_id"));

        JsonObject protectedRow = byId.get("alpha:exact_type/protected");
        assertEquals("alpha:exact_type",protectedRow.get("category_id").getAsString());
        assertFalse(protectedRow.has("layout_match"));
    }

    @Test public void singleObjectItemInputMatchesByUniqueInputWhenOutputsDiffer() throws IOException {
        Path file = temp.newFile().toPath();
        JsonObject raw = obj("type","alpha:fluid_extractor",
                "input",obj("item","minecraft:jungle_log"),
                "output",obj("id","alpha:latex","amount",2),
                "result",obj("Name","minecraft:stripped_jungle_log"));
        JsonArray viewer = new JsonArray();
        viewer.add(Bridge.slot("item",true,0,20,20,18,18,List.of("minecraft:jungle_log"),1));
        viewer.add(Bridge.slot("item",false,1,60,20,18,18,List.of("minecraft:stripped_jungle_log"),1));
        viewer.add(Bridge.slot("fluid",false,2,100,10,18,36,List.of("alpha:latex"),2));

        try (BufferedWriter out = Files.newBufferedWriter(file)) {
            b.manager(out,"alpha:fluid_extractor/jungle",raw,new JsonArray(),false,null,"alpha:fluid_extractor");
            b.new Category("jei","alpha:fluid_extractor","Extractor",140,60)
                    .display(out,null,viewer);
        }
        b.applyLayouts(file);
        List<String> lines = Files.readAllLines(file);
        assertEquals(1,lines.size());
        JsonObject row = parse(lines.get(0));
        assertEquals("alpha:fluid_extractor/jungle",row.get("id").getAsString());
        assertEquals("alpha:fluid_extractor",row.get("category_id").getAsString());
        assertEquals("input_unique",row.get("layout_match").getAsString());
        assertEquals(3,row.getAsJsonArray("slots").size());
    }

    @Test public void ambiguousNamespaceOutputsDisambiguateByConcreteInputs() throws IOException {
        Path file = temp.newFile().toPath();
        JsonObject rawA = obj("type","alpha:dissolution_chamber",
                "input",List.of(
                        obj("item","minecraft:redstone"),
                        obj("item","minecraft:glass_pane"),
                        obj("tag","c:gears/diamond"),
                        obj("item","minecraft:sugar")),
                "inputFluid",obj("fluid","alpha:latex","amount",1000),
                "output",obj("id","alpha:speed_addon_tier_2","count",1));
        JsonObject rawB = obj("type","alpha:dissolution_chamber",
                "input",List.of(
                        obj("tag","c:dusts/redstone"),
                        obj("tag","c:glass_panes/colorless"),
                        obj("tag","c:gears/diamond"),
                        obj("item","alpha:speed_addon_tier_1"),
                        obj("item","minecraft:sugar")),
                "inputFluid",obj("fluid","alpha:latex","amount",1000),
                "output",obj("id","alpha:speed_addon_tier_2","count",1));

        JsonArray viewerA = new JsonArray();
        viewerA.add(Bridge.slot("item",true,0,10,10,18,18,List.of("minecraft:redstone"),1));
        viewerA.add(Bridge.slot("item",true,1,28,10,18,18,List.of("minecraft:glass_pane"),1));
        viewerA.add(Bridge.slot("item",true,2,46,10,18,18,List.of("alpha:diamond_gear"),1));
        viewerA.add(Bridge.slot("item",true,3,64,10,18,18,List.of("minecraft:sugar"),1));
        viewerA.add(Bridge.slot("fluid",true,4,46,28,18,18,List.of("alpha:latex"),1000));
        viewerA.add(Bridge.slot("item",false,5,110,18,18,18,List.of("alpha:speed_addon_tier_2"),1));

        JsonArray viewerB = new JsonArray();
        viewerB.add(Bridge.slot("item",true,0,10,10,18,18,List.of("minecraft:redstone"),1));
        viewerB.add(Bridge.slot("item",true,1,28,10,18,18,List.of("minecraft:glass_pane","minecraft:white_stained_glass_pane"),1));
        viewerB.add(Bridge.slot("item",true,2,46,10,18,18,List.of("alpha:diamond_gear"),1));
        viewerB.add(Bridge.slot("item",true,3,64,10,18,18,List.of("alpha:speed_addon_tier_1"),1));
        viewerB.add(Bridge.slot("item",true,4,82,10,18,18,List.of("minecraft:sugar"),1));
        viewerB.add(Bridge.slot("fluid",true,5,46,28,18,18,List.of("alpha:latex"),1000));
        viewerB.add(Bridge.slot("item",false,6,110,18,18,18,List.of("alpha:speed_addon_tier_2"),1));

        try (BufferedWriter out = Files.newBufferedWriter(file)) {
            b.manager(out,"alpha:dissolution_chamber/speed_addon_tier_2",rawA,new JsonArray(),false,null,"alpha:dissolution_chamber");
            b.manager(out,"alpha:dissolution_chamber/alpha.speed_addon_tier_2",rawB,new JsonArray(),false,null,"alpha:dissolution_chamber");
            var cat = b.new Category("jei","alpha:dissolution","Dissolution",160,82);
            cat.display(out,null,viewerA);
            cat.display(out,null,viewerB);
        }
        b.applyLayouts(file);
        List<String> lines = Files.readAllLines(file);
        assertEquals(2,lines.size());
        Map<String,JsonObject> byId = new HashMap<>();
        for (String line : lines) {
            JsonObject row = parse(line);
            byId.put(row.get("id").getAsString(),row);
        }
        JsonObject matchedA = byId.get("alpha:dissolution_chamber/speed_addon_tier_2");
        assertEquals("alpha:dissolution",matchedA.get("category_id").getAsString());
        assertEquals("output_unique",matchedA.get("layout_match").getAsString());
        assertEquals(6,matchedA.getAsJsonArray("slots").size());

        JsonObject matchedB = byId.get("alpha:dissolution_chamber/alpha.speed_addon_tier_2");
        assertEquals("alpha:dissolution",matchedB.get("category_id").getAsString());
        assertEquals("output_unique",matchedB.get("layout_match").getAsString());
        assertEquals(7,matchedB.getAsJsonArray("slots").size());
    }

    @Test public void tooltipIgnoresSignedPercentages() {
        for (String line : List.of(
                "Processing Time Reduction: -10%",
                "+10% Knockback Resistance",
                "Energy Efficiency: \u221215%",
                "Speed: +25,5%")) {
            JsonObject slot = Bridge.slot("item",false,0,0,0,18,18,List.of("demo:addon"),1);
            RecipeOutputs.tooltip(slot,line);
            assertFalse("Should ignore signed percentage in: " + line,slot.has("chance"));
        }
        JsonObject chanceSlot = Bridge.slot("item",false,0,0,0,18,18,List.of("demo:dust"),1);
        RecipeOutputs.tooltip(chanceSlot,"Chance: 12,5%");
        assertEquals(0.125,chanceSlot.get("chance").getAsDouble(),0.0);
    }

    @Test public void informationalCategoriesSkipVanillaAnvilAndBrewingButKeepModdedCrafters() {
        assertTrue(Bridge.informationalCategory("minecraft:anvil"));
        assertTrue(Bridge.informationalCategory("minecraft:brewing"));
        assertTrue(Bridge.informationalCategory("minecraft:grindstone"));
        assertFalse(Bridge.informationalCategory("mysticalagriculture:enchanter"));
        assertFalse(Bridge.informationalCategory("enderio:enchanting"));
        assertFalse(Bridge.informationalCategory("apothic_enchanting:enchanting"));
    }
}
