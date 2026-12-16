package dev.modklin.bridge;

import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.runtime.IJeiRuntime;
import org.junit.Test;
import static org.junit.Assert.*;

public class JeiPluginTest {
    @Test public void fabricEntrypointInstallsViewerWithoutRei() throws Exception {
        assertNull(getClass().getResource("/me/shedaniel/rei/api/common/display/Display.class"));
        try (var reader = new InputStreamReader(getClass().getResourceAsStream("/fabric.mod.json"),StandardCharsets.UTF_8)) {
            var mod = new JsonParser().parse(reader).getAsJsonObject();
            assertEquals("modklin_bridge",mod.get("id").getAsString());
            assertFalse(mod.getAsJsonObject("depends").has("jei"));
            var plugins = mod.getAsJsonObject("entrypoints").getAsJsonArray("jei_mod_plugin");
            assertEquals(1,plugins.size());
            var plugin = Class.forName(plugins.get(0).getAsString()).asSubclass(IModPlugin.class)
                    .getConstructor().newInstance();
            assertEquals("modklin_bridge:viewer",plugin.getPluginUid().toString());
            var runtime = (IJeiRuntime)java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[]{IJeiRuntime.class},(proxy,method,args) -> { throw new AssertionError(method); });
            plugin.onRuntimeAvailable(runtime);
            assertNotNull(Job.viewer);
        } finally {
            Job.viewer = null;
        }
    }
}
