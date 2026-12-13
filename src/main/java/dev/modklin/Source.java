package dev.modklin;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.client.gui.GuiGraphics;

interface Source {
    record Category(String id, Supplier<Layout> load) {}
    record Layout(String title, int width, int height, String icon, List<String> stations,
                  List<Supplier<Card>> recipes) {}
    record Card(String id, int width, int height, List<Slot> slots, Consumer<GuiGraphics> draw) {}
    record Slot(int x, int y, int width, int height, String role, String kind,
                List<String> entries, long count, double chance) {
        public Slot {
            chance = Double.isFinite(chance) ? Math.clamp(chance, 0, 1) : 1;
        }
    }
}
