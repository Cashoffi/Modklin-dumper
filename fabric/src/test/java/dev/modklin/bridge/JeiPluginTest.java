package dev.modklin.bridge;

import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.fabric.ingredients.fluids.IJeiFluidIngredient;
import mezz.jei.api.runtime.IJeiRuntime;
import org.junit.Test;
import static org.junit.Assert.*;

public class JeiPluginTest {
    @Test public void jeiFluidStacksUseMillibuckets() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        var viewer = new JeiViewer();
        for (long droplets : new long[]{81000, 20250, 81}) {
            var stack = java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(),
                    new Class<?>[]{IJeiFluidIngredient.class}, (proxy,method,args) -> switch (method.getName()) {
                        case "getAmount" -> droplets;
                        case "getFluidVariant" -> java.lang.reflect.Proxy.newProxyInstance(getClass().getClassLoader(),
                                new Class<?>[]{net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant.class},
                                (variant,m,a) -> net.minecraft.world.level.material.Fluids.WATER);
                        default -> throw new AssertionError(method);
                    });
            assertEquals(droplets / 81, viewer.liquid(stack,"demo:mixer").millibuckets());
        }
    }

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
            Job.mods.put("jei","19.27.0.340");
            plugin.onRuntimeAvailable(runtime);
            assertNotNull(Job.viewer);

            Job.mods.put("emi","1.1.24");
            Job.mods.put("toomanyrecipeviewers","0.8.1");
            assertEquals(Job.Provider.EMI,Job.provider(Job.mods.keySet(),false));
            Job.Viewer emi = (bridge,out,backgrounds) -> {};
            Job.viewer = emi;
            plugin.onRuntimeUnavailable();
            assertSame(emi,Job.viewer);
            plugin.onRuntimeAvailable(runtime);
            assertSame(emi,Job.viewer);
        } finally {
            Job.mods.clear();
            Job.viewer = null;
        }
    }
}
