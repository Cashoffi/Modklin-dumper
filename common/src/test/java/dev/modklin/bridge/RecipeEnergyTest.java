package dev.modklin.bridge;

import com.google.gson.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import org.junit.*;
import org.junit.rules.TemporaryFolder;
import static dev.modklin.bridge.Bridge.obj;
import static org.junit.Assert.*;

public class RecipeEnergyTest {
    @Rule public TemporaryFolder temp = new TemporaryFolder();
    private final Bridge bridge = new Bridge("fabric","test",Map.of(),true);

    private JsonObject export(JsonObject spec) throws IOException {
        spec.addProperty("type","example:machine");
        var buffer = new StringWriter();
        try (var writer = new BufferedWriter(buffer)) {
            bridge.manager(writer,"example:test",spec,new JsonArray());
        }
        var row = new JsonParser().parse(buffer.toString()).getAsJsonObject();
        assertEquals(spec,row.get("raw_json"));
        return RecipeEnergy.input(row.getAsJsonArray("slots"));
    }

    @Test public void totalsWinOverPerTickAndAliases() throws IOException {
        for (String key : List.of("energy","energyCost","energy_required","totalEnergy","process_energy","fe_cost")) {
            var input = export(obj("energyPerTick",10,"duration",200,key,5000000000L));
            assertEquals(5000000000L,input.get("amount").getAsLong());
            assertEquals("FE",input.get("unit").getAsString());
        }
    }

    @Test public void nestedAndFlatRatesUseTicksOnce() throws IOException {
        for (var spec : List.of(obj("energy",obj("amount",30,"unit","RF/t"),"time",12),
                obj("energy",obj("per_tick",30,"duration",12)),obj("energyPerTick",30,"processingTime",12),
                obj("fe_per_tick",30,"ticks",12),obj("energy_per_tick",30,"duration_ticks",12))) {
            var input = export(spec);
            assertEquals(360,input.get("amount").getAsLong());
            assertEquals(30,input.get("fe_per_tick").getAsLong());
        }
    }

    @Test public void generatorFuelIsNotConsumptionAndEuIsNotFe() throws IOException {
        for (String type : List.of("actuallyadditions:liquid_fuel","energizedpower:thermal_generator",
                "modern_industrialization:assembler","extended_industrialization:bending_machine")) {
            var raw = type.contains("industrialization:") ? obj("type",type,"duration",200,"eu",8)
                    : obj("type",type,"total_energy",4000,"energy",15);
            var buffer = new StringWriter();
            try (var writer = new BufferedWriter(buffer)) {
                bridge.manager(writer,"example:test",raw,new JsonArray(),false,this);
            }
            var row = new JsonParser().parse(buffer.toString()).getAsJsonObject();
            assertNull(RecipeEnergy.input(row.getAsJsonArray("slots")));
            if (raw.has("eu")) {
                var cost = row.getAsJsonObject("energy_cost");
                assertEquals(1600,cost.get("amount").getAsLong());
                assertEquals("EU",cost.get("unit").getAsString());
            } else assertFalse(row.has("energy_cost"));
        }
    }

    @Test public void ambiguousOrInvalidDataDoesNotCreateConsumption() throws IOException {
        for (var spec : List.of(obj("energy_output",10),obj("energyPerTick",7),obj("energy",obj("amount",50,"unit","EU")),
                obj("energy_unit","J","energyCost",10),obj("energy_multiplier",4),obj("energyCost",-1),
                obj("energyPerTick",Long.MAX_VALUE,"ticks",10),obj("energy",0),obj("energy",0.5))) {
            assertNull(export(spec));
        }
    }

    public long getEnergyPerTick() { return 25; }
    public int getDuration() { return 40; }

    @Test public void runtimeAccessorsSurviveLayoutWithoutChangingTheTemplate() throws IOException {
        for (String viewer : List.of("jei","emi","rei")) {
            String id = "example:"+viewer;
            var file = temp.newFile().toPath();
            var category = bridge.new Category(viewer,"example:machine","Machine",120,50);
            try (var writer = Files.newBufferedWriter(file)) {
                var raw = obj("type","example:machine");
                if (viewer.equals("jei")) raw.addProperty("energyCost",42);
                bridge.manager(writer,id,raw,new JsonArray(),false,viewer.equals("rei") ? null : this);
                var layout = new JsonArray();
                layout.add(Bridge.slot("item",true,0,0,0,18,18,List.of("example:ore"),1));
                layout.add(Bridge.slot("item",false,1,80,0,18,18,List.of("example:bar"),1));
                category.display(writer,id,layout,null,120,50,this);
            }
            bridge.applyLayouts(file);
            var row = new JsonParser().parse(Files.readString(file)).getAsJsonObject();
            assertEquals(2,category.row.getAsJsonArray("slots").size());
            var slots = row.getAsJsonArray("slots");
            assertEquals(3,slots.size());
            assertEquals(viewer.equals("jei") ? 42 : 1000,RecipeEnergy.input(slots).get("amount").getAsLong());
        }
    }
}
