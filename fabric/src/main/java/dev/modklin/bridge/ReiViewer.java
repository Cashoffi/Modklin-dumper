package dev.modklin.bridge;

import com.google.gson.JsonArray;
import com.mojang.blaze3d.vertex.PoseStack;
import me.shedaniel.math.Rectangle;
import me.shedaniel.rei.api.*;
import me.shedaniel.rei.api.widgets.Slot;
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
                List<Widget> widgets = category.setupDisplay(display,new Rectangle(0,0,w,h));
                JsonArray slots = new JsonArray();
                boolean hasInput = false, hasOutput = false;
                for (Widget widget : widgets) if (widget instanceof Slot) {
                    Slot slot = (Slot)widget;
                    byte mark = slot.getNoticeMark();
                    if (mark==0 || slot.getEntries().isEmpty()) continue;
                    int before = slots.size();
                    add(slots,slot.getEntries(),mark==1,slot.getBounds());
                    if (slots.size()>before) {
                        if (mark==1) hasInput = true;
                        else hasOutput = true;
                    }
                }
                if (!hasInput) fallback(slots,display.getInputEntries(),true,w);
                if (!hasOutput) fallback(slots,display.getResultingEntries(),false,w);
                if (!hasInput || !hasOutput) bridge.partial("categories",id+": estimated slot positions");
                c.display(out,original,slots);
                if (c.draw==null) {
                    c.row.addProperty("width",w);
                    c.draw = () -> {
                        PoseStack pose = new PoseStack();
                        for (Widget widget : widgets) {
                            if (!(widget instanceof Slot)) widget.render(pose,-100,-100,0);
                        }
                    };
                    backgrounds.add(c);
                }
            } catch (RuntimeException | LinkageError e) { bridge.error(out,id+"/"+index,e); }
        }
    }

    private void fallback(JsonArray slots,List<List<EntryStack>> groups,boolean input,int width) {
        int n = 0;
        for (List<EntryStack> group : groups) {
            add(slots,group,input,new Rectangle((input ? 2 : width-38)+n%2*18,2+n/2*18,18,18));
            n++;
        }
    }

    private void add(JsonArray slots,List<EntryStack> group,boolean input,Rectangle bounds) {
        List<String> entries = new ArrayList<>();
        String kind = null;
        int count = 1;
        for (EntryStack stack : group) {
            String id = key(stack);
            if (id==null) continue;
            entries.add(id);
            kind = stack.getType()==EntryStack.Type.ITEM ? "item" : "fluid";
            count = Math.max(1,stack.getAmount());
        }
        if (!entries.isEmpty()) slots.add(Bridge.slot(kind,input,slots.size(),bounds.x,bounds.y,
                bounds.width,bounds.height,entries,count));
    }
}
