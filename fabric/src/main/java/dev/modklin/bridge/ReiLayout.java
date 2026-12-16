package dev.modklin.bridge;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import me.shedaniel.math.Rectangle;

import java.util.*;

final class ReiLayout {
    private final Rectangle bounds;
    private final boolean crafting;
    private final Map<Long,JsonObject> cells = new TreeMap<>();
    private final Set<Long> frames = new HashSet<>();

    ReiLayout(Rectangle bounds, String category) {
        this.bounds = bounds;
        crafting = category.equals("minecraft:plugins/crafting") || category.equals("minecraft:crafting");
    }

    private static long key(int x, int y) {
        return ((long)y << 32) | (x & 0xffffffffL);
    }

    JsonObject add(Rectangle rect, int mark, String kind, List<String> entries, int count, boolean background) {
        if (mark != 1 && mark != 2) return null;
        if (entries.isEmpty() && !(crafting && mark == 1)) return null;
        // REI normally returns the outer frame. Modklin centers the 16px icon
        // inside that frame, so expand only an icon-only rectangle.
        int pad = rect.width == 16 && rect.height == 16 ? 1 : 0;
        int x = rect.x - bounds.x - pad, y = rect.y - bounds.y - pad;
        int w = rect.width + 2*pad, h = rect.height + 2*pad;
        if (x < 0 || y < 0 || w <= 0 || h <= 0 || x+w > bounds.width || y+h > bounds.height) return null;
        long key = key(x,y);
        JsonObject previous = cells.get(key);
        if (previous != null && previous.getAsJsonArray("entries").size() > 0) return null;
        cells.put(key,Bridge.slot(kind,mark == 1,0,x,y,w,h,entries,count));
        if (background) frames.add(key);
        else frames.remove(key);
        return cells.get(key);
    }

    boolean has(String role) {
        return cells.values().stream().anyMatch(s -> role.equals(s.get("role").getAsString())
                && s.getAsJsonArray("entries").size() > 0);
    }

    // Ignore auxiliary input widgets only when a complete crafting grid exists.
    private void selectCraftingGrid() {
        for (JsonObject origin : cells.values()) {
            int x = origin.get("x").getAsInt(), y = origin.get("y").getAsInt();
            Set<Long> grid = new HashSet<>();
            for (int i=0; i<9; i++) {
                long position = key(x+i%3*18,y+i/3*18);
                JsonObject cell = cells.get(position);
                if (cell == null || !"input".equals(cell.get("role").getAsString())
                        || !"item".equals(cell.get("kind").getAsString())) break;
                grid.add(position);
            }
            if (grid.size() == 9) {
                cells.entrySet().removeIf(e -> !grid.contains(e.getKey())
                        && "input".equals(e.getValue().get("role").getAsString()));
                return;
            }
        }
    }

    JsonArray slots() {
        if (crafting) selectCraftingGrid();
        JsonArray result = new JsonArray();
        // Layout::apply selects the nth slot of each role, including empty cells.
        for (String role : Arrays.asList("input","output")) {
            for (JsonObject cell : cells.values()) {
                if (!role.equals(cell.get("role").getAsString())) continue;
                cell.addProperty("index",result.size());
                result.add(cell);
            }
        }
        return result;
    }

    List<Rectangle> backgrounds() {
        List<Rectangle> result = new ArrayList<>();
        cells.forEach((key,cell) -> {
            if (frames.contains(key)) result.add(new Rectangle(
                    cell.get("x").getAsInt()+bounds.x,cell.get("y").getAsInt()+bounds.y,
                    cell.get("width").getAsInt(),cell.get("height").getAsInt()));
        });
        return result;
    }
}
