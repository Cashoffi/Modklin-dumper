package dev.modklin.bridge;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import me.shedaniel.math.Rectangle;
import org.junit.Test;
import java.util.*;
import static org.junit.Assert.*;

public class ReiLayoutTest {
    private static final List<String> ITEM = Collections.singletonList("minecraft:birch_planks");

    @Test public void sparseFirstDisplayStillProvidesNineCellsForBirchDoor() {
        ReiLayout layout = new ReiLayout(new Rectangle(0,0,150,66),"minecraft:plugins/crafting");
        layout.add(new Rectangle(111,24,18,18),2,"item",ITEM,1,false);
        // The original dump retained only cells 0, 2, 3, 4 and 5.
        for (int i : new int[]{8,4,0,1,7,3,6,2,5}) {
            List<String> entries = i==1 || i>=6 ? Collections.emptyList() : ITEM;
            layout.add(new Rectangle(17+i%3*18,6+i/3*18,18,18),1,"item",entries,1,true);
        }
        layout.add(new Rectangle(17,6,18,18),1,"item",Collections.emptyList(),1,true);
        layout.add(new Rectangle(80,4,18,18),1,"item",ITEM,1,true);
        layout.add(new Rectangle(75,24,18,18),0,"item",ITEM,1,true);
        JsonArray slots = layout.slots();
        assertEquals(10,slots.size());
        assertEquals(9,layout.backgrounds().size());
        for (int i=0;i<9;i++) {
            JsonObject cell = slots.get(i).getAsJsonObject();
            assertEquals("input",cell.get("role").getAsString());
            assertEquals(i,cell.get("index").getAsInt());
            assertEquals(17+i%3*18,cell.get("x").getAsInt());
            assertEquals(6+i/3*18,cell.get("y").getAsInt());
        }
        assertEquals("output",slots.get(9).getAsJsonObject().get("role").getAsString());
        assertEquals(1,slots.get(0).getAsJsonObject().getAsJsonArray("entries").size());
        // Mirror the desktop reader's grid lookup for a 2x3 shaped recipe.
        for (int i=0;i<6;i++) {
            int x = i%2*18, y = i/2*18;
            JsonObject cell = slots.get(y/18*3+x/18).getAsJsonObject();
            assertEquals(17+x,cell.get("x").getAsInt());
            assertEquals(6+y,cell.get("y").getAsInt());
        }
    }

    @Test public void smeltingFrameAndIconShareOneLogicalCenter() {
        ReiLayout layout = new ReiLayout(new Rectangle(40,20,150,49),"minecraft:plugins/smelting");
        layout.add(new Rectangle(75,31,16,16),1,"item",ITEM,1,true);
        layout.add(new Rectangle(74,30,18,18),1,"item",ITEM,1,true);
        layout.add(new Rectangle(134,38,18,18),2,"item",ITEM,1,false);
        layout.add(new Rectangle(39,20,18,18),1,"item",ITEM,1,true);
        JsonArray slots = layout.slots();
        assertEquals(2,slots.size());
        JsonObject cell = slots.get(0).getAsJsonObject();
        assertEquals(34,cell.get("x").getAsInt());
        assertEquals(10,cell.get("y").getAsInt());
        assertEquals(18,cell.get("width").getAsInt());
        assertEquals(18,cell.get("height").getAsInt());
        assertEquals(1,layout.backgrounds().size());
        assertEquals(74,layout.backgrounds().get(0).x);
        assertEquals(30,layout.backgrounds().get(0).y);
    }
}
