package dev.modklin.bridge;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.ParseResults;
import org.junit.Test;
import static org.junit.Assert.*;

public class ClientCommandTest {
    @Test public void forgeCanLoadWithoutJei() {
        assertNull(getClass().getResource("/mezz/jei/api/IModPlugin.class"));
        assertNull(Job.viewer);
    }

    @Test public void registersOnFreshAndReplacedDispatchers() {
        for (int reload=0; reload<2; reload++) {
            CommandDispatcher<Object> dispatcher = new CommandDispatcher<>();
            ForgeBridge.registerClientCommand(dispatcher);
            Object root = dispatcher.getRoot().getChild("modklin");
            ForgeBridge.registerClientCommand(dispatcher);
            assertSame(root,dispatcher.getRoot().getChild("modklin"));
            String prefix = "modklin ";
            for (String token : new String[]{"dump","icons"}) {
                ParseResults<Object> partial = dispatcher.parse(prefix,this);
                assertEquals(token,dispatcher.getCompletionSuggestions(partial).join().getList().get(0).getText());
                ParseResults<Object> complete = dispatcher.parse(prefix+token,this);
                assertFalse(complete.getReader().canRead());
                assertNotNull(complete.getContext().getCommand());
                prefix += token+" ";
            }
        }
    }
}
