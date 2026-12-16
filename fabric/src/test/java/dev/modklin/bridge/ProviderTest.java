package dev.modklin.bridge;

import java.util.Map;
import org.junit.Test;
import static dev.modklin.bridge.FabricBridge.Provider.*;
import static org.junit.Assert.*;

public class ProviderTest {
    @Test public void jeiTakesPriorityAndReiIsTheFallback() {
        assertEquals(JEI,FabricBridge.provider(true,true));
        assertEquals(JEI,FabricBridge.provider(true,false));
        assertEquals(REI,FabricBridge.provider(false,true));
    }

    @Test public void noViewerRequired() {
        assertNull(getClass().getResource("/mezz/jei/api/IModPlugin.class"));
        assertNull(getClass().getResource("/me/shedaniel/rei/api/common/display/Display.class"));
        assertEquals(NONE,FabricBridge.provider(false,false));
        assertNull(Job.viewer);
        var bridge = new Bridge("fabric","test",Map.of(),true);
        assertEquals("unavailable",bridge.caps.getAsJsonObject("categories").get("status").getAsString());
    }
}
