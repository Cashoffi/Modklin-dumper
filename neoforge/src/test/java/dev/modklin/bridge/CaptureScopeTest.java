package dev.modklin.bridge;

import org.junit.Test;
import static org.junit.Assert.*;

public class CaptureScopeTest {
    @Test public void suppressSlotsResetsAndHandlesNestingAndErrors() {
        CaptureScope.resetHits();
        assertFalse(CaptureScope.suppressSlots());
        assertEquals(0L, CaptureScope.hitCount());

        CaptureScope.runSuppressed(() -> {
            assertTrue(CaptureScope.suppressSlots());
            CaptureScope.recordHit();
            CaptureScope.runSuppressed(() -> {
                assertTrue(CaptureScope.suppressSlots());
                CaptureScope.recordHit();
            });
            assertTrue(CaptureScope.suppressSlots());
        });

        assertFalse(CaptureScope.suppressSlots());
        assertEquals(2L, CaptureScope.hitCount());

        assertThrows(IllegalStateException.class, () -> CaptureScope.runSuppressed(() -> {
            assertTrue(CaptureScope.suppressSlots());
            throw new IllegalStateException("boom");
        }));
        assertFalse(CaptureScope.suppressSlots());

        CaptureScope.resetHits();
        assertEquals(0L, CaptureScope.hitCount());
    }

    @Test public void mixinConfigIsBundled() {
        assertNotNull(getClass().getResource("/modklin_bridge.mixins.json"));
    }
}
