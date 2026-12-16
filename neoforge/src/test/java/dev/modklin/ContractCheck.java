package dev.modklin;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.function.Predicate;
import java.util.stream.Stream;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceProvider;

public final class ContractCheck implements Source {
    private static Variant item(String id) {
        return new Variant(id, 1, null, null, null);
    }

    private static Slot slot(String tag, Variant... variants) {
        return Slot.create(0, 0, 18, 18, "input", List.of(variants), tag, variants[0].count(), 1);
    }

    private static Resource resource(String text) {
        return new Resource(null, () -> new ByteArrayInputStream(text.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    }

    private static void resources() throws IOException {
        var id = ResourceLocation.parse("test:folder/upgrade");
        var first = id.withPath("recipe/folder/upgrade.json");
        var second = id.withPath("recipes/folder/upgrade.json");
        var valid = resource("{\"type\":\"test:upgrade\"}");
        var both = ResourceProvider.fromMap(Map.of(first, valid, second, resource("{}")));
        assert Dump.readRecipe(both, id).get("type").getAsString().equals("test:upgrade");
        var legacy = ResourceProvider.fromMap(Map.of(first, resource("["), second, valid));
        assert Dump.readRecipe(legacy, id).has("type");
        try {
            Dump.readRecipe(ResourceProvider.EMPTY, id);
            throw new AssertionError("Missing resource accepted");
        } catch (IOException expected) {
            assert expected.getMessage().contains(id.toString());
        }
    }

    private static Resource theme(String pack, String text) {
        return new Resource(null, () -> resource(text).open()) {
            public String sourcePackId() { return pack; }
        };
    }

    private static void quests() throws IOException {
        var root = Files.createTempDirectory(Path.of("."), "contract-");
        try {
            var quests = root.resolve("quests");
            Files.createDirectories(quests.resolve("chapters"));
            Files.writeString(quests.resolve("chapters/a.snbt"),
                "{image:\"demo:textures/x.png\", other:\"demo:textures/missing.png\"}");
            var png = resource("bytes");
            var files = Map.of(
                ResourceLocation.parse("ftbquests:textures/shapes/custom/outline.png"), png,
                ResourceLocation.parse("ftbquests:textures/gui/a.png"), png,
                ResourceLocation.parse("ftbquests:textures/tasks/a.png"), png,
                ResourceLocation.parse("ftblibrary:textures/icons/sub/a.png"), png,
                ResourceLocation.parse("demo:textures/x.png"), png,
                ResourceLocation.parse("demo:textures/bg.png"), png,
                ResourceLocation.parse("demo:textures/../unsafe.png"), png,
                ResourceLocation.parse("demo:textures/broken.png"), new Resource(null, () -> { throw new IOException("test"); }));
            var manager = new ResourceManager() {
                public Set<String> getNamespaces() { return Set.of(); }
                public Stream<PackResources> listPacks() { return Stream.empty(); }
                public Optional<Resource> getResource(ResourceLocation id) { return Optional.ofNullable(files.get(id)); }
                public List<Resource> getResourceStack(ResourceLocation id) {
                    assert id.toString().equals("ftbquests:ftb_quests_theme.txt");
                    return List.of(theme("base", "[*]\ncolor: red\n[chapter]\na: 1\nb: 2"),
                        theme("pack", "color: #fff\n# skip: 1\n// skip: 2\nbg: demo:textures/bg.png\n"
                            + "[chapter]\na: 3\nicon: demo:textures/x.png\n[*]\nextra: demo:textures/../unsafe.png demo:textures/broken.png"));
                }
                public Map<ResourceLocation,Resource> listResources(String dir, Predicate<ResourceLocation> filter) {
                    var found = new HashMap<ResourceLocation,Resource>();
                    files.forEach((id, file) -> {
                        if (id.getPath().startsWith(dir + "/") && filter.test(id)) found.put(id, file);
                    });
                    return found;
                }
                public Map<ResourceLocation,List<Resource>> listResourceStacks(String dir, Predicate<ResourceLocation> filter) {
                    throw new UnsupportedOperationException();
                }
            };
            var summary = FtbQuestsUiDumper.export(root, quests, manager, true);
            assert summary.contains("shapes 1, textures 6");
            var manifest = root.resolve("ftbquests_ui.json");
            var ui = com.google.gson.JsonParser.parseString(Files.readString(manifest)).getAsJsonObject();
            assert ui.get("theme_sources").toString().equals("[\"base\",\"pack\"]");
            assert ui.getAsJsonObject("theme_defaults").size() == 3;
            assert ui.getAsJsonObject("theme_defaults").get("color").getAsString().equals("#fff");
            var chapter = ui.getAsJsonObject("theme_sections").getAsJsonObject("chapter");
            assert chapter.get("a").getAsInt() == 3 && chapter.get("b").getAsInt() == 2;
            var shape = ui.getAsJsonObject("shapes").getAsJsonObject("custom");
            assert shape.size() == 1 && Files.readString(root.resolve(shape.get("outline").getAsString())).equals("bytes");
            assert ui.getAsJsonObject("gui_textures").size() == 3;
            assert ui.getAsJsonObject("referenced_textures").size() == 2;
            assert ui.getAsJsonArray("missing_textures").size() == 3;
            assert Files.notExists(root.resolve("ftbquests_assets/referenced/demo/unsafe.png"));
            FtbQuestsUiDumper.export(root, quests, null, false);
            assert Files.notExists(root.resolve("ftbquests_assets"));
            assert Files.readString(manifest).strip().equals("{\"ftb_quests_present\":false}");
        } finally {
            Dump.deletePrevious(root);
        }
    }

    private static void cleanup() throws IOException {
        var root = Files.createTempDirectory(Path.of("."), "contract-");
        var current = Files.writeString(root.resolve("icon.png"), "current");
        var old = root.resolve("previous-test");
        Files.createDirectories(old.resolve("icons"));
        var icon = old.resolve("icons/icon.png");
        try {
            Files.createLink(icon, current);
        } catch (UnsupportedOperationException | IOException unsupported) {
            Files.copy(current, icon);
        }
        Dump.deletePrevious(old);
        assert Files.notExists(old) && Files.readString(current).equals("current");
        Files.delete(current);
        Files.delete(root);
    }

    private static void resolver() {
        var real = ResourceLocation.parse("create:crushing/ore");
        for (String id : List.of("toomanyrecipeviewers:/create/crushing/ore", "jei:/machine/create/crushing/ore",
                "rei:create/crushing/ore", "almostunified:/create/crushing/ore", "emi:/create/crushing/ore",
                "create:/crushing/ore", "create:/machine/crushing/ore")) {
            assert RecipeIndex.unwrap(ResourceLocation.parse(id)).contains(real) : id;
        }
        assert RecipeIndex.unwrap(null).isEmpty();
        assert RecipeIndex.unwrap(real).isEmpty();
        assert RecipeIndex.unwrap(ResourceLocation.parse("test:/machine_grouped/path/0")).isEmpty();

        var a = item("test:a");
        var b = item("test:b");
        var shown = List.of(slot(null, a, b));
        assert RecipeIndex.covers(shown, List.of(List.of(slot(null, a)), List.of(slot(null, b))));
        assert !RecipeIndex.covers(shown, List.of(List.of(slot(null, a)), List.of(slot(null, a))));
        assert !RecipeIndex.covers(shown, List.of(shown, shown));

        String type = "test:mixing";
        var json = com.google.gson.JsonParser.parseString("""
            {"ingredients":[{"item":"test:a"},{"fluid":"test:water","amount":250}],
             "results":[{"id":"test:b"},{"id":"test:steam","amount":100,"chance":0.5}]}
            """).getAsJsonObject();
        var water = slot(null, new Variant("test:water", 250, null, null, "fluid"));
        var result = Slot.create(4, 8, 18, 18, "output", List.of(b), null, 1, 1);
        var steam = Slot.create(8, 8, 18, 18, "output",
            List.of(new Variant("test:steam", 100, null, null, "fluid")), null, 100, 0.5);
        var signature = RecipeSignature.json(type, json, null);
        var slots = List.of(result, steam, water, slot(null, a));
        assert signature.equals(RecipeSignature.from(type, slots));
        assert !signature.equals(RecipeSignature.from("test:other", slots));
        assert !signature.equals(RecipeSignature.from(type, List.of(result, steam, water, water, slot(null, a))));
        json.getAsJsonArray("ingredients").get(1).getAsJsonObject().addProperty("amount", 251);
        assert !signature.equals(RecipeSignature.json(type, json, null));
    }

    private static void lootTables() {
        var ids = List.of("z:blocks/ore", "a:gameplay/fishing/junk", "a:entities/mob",
            "a:chests/city", "a:archaeology/desert", "a:blocks", "a:custom/chests/item");
        assert RegistryDump.loot(ids.stream().map(ResourceLocation::parse).toList()).equals(List.of(
            new RegistryDump.Loot("a:archaeology/desert", "archaeology"),
            new RegistryDump.Loot("a:blocks", "other"),
            new RegistryDump.Loot("a:chests/city", "chest"),
            new RegistryDump.Loot("a:custom/chests/item", "other"),
            new RegistryDump.Loot("a:entities/mob", "entity"),
            new RegistryDump.Loot("a:gameplay/fishing/junk", "gameplay"),
            new RegistryDump.Loot("z:blocks/ore", "block")));
    }

    public static void main(String[] args) throws IOException {
        quests();
        lootTables();
        resolver();
        resources();
        cleanup();
        for (String suffix : List.of("", "/source/0", "/17")) {
            String path = "/backpack_tier_upgrade_grouped/diamond_backpack" + suffix;
            assert "diamond_backpack".equals(RecipeIndex.groupedPath(path));
        }
        assert RecipeIndex.groupedPath("/other/diamond_backpack") == null;
        var a = item("test:a");
        var b = item("test:b");
        var group = slot("#test:both", a, b);
        var fluid = new Variant("test:water", 250, null, null, "fluid");
        var gas = new Variant("test:gas", 50, null, null, "test.Gas");
        assert group.kind().equals("item_tag") && group.entries().equals(List.of("#test:both"));
        assert slot(null, a).kind().equals("item");
        assert slot(null, fluid).kind().equals("fluid") && slot(null, fluid).count() == 250;
        assert slot("#test:liquid", fluid).kind().equals("fluid_tag");
        assert slot(null, gas).kind().equals("other") && slot(null, gas).raw_type().equals("test.Gas");
        assert slot(null, a, fluid).kind().equals("other");
        int[] assignment = new int[2];
        var inputs = List.of(group, slot(null, a));
        assert RecipeIndex.assignAll(inputs, List.of(List.of(a), List.of(b)), assignment);
        assert assignment[0] == 1 && assignment[1] == 0;
        assert !RecipeIndex.assignAll(inputs, List.of(List.of(b), List.of(b)), assignment);
        assert RecipeIndex.isTable("emi:fuel") && !RecipeIndex.isTable("test:fuel");
    }
}
