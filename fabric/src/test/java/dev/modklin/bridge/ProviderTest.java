package dev.modklin.bridge;

import java.util.Map;
import java.util.Set;
import org.junit.Test;
import static dev.modklin.bridge.Job.Provider.*;
import static org.junit.Assert.*;

public class ProviderTest {
    @Test public void jeiTakesPriorityAndReiIsTheFallback() {
        assertEquals(JEI,Job.provider(Set.of("jei","emi","roughlyenoughitems"),true));
        assertEquals(JEI,Job.provider(Set.of("jei","emi"),false));
        assertEquals(EMI,Job.provider(Set.of("emi","roughlyenoughitems"),true));
        assertEquals(EMI,Job.provider(Set.of("emi"),false));
        assertEquals(REI,Job.provider(Set.of("roughlyenoughitems"),true));
        assertEquals(NONE,Job.provider(Set.of("roughlyenoughitems"),false));
    }

    @Test public void noViewerRequired() {
        assertNull(getClass().getResource("/mezz/jei/api/IModPlugin.class"));
        assertNull(getClass().getResource("/me/shedaniel/rei/api/common/display/Display.class"));
        assertNull(getClass().getResource("/dev/emi/emi/api/EmiApi.class"));
        assertEquals(NONE,Job.provider(Set.of(),true));
        assertNull(Job.viewer);
        var bridge = new Bridge("fabric","test",Map.of(),true);
        assertEquals("unavailable",bridge.caps.getAsJsonObject("categories").get("status").getAsString());
    }
}
