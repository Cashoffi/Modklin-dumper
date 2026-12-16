package dev.modklin.bridge;

import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import java.io.*;
import java.util.List;
import org.junit.Test;
import static org.junit.Assert.*;

public class CookingLayoutTest {
    @Test public void cookingBackgroundMatchesSingleOutputRegardlessOfRecipeOrder() throws IOException {
        for (String viewer : List.of("jei", "emi", "rei")) {
            for (boolean specialFirst : List.of(true, false)) {
                check(viewer, specialFirst, "furnace", "smelting", 116, 54, 94, 18);
                check(viewer, specialFirst, "smelting", "smelting", 82, 54, 60, 18);
                check(viewer, specialFirst, "blasting", "blasting", 82, 54, 60, 18);
                check(viewer, specialFirst, "smoking", "smoking", 82, 54, 60, 18);
                check(viewer, specialFirst, "campfire", "campfire_cooking", 82, 44, 60, 8);
                check(viewer, specialFirst, "campfire_cooking", "campfire_cooking", 82, 44, 60, 8);
            }
        }
    }

    private void check(String viewer, boolean specialFirst, String category, String type,
                       int width, int height, int x, int y) throws IOException {
        Bridge bridge = new Bridge("fabric","test",java.util.Map.of(),true);
        Bridge.Category c = bridge.new Category(viewer,"minecraft:"+category,category,width,height);
        String id = "minecraft:green_dye";
        bridge.types.put(id,"minecraft:"+type);
        JsonArray normal = new JsonArray();
        normal.add(Bridge.slot("item",true,0,0,0,18,18,List.of("minecraft:cactus"),1));
        normal.add(Bridge.slot("item",false,1,x,y,18,18,List.of(id),1));
        // The wet sponge display adds a water bucket beside the normal result.
        JsonArray special = new JsonArray();
        special.add(Bridge.slot("item",true,0,0,0,18,18,List.of("minecraft:wet_sponge"),1));
        special.add(Bridge.slot("item",true,1,0,36,18,18,List.of("minecraft:bucket"),1));
        special.add(Bridge.slot("item",false,2,94,4,18,18,List.of("minecraft:sponge"),1));
        special.add(Bridge.slot("item",false,3,94,32,18,18,List.of("minecraft:water_bucket"),1));
        StringWriter rows = new StringWriter();
        StringBuilder rendered = new StringBuilder();
        try (BufferedWriter out = new BufferedWriter(rows)) {
            for (boolean extra : List.of(specialFirst,!specialFirst)) {
                if (extra) c.display(out,null,special,() -> rendered.append("double"));
                else c.display(out,id,normal,() -> rendered.append("single"));
            }
        }
        c.draw.run();
        assertEquals("single",rendered.toString());
        assertEquals(normal,bridge.viewerSlots.get(id));
        assertEquals(special,new JsonParser().parse(rows.toString()).getAsJsonObject().get("slots"));
        JsonArray template = c.row.getAsJsonArray("slots");
        assertEquals(2,template.size());
        assertEquals("input",template.get(0).getAsJsonObject().get("role").getAsString());
        var output = template.get(1).getAsJsonObject();
        assertEquals("output",output.get("role").getAsString());
        assertEquals(x,output.get("x").getAsInt());
        assertEquals(y,output.get("y").getAsInt());
        assertEquals(18,output.get("width").getAsInt());
        assertEquals(18,output.get("height").getAsInt());
    }
}
