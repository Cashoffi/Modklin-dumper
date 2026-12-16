package dev.modklin.bridge;

import com.mojang.blaze3d.vertex.PoseStack;
import me.shedaniel.math.Rectangle;
import me.shedaniel.rei.api.client.gui.widgets.*;
import me.shedaniel.rei.api.client.registry.category.CategoryRegistry;
import me.shedaniel.rei.api.client.registry.display.*;
import me.shedaniel.rei.api.common.display.Display;
import me.shedaniel.rei.api.common.entry.*;
import dev.architectury.fluid.FluidStack;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.Registry;
import java.io.*;
import java.util.*;

final class ReiViewer implements Job.Viewer {
    @Override public void collect(Bridge bridge, BufferedWriter out, List<Bridge.Category> backgrounds)
            throws IOException {
        DisplayRegistry helper = DisplayRegistry.getInstance();
        for (var category : CategoryRegistry.getInstance().stream().toList()) {
            try { export(helper,category,bridge,out,backgrounds); }
            catch (RuntimeException | LinkageError e) {
                bridge.partial("categories",e.toString());
                bridge.partial("recipes",e.toString());
            }
        }
    }

    private static String key(EntryStack<?> stack) {
        if (stack.getValue() instanceof ItemStack item) return item.isEmpty() ? null : Snapshot.item(item);
        if (stack.getValue() instanceof FluidStack fluid) return Registry.FLUID.getKey(fluid.getFluid()).toString();
        return null;
    }

    private <T extends Display> void export(DisplayRegistry helper, CategoryRegistry.CategoryConfiguration<T> config,
            Bridge bridge, BufferedWriter out, List<Bridge.Category> backgrounds) throws IOException {
        DisplayCategory<T> category = config.getCategory();
        String id = config.getIdentifier().toString();
        var displays = helper.get(category.getCategoryIdentifier());
        if (displays.isEmpty()) return;
        int h = category.getDisplayHeight();
        Bridge.Category c = bridge.new Category("rei",id,category.getTitle().getString(),0,h);
        var logo = category.getIcon();
        if (logo instanceof EntryStack<?> icon && icon.getValue() instanceof ItemStack) c.row.addProperty("icon_item",key(icon));
        for (List<EntryStack<?>> group : config.getWorkstations()) {
            for (EntryStack<?> stack : group) if (key(stack)!=null)
                c.stations.add(Bridge.obj("kind",stack.getValue() instanceof ItemStack ? "item":"fluid","id",key(stack)));
        }
        int index = 0;
        for (T display : displays) {
            index++;
            try {
                String original = display.getDisplayLocation().map(Object::toString).orElse(null);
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
                    var row = add(layout,slot.getEntries(),slot.getNoticeMark(),slot.getBounds(),slot.isBackgroundEnabled());
                    if (row != null && slot.getNoticeMark()==2) {
                        try {
                            var tip = slot.getCurrentTooltip(new me.shedaniel.math.Point(slot.getBounds().x+2,slot.getBounds().y+2));
                            if (tip != null) for (var line : tip.entries())
                                if (line.isText()) RecipeOutputs.tooltip(row,line.getAsText().getString());
                        } catch (RuntimeException | LinkageError ignored) { }
                    }
                }
                boolean hasInput = layout.has("input"), hasOutput = layout.has("output");
                if (!hasInput) fallback(layout,display.getInputEntries(),true,bounds);
                if (!hasOutput) fallback(layout,display.getOutputEntries(),false,bounds);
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

    private void fallback(ReiLayout layout,List<EntryIngredient> groups,boolean input,Rectangle bounds) {
        int n = 0;
        for (List<EntryStack<?>> group : groups) {
            add(layout,group,input ? 1 : 2,new Rectangle(bounds.x+(input ? 2 : bounds.width-38)+n%2*18,
                    bounds.y+2+n/2*18,18,18),true);
            n++;
        }
    }

    private com.google.gson.JsonObject add(ReiLayout layout,List<EntryStack<?>> group,int mark,Rectangle rect,boolean background) {
        List<String> entries = new ArrayList<>();
        String kind = "item";
        int count = 1;
        for (EntryStack<?> stack : group) {
            String id = key(stack);
            if (id==null) continue;
            entries.add(id);
            kind = stack.getValue() instanceof ItemStack ? "item" : "fluid";
            if (stack.getValue() instanceof ItemStack item) count = item.getCount();
            if (stack.getValue() instanceof FluidStack fluid) count = (int)Math.max(1,fluid.getAmount()/81);
        }
        return layout.add(rect,mark,kind,entries,count,background);
    }
}
