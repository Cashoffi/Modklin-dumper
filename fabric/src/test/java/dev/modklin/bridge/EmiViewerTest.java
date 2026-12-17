package dev.modklin.bridge;

import com.google.gson.JsonParser;
import dev.emi.emi.api.recipe.*;
import dev.emi.emi.api.stack.*;
import dev.emi.emi.api.widget.WidgetHolder;
import java.io.*;
import java.util.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import org.junit.Test;
import static org.junit.Assert.*;

public class EmiViewerTest {
    @Test public void ingredientCategoryExpandsVariantsAndSkipsBrokenKeys() throws IOException {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        var bridge = new Bridge("fabric","test",Map.of(),true);
        var broken = new ItemEmiStack(Items.STICK.getDefaultInstance()) {
            @Override public Object getKey() { throw new IllegalStateException("custom stack"); }
        };
        var wrapper = new ListEmiIngredient(List.of(EmiStack.of(Fluids.WATER),broken,
                EmiStack.of(Fluids.LAVA),EmiStack.of(Items.DIAMOND)),81000);
        var groups = EmiViewer.variants(bridge,wrapper);
        assertEquals(List.of("minecraft:water","minecraft:lava"),groups.get("fluid"));
        assertEquals(List.of("minecraft:diamond"),groups.get("item"));
        assertTrue(bridge.caps.getAsJsonObject("recipes").has("warnings"));
        var category = bridge.new Category("emi","emi:ingredient","Ingredient",0,0);
        var recipe = new EmiRecipe() {
            public EmiRecipeCategory getCategory() { return null; }
            public ResourceLocation getId() { return null; }
            public List<EmiIngredient> getInputs() { return List.of(wrapper); }
            public List<EmiStack> getOutputs() { return List.of(); }
            public int getDisplayWidth() { return 64; }
            public int getDisplayHeight() { return 20; }
            public void addWidgets(WidgetHolder holder) {
                holder.addSlot(wrapper,0,0);
                holder.addSlot(new ListEmiIngredient(List.of(EmiStack.of(Fluids.WATER),broken,
                        EmiStack.of(Fluids.LAVA)),81000),20,0);
            }
        };
        var data = new StringWriter();
        try (var writer = new BufferedWriter(data)) { new EmiViewer(true).display(bridge,category,writer,recipe); }
        assertEquals("",data.toString());
        assertNotNull(category.draw);
        var template = category.row.getAsJsonArray("slots");
        assertEquals(2,template.size());
        assertEquals("fluid",template.get(1).getAsJsonObject().get("kind").getAsString());
    }

    @Test public void standaloneWidgetsKeepGeometryRolesAmountsAndChances() throws Exception {
        assertNull(getClass().getResource("/mezz/jei/api/IModPlugin.class"));
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        for (boolean fabric : new boolean[]{true,false}) {
            for (float chance : new float[]{0.25f,1f,2.5f,1.1f}) {
                var bridge = new Bridge(fabric ? "fabric" : "neoforge","test",Map.of(),true);
                var category = bridge.new Category("emi","demo:press","Press",0,0);
                var water = EmiStack.of(Fluids.WATER,fabric ? 20250 : 250);
                var tool = EmiStack.of(Items.STICK);
                var output = EmiStack.of(Items.DIAMOND).setChance(chance);
                var recipe = new EmiRecipe() {
                    public EmiRecipeCategory getCategory() { return null; }
                    public ResourceLocation getId() { return ResourceLocation.parse("toomanyrecipeviewers:/demo/press/diamond"); }
                    public List<EmiIngredient> getInputs() { return List.of(water); }
                    public List<EmiIngredient> getCatalysts() { return fabric ? List.of(tool) : List.of(); }
                    public List<EmiStack> getOutputs() { return List.of(output); }
                    public int getDisplayWidth() { return 100; }
                    public int getDisplayHeight() { return 40; }
                    public void addWidgets(WidgetHolder holder) {
                        holder.addTank(water,2,3,16,30,81000);
                        holder.addSlot(tool,24,3).catalyst(!fabric);
                        holder.addSlot(output,holder.getWidth()-28,9).recipeContext(this);
                    }
                };
                var data = new StringWriter();
                try (var writer = new BufferedWriter(data)) {
                    new EmiViewer(fabric).display(bridge,category,writer,recipe);
                }
                bridge.types.put("demo:press/diamond","demo:press");
                try (var writer = new BufferedWriter(new StringWriter())) {
                    new EmiViewer(fabric).display(bridge,category,writer,recipe);
                }
                var row = JsonParser.parseString(data.toString()).getAsJsonObject();
                var slots = row.getAsJsonArray("slots");
                assertEquals(slots.toString(),bridge.viewerSlots.get("demo:press/diamond").toString());
                assertEquals(250,slots.get(0).getAsJsonObject().get("amount").getAsInt());
                assertEquals("catalyst",slots.get(1).getAsJsonObject().get("role").getAsString());
                var result = slots.get(2).getAsJsonObject();
                assertEquals(72,result.get("x").getAsInt());
                assertEquals(9,result.get("y").getAsInt());
                assertEquals(18,result.get("width").getAsInt());
                assertEquals(18,result.get("height").getAsInt());
                assertEquals(100,category.row.get("width").getAsInt());
                assertEquals(40,category.row.get("height").getAsInt());
                assertEquals(1,row.getAsJsonArray("outputs").size());
                assertEquals(chance,row.getAsJsonArray("outputs").get(0).getAsJsonObject().get("chance").getAsFloat(),0);
            }
        }
    }
}
