package dev.modklin.bridge;

import java.util.Map;
import org.junit.Test;
import static dev.modklin.bridge.Job.Provider.*;
import static org.junit.Assert.*;

public class ProviderTest {
    @Test public void jeiTakesPriorityAndReiIsTheFallback() {
        assertEquals(JEI,Job.provider(true,true,true));
        assertEquals(JEI,Job.provider(true,false,false));
        assertEquals(EMI,Job.provider(false,true,true));
        assertEquals(EMI,Job.provider(false,true,false));
        assertEquals(REI,Job.provider(false,false,true));
    }

    @Test public void noViewerRequired() {
        assertNull(getClass().getResource("/mezz/jei/api/IModPlugin.class"));
        assertNull(getClass().getResource("/me/shedaniel/rei/api/common/display/Display.class"));
        assertNull(getClass().getResource("/dev/emi/emi/api/EmiApi.class"));
        assertEquals(NONE,Job.provider(false,false,false));
        assertNull(Job.viewer);
        var bridge = new Bridge("fabric","test",Map.of(),true);
        assertEquals("unavailable",bridge.caps.getAsJsonObject("categories").get("status").getAsString());
    }
}
