package dev.modklin.bridge;

import com.google.gson.*;
import java.util.*;

// Vanilla Recipe.getIngredients() only exposes items. Fill missing machine slots
// both before export and after a viewer replaces the vanilla layout.
final class Resources {
    private static final Set<String> INPUTS = Set.of("input","inputs","ingredient","ingredients","fluid_ingredients",
            "fluid_input","fluidInput","fluid_inputs","fluidInputs","input_fluid","inputFluid",
            "chemical_input","chemicalInput","left_input","right_input","leftInput","rightInput");
    private static final Set<String> OUTPUTS = Set.of("output","outputs","result","results","fluid_results",
            "fluid_output","fluidOutput","fluid_outputs","fluidOutputs","output_fluid","outputFluid",
            "chemical_output","chemicalOutput","left_output","right_output",
            "leftOutput","rightOutput","main_output","mainOutput","secondary_output","secondaryOutput",
            "energy_output","energyOutput");

    static void append(Bridge bridge, JsonObject raw, JsonArray slots, boolean droplets) {
        List<JsonObject> available = new ArrayList<>();
        for (var slot : slots) available.add(slot.getAsJsonObject());
        for (var field : raw.entrySet()) {
            String name = field.getKey();
            boolean energy = RecipeEnergy.inputKey(name);
            if (energy && !field.getValue().isJsonArray()) {
                // PRC energy_required is a surcharge in J/t, never an FE total.
                if (!new JsonPrimitive("mekanism:reaction").equals(raw.get("type")))
                    RecipeEnergy.append(bridge,raw,slots);
                continue;
            }
            boolean input = energy || INPUTS.contains(name);
            if (!input && !OUTPUTS.contains(name)) continue;
            JsonElement value = field.getValue();
            if (value.isJsonNull()) continue;
            boolean fromArray = value instanceof JsonArray;
            Iterable<JsonElement> specs = fromArray ? (JsonArray) value : List.of(value);
            for (var spec : specs) {
                try {
                    add(bridge,slots,available,input,name,spec,droplets,fromArray);
                } catch (RuntimeException e) {
                    bridge.warn(raw.get("type")+" invalid "+name+": "+e.getMessage());
                }
            }
        }
    }

    private static String text(JsonObject spec, String... keys) {
        for (String key : keys)
            if (spec.get(key) instanceof JsonPrimitive p && p.isString()) return p.getAsString();
        return null;
    }

    private static final Set<String> NEOFORGE_ITEM_TYPES = Set.of(
            "neoforge:components","neoforge:compound","neoforge:intersection","neoforge:difference");

    private record ItemSpec(Set<String> items, Set<String> tags, boolean concrete) {}

    private static String normalizeId(String id) {
        return id.contains(":") ? id : "minecraft:" + id;
    }

    private static String stripTag(String tag) {
        return tag.startsWith("#") ? tag.substring(1) : tag;
    }

    private static boolean hasNeoForgeItemType(JsonElement value) {
        if (value instanceof JsonObject obj) {
            String type = text(obj,"type");
            if (type != null && NEOFORGE_ITEM_TYPES.contains(type)) return true;
        } else if (value instanceof JsonArray array) {
            for (JsonElement element : array) if (hasNeoForgeItemType(element)) return true;
        }
        return false;
    }

    private static ItemSpec resolveItem(Bridge bridge, JsonElement value, Set<JsonObject> seen) {
        if (value == null || value.isJsonNull()) return new ItemSpec(Set.of(),Set.of(),true);
        if (value instanceof JsonPrimitive p && p.isString()) {
            String text = p.getAsString();
            return text.startsWith("#")
                    ? new ItemSpec(Set.of(),Set.of(stripTag(text)),false)
                    : new ItemSpec(Set.of(normalizeId(text)),Set.of(),true);
        }
        if (value instanceof JsonArray array) {
            Set<String> items = new LinkedHashSet<>(), tags = new LinkedHashSet<>();
            boolean concrete = true;
            for (JsonElement element : array) {
                ItemSpec child = resolveItem(bridge,element,seen);
                items.addAll(child.items());
                tags.addAll(child.tags());
                concrete &= child.concrete();
            }
            return new ItemSpec(items,tags,concrete);
        }
        if (!(value instanceof JsonObject obj) || !seen.add(obj)) return new ItemSpec(Set.of(),Set.of(),true);
        try {
            String type = text(obj,"type");
            if ("neoforge:components".equals(type)) {
                JsonElement items = obj.has("items") ? obj.get("items") : obj.get("item");
                return resolveItem(bridge,items,seen);
            }
            if ("neoforge:compound".equals(type)) {
                JsonElement children = obj.has("children") ? obj.get("children") : obj.get("ingredients");
                return resolveItem(bridge,children,seen);
            }
            if ("neoforge:intersection".equals(type)) {
                if (!(obj.get("children") instanceof JsonArray children) || children.size() == 0)
                    return new ItemSpec(Set.of(),Set.of(),true);
                Set<String> intersected = null, tags = new LinkedHashSet<>();
                boolean allConcrete = true;
                for (JsonElement element : children) {
                    ItemSpec child = resolveItem(bridge,element,seen);
                    tags.addAll(child.tags());
                    allConcrete &= child.concrete();
                    if (child.concrete()) {
                        if (intersected == null) intersected = new LinkedHashSet<>(child.items());
                        else intersected.retainAll(child.items());
                    }
                }
                return new ItemSpec(intersected == null ? Set.of() : intersected,tags,allConcrete);
            }
            if ("neoforge:difference".equals(type)) {
                ItemSpec base = resolveItem(bridge,obj.get("base"),seen);
                ItemSpec subtracted = resolveItem(bridge,obj.get("subtracted"),seen);
                Set<String> items = new LinkedHashSet<>(base.items());
                items.removeAll(subtracted.items());
                Set<String> tags = new LinkedHashSet<>(base.tags());
                tags.removeAll(subtracted.tags());
                return new ItemSpec(items,tags,base.concrete() && subtracted.concrete());
            }
            if ("neoforge:block_tag".equals(type)) {
                String t = text(obj,"tag");
                return t == null ? new ItemSpec(Set.of(),Set.of(),true)
                        : new ItemSpec(Set.of(),Set.of(stripTag(t)),false);
            }
            if ("minecraft:empty".equals(type) || "neoforge:empty".equals(type))
                return new ItemSpec(Set.of(),Set.of(),true);
            if (type != null) {
                bridge.warn("Unsupported ingredient "+obj.get("type"));
                return new ItemSpec(Set.of(),Set.of(),true);
            }
            String item = text(obj,"item");
            if (item != null) return new ItemSpec(Set.of(normalizeId(item)),Set.of(),true);
            String tag = text(obj,"tag");
            if (tag != null) return new ItemSpec(Set.of(),Set.of(stripTag(tag)),false);
            if (obj.has("ingredient")) return resolveItem(bridge,obj.get("ingredient"),seen);
            String id = text(obj,"id");
            if (id != null) return new ItemSpec(Set.of(normalizeId(id)),Set.of(),true);
            return new ItemSpec(Set.of(),Set.of(),true);
        } finally {
            seen.remove(obj);
        }
    }

    private static void consumeItemSlot(List<JsonObject> available, boolean input, String id) {
        String role = input ? "input" : "output";
        JsonPrimitive key = new JsonPrimitive(id);
        for (var it = available.iterator(); it.hasNext();) {
            JsonObject candidate = it.next();
            if ("item".equals(candidate.get("kind").getAsString())
                    && role.equals(candidate.get("role").getAsString())
                    && candidate.getAsJsonArray("entries").contains(key)) {
                it.remove();
                return;
            }
        }
    }

    private static void addItemIngredient(Bridge bridge, JsonArray slots, List<JsonObject> available,
                                          boolean input, JsonElement value) {
        ItemSpec resolved = resolveItem(bridge,value,Collections.newSetFromMap(new IdentityHashMap<>()));
        long count = value instanceof JsonObject o && o.get("count") instanceof JsonPrimitive p && p.isNumber()
                ? p.getAsLong() : 1;
        String role = input ? "input" : "output";
        JsonObject matched = null;
        for (var it = available.iterator(); it.hasNext();) {
            JsonObject candidate = it.next();
            if (!"item".equals(candidate.get("kind").getAsString())
                    || !role.equals(candidate.get("role").getAsString())) continue;
            boolean ok = false;
            JsonArray entries = candidate.getAsJsonArray("entries");
            for (String item : resolved.items()) {
                if (entries.contains(new JsonPrimitive(item))) { ok = true; break; }
            }
            if (!ok && candidate.has("tag") && resolved.tags().contains(candidate.get("tag").getAsString())) ok = true;
            if (!ok && resolved.items().isEmpty() && !resolved.tags().isEmpty()
                    && !candidate.has("tag") && entries.size() > 0) ok = true;
            if (ok) {
                matched = candidate;
                it.remove();
                break;
            }
        }
        if (matched == null && !resolved.items().isEmpty()) {
            matched = Bridge.slot("item",input,slots.size(),input ? 0 : 90,54+18*slots.size(),18,18,
                    new ArrayList<>(resolved.items()),count);
            slots.add(matched);
        }
        if (matched != null) {
            if (!matched.has("variants") && value instanceof JsonObject spec && spec.has("components")) {
                var variants = new JsonArray();
                for (String id : resolved.items())
                    variants.add(Bridge.obj("id",id,"count",count,"components",spec.get("components")));
                if (variants.size() > 0) matched.add("variants",variants);
            }
            if (count > 1 && matched.get("count").getAsLong() == 1) matched.addProperty("count",count);
            return;
        }
        if (!resolved.tags().isEmpty()) {
            JsonObject row = Bridge.slot("item",input,slots.size(),input ? 0 : 90,54+18*slots.size(),18,18,
                    List.of(),count);
            row.addProperty("tag",resolved.tags().iterator().next());
            slots.add(row);
        }
    }

    private static void add(Bridge bridge, JsonArray slots, List<JsonObject> available, boolean input,
                            String name, JsonElement value, boolean droplets, boolean fromArray) {
        JsonObject spec = value instanceof JsonObject o ? o : new JsonObject();
        String kind = text(spec,"kind");
        if ((name.equals("main_output") || name.equals("mainOutput")
                || name.equals("secondary_output") || name.equals("secondaryOutput"))
                && (kind == null || "item".equals(kind)) && !spec.has("amount")
                && !spec.has("chemical") && !spec.has("fluid") && !spec.has("gas") && !spec.has("energy")) {
            addItemIngredient(bridge,slots,available,false,value);
            return;
        }
        String type = text(spec,"type");
        boolean plainInput = input && (fromArray || spec.has("item")) && kind == null && type == null
                && !name.startsWith("fluid") && !name.startsWith("chemical") && !name.startsWith("energy")
                && !spec.has("fluid") && !spec.has("chemical") && !spec.has("gas") && !spec.has("energy")
                && !spec.has("fluid_tag") && !spec.has("fluidTag")
                && !spec.has("chemical_tag") && !spec.has("chemicalTag")
                && !spec.has("amount");
        if (plainInput && (spec.has("item") || spec.has("tag") || spec.has("ingredient")
                || value instanceof JsonArray || (value instanceof JsonPrimitive p && p.isString()))) {
            addItemIngredient(bridge,slots,available,input,value);
            return;
        }
        if ("item".equals(kind) || "tag".equals(kind) || spec.has("item")) {
            String item = text(spec,"item");
            if (item != null) consumeItemSlot(available,input,normalizeId(item));
            return;
        }
        if (kind == null && input && !name.startsWith("fluid") && !name.startsWith("chemical") && !name.startsWith("energy")
                && !spec.has("fluid") && !spec.has("chemical") && !spec.has("gas") && !spec.has("energy")
                && ((type != null && NEOFORGE_ITEM_TYPES.contains(type))
                || (spec.has("ingredient") && hasNeoForgeItemType(spec.get("ingredient")))
                || (value instanceof JsonArray && hasNeoForgeItemType(value)))) {
            addItemIngredient(bridge,slots,available,input,value);
            return;
        }
        String id = text(spec,"chemical","gas","fluid","id");
        String tag = text(spec,"chemical_tag","chemicalTag","fluid_tag","fluidTag","tag");
        if (kind == null && spec.has("type") && !spec.has("fluid") && !spec.has("chemical")
                && !spec.has("gas") && !spec.has("energy") && !name.startsWith("fluid")
                && !name.startsWith("chemical") && !name.startsWith("energy") && tag == null) {
            bridge.warn("Unsupported ingredient "+spec.get("type"));
            return;
        }
        if (kind == null) {
            if (name.startsWith("energy") || spec.has("energy")) kind = "energy";
            else if (name.startsWith("fluid") || spec.has("fluid") || spec.has("fluid_tag") || spec.has("fluidTag"))
                kind = "fluid";
            else if (name.startsWith("chemical") || spec.has("chemical") || spec.has("gas")
                    || spec.has("chemical_tag") || spec.has("chemicalTag")) kind = "chemical";
            else if (spec.has("amount") && bridge.chemicalIds.contains(id)) {
                // A fluid and a chemical may share an ID. Prefer the actual tank on this side.
                kind = "chemical";
                for (var candidate : available) {
                    if ((input ? "input" : "output").equals(candidate.get("role").getAsString())
                            && "fluid".equals(candidate.get("kind").getAsString())
                            && candidate.getAsJsonArray("entries").contains(new JsonPrimitive(id))) {
                        kind = "fluid";
                        break;
                    }
                }
            }
            else if (FluidAmounts.isFluid(spec)) kind = "fluid";
            else return;
        }
        if (!Set.of("chemical","fluid","energy").contains(kind)) {
            bridge.warn("Unsupported ingredient kind "+kind);
            return;
        }
        boolean energy = kind.equals("energy");
        JsonElement amount = spec.has("energy") ? spec.get("energy") : spec.get("amount");
        if (energy && value.isJsonPrimitive()) amount = value;
        if (energy && spec.has("unit") && !Set.of("FE","RF").contains(text(spec,"unit"))) {
            bridge.warn("Unsupported energy unit "+spec.get("unit"));
            return;
        }
        if (id != null && id.startsWith("#")) { tag = id.substring(1); id = null; }
        if (tag != null && tag.startsWith("#")) tag = tag.substring(1);
        if (!energy && id == null && tag == null) {
            bridge.warn("Unsupported "+kind+" ingredient in "+name);
            return;
        }
        if (id != null && !id.contains(":")) id = "minecraft:"+id;
        if (energy && (amount == null || !amount.isJsonPrimitive())) {
            bridge.warn("Missing energy amount in "+name);
            return;
        }
        long count = amount == null ? 1 : amount.getAsLong();
        if (droplets && kind.equals("fluid")) count = FluidAmounts.millibuckets(count);
        JsonObject row = null;
        for (var it = available.iterator(); it.hasNext();) {
            var candidate = it.next();
            if (!kind.equals(candidate.get("kind").getAsString())
                    || !(input ? "input" : "output").equals(candidate.get("role").getAsString())) continue;
            if (id != null && !candidate.getAsJsonArray("entries").contains(new JsonPrimitive(id))) continue;
            if (tag != null && candidate.has("tag") && !tag.equals(candidate.get("tag").getAsString())) continue;
            row = candidate;
            it.remove();
            break;
        }
        if (row == null) {
            row = Bridge.slot(kind,input,slots.size(),input ? 0 : 90,54+18*slots.size(),18,18,
                    id == null ? List.of() : List.of(id),count);
            slots.add(row);
        }
        if (tag != null) {
            row.remove("id");
            row.addProperty("tag",tag);
        }
        if (!input && spec.has("chance") && !row.has("chance"))
            row.addProperty("chance",RecipeOutputs.chance(spec,new JsonObject(),0,null));
    }
}
