package dev.modklin.bridge;

import org.junit.Test;
import static org.junit.Assert.*;

public class NeoBridgeTest {
    @Test public void commandsLoadWithoutViewers() throws Exception {
        assertNull(getClass().getResource("/mezz/jei/api/IModPlugin.class"));
        assertNull(getClass().getResource("/dev/emi/emi/api/EmiApi.class"));
        Class.forName("dev.modklin.Bridge");
        assertNull(Job.viewer);
        var command = NeoBridge.command().build();
        assertNotNull(command.getChild("dump").getChild("icons"));
    }
}
