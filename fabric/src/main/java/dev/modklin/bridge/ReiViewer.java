package dev.modklin.bridge;

import com.mojang.blaze3d.vertex.PoseStack;
import me.shedaniel.math.Rectangle;
import me.shedaniel.rei.api.*;
import me.shedaniel.rei.api.widgets.Slot;
import me.shedaniel.rei.api.widgets.Widgets;
import me.shedaniel.rei.gui.widget.Widget;
import net.minecraft.core.Registry;
import java.io.*;
import java.util.*;

final class ReiViewer implements Job.Viewer {
    @Override public void collect(Bridge bridge, BufferedWriter out, List<Bridge.Category> backgrounds)
            throws IOException {
        RecipeHelper helper = RecipeHelper.getInstance();
        for (RecipeCategory<?> category : helper.getAllCategories()) {
            try { export(helper,category,bridge,out,backgrounds); }
            catch (RuntimeException | LinkageError e) {
                bridge.partial("categories",e.toString());
                bridge.partial("recipes",e.toString());
            }
        }
    }

    private static String key(EntryStack stack) {
        if (stack.getType()==EntryStack.Type.ITEM) return Snapshot.item(stack.getItemStack());
        if (stack.getType()==EntryStack.Type.FLUID) return Registry.FLUID.getKey(stack.getFluid()).toString();
        return null;
    }

    @SuppressWarnings("unchecked")
    private <T extends RecipeDisplay> void export(RecipeHelper helper, RecipeCategory<T> category,
            Bridge bridge, BufferedWriter out, List<Bridge.Category> backgrounds) throws IOException {
        String id = category.getIdentifier().toString();
        List<RecipeDisplay> displays = helper.getAllRecipesFromCategory(category);
        if (displays.isEmpty()) return;
        int h = category.getDisplayHeight();
        Bridge.Category c = bridge.new Category("rei",id,category.getCategoryName(),0,h);
        EntryStack logo = category.getLogo();
        if (logo != null && logo.getType()==EntryStack.Type.ITEM) c.row.addProperty("icon_item",key(logo));
        for (List<EntryStack> group : helper.getWorkingStations(category.getIdentifier())) {
            for (EntryStack stack : group) if (key(stack)!=null)
                c.stations.add(Bridge.obj("kind",stack.getType()==EntryStack.Type.ITEM ? "item":"fluid","id",key(stack)));
        }
        int index = 0;
        for (RecipeDisplay entry : displays) {
            index++;
            try {
                T display = (T)entry;
                String original = display.getRecipeLocation().map(Object::toString).orElse(null);
                if (bridge.types.containsKey(original)) {
                    c.link(bridge.types.get(original));
                    if (c.draw!=null && bridge.types.get(original).startsWith("minecraft:")) continue;
                }
                int w = category.getDisplayWidth(display);
                Rectangle bounds = new Rectangle(0,0,w,h);
                List<Widget> widgets = category.setupDisplay(display,bounds);
                ReiLayout layout = new ReiLayout(bounds,id);
                for (Widget widget : widgets) if (widget instanceof Slot) {
                    Slot slot = (Slot)widget;
                    if (slot.getNoticeMark() == 0) continue;
                    add(layout,slot.getEntries(),slot.getNoticeMark(),slot.getBounds(),slot.isBackgroundEnabled());
                }
                boolean hasInput = layout.has("input"), hasOutput = layout.has("output");
                if (!hasInput) fallback(layout,display.getInputEntries(),true,bounds);
                if (!hasOutput) fallback(layout,display.getResultingEntries(),false,bounds);
                if (!hasInput || !hasOutput) bridge.partial("categories",id+": estimated slot positions");
                c.display(out,original,layout.slots());
                if (c.draw==null) {
                    c.row.addProperty("width",bounds.width);
                    c.row.addProperty("height",bounds.height);
                    c.draw = () -> {
                        // Capture already maps logical pixels to the 2x framebuffer.
                        PoseStack pose = new PoseStack();
                        pose.translate(-bounds.x,-bounds.y,0);
                        for (Widget widget : widgets) {
                            if (!(widget instanceof Slot)) widget.render(pose,-100,-100,0);
                        }
                        // Render only the frames. REI draws large output bases separately.
                        for (Rectangle frame : layout.backgrounds())
                            Widgets.createSlotBase(frame).render(pose,-100,-100,0);
                    };
                    backgrounds.add(c);
                }
            } catch (RuntimeException | LinkageError e) { bridge.error(out,id+"/"+index,e); }
        }
    }

    private void fallback(ReiLayout layout,List<List<EntryStack>> groups,boolean input,Rectangle bounds) {
        int n = 0;
        for (List<EntryStack> group : groups) {
            add(layout,group,input ? 1 : 2,new Rectangle(bounds.x+(input ? 2 : bounds.width-38)+n%2*18,
                    bounds.y+2+n/2*18,18,18),true);
            n++;
        }
    }

    private void add(ReiLayout layout,List<EntryStack> group,int mark,Rectangle rect,boolean background) {
        List<String> entries = new ArrayList<>();
        String kind = "item";
        int count = 1;
        for (EntryStack stack : group) {
            String id = key(stack);
            if (id==null) continue;
            entries.add(id);
            kind = stack.getType()==EntryStack.Type.ITEM ? "item" : "fluid";
            count = Math.max(1,stack.getAmount());
        }
        layout.add(rect,mark,kind,entries,count,background);
    }
}
