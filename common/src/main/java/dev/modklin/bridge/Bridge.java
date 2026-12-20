package dev.modklin.bridge;

import com.google.gson.*;
import java.util.*;
import java.io.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;

final class Bridge {
    static final Gson JSON = new GsonBuilder().serializeNulls().disableHtmlEscaping().create();
    static final String ITEM = "icons/items/<namespace>/<path>.png";
    static final String FLUID = "icons/fluids/<namespace>/<path>.png";
    final JsonObject manifest, caps;
    final Set<String> chemicalIds = new HashSet<>();
    MekanismEnergy mekanismEnergy;
    final Map<String,String> types = new HashMap<>();
    final Map<String,String> stationTypes = new HashMap<>();
    final Map<String,String> signatures = new HashMap<>();
    private final Map<String,String> uniqueSignatureIds = new HashMap<>();
    private final Map<String,String> physicalSignatures = new HashMap<>();
    private final Map<String,String> uniquePhysicalSignatureIds = new HashMap<>();
    private final Map<String,String> uniqueOutputIds = new HashMap<>();
    private final Map<String,String> uniqueNamespaceOutputIds = new HashMap<>();
    private final Map<String,String> uniqueInputIds = new HashMap<>();
    private final Map<String,List<RecipeCandidate>> outputCandidates = new HashMap<>();
    private final Map<String,List<RecipeCandidate>> namespaceOutputCandidates = new HashMap<>();

    private record RecipeCandidate(String id, List<String> concreteInputs) {}
    final Map<String,JsonArray> viewerSlots = new HashMap<>();
    private final Map<String,String> viewerCategories = new HashMap<>();
    private final Map<String,Integer> viewerPriority = new HashMap<>();
    private final Map<String,String> viewerMatchKind = new HashMap<>();
    private final Set<String> categoryIds = new HashSet<>();
    private final Set<String> emptySpecialIds = new HashSet<>();
    final Set<String> displayIds = new HashSet<>();
    final JsonArray categories = new JsonArray();

    static List<String> itemOrder(Set<String> registry, Collection<String> viewer, Collection<String> tabs) {
        Set<String> order = new LinkedHashSet<>(viewer);
        for (String id : tabs) if (id.startsWith("minecraft:")) order.add(id);
        order.addAll(tabs);
        order.addAll(registry);
        order.retainAll(registry);
        order.remove("minecraft:air");
        return List.copyOf(order);
    }

    static JsonObject obj(Object... fields) {
        JsonObject o = new JsonObject();
        for (int i = 0; i < fields.length; i += 2) {
            Object value = fields[i+1];
            if (value instanceof Collection<?> values) value = new ArrayList<>(values);
            o.add((String) fields[i], value instanceof JsonElement ? (JsonElement)value : JSON.toJsonTree(value));
        }
        return o;
    }

    Bridge(String loader, String version, Map<String,String> mods, boolean integrated) {
        caps = new JsonObject();
        for (String section : Arrays.asList("registries","names","creative_tabs","recipes","loot_tables","tags")) {
            boolean lines = section.equals("recipes") || section.equals("loot_tables");
            caps.add(section, obj("status","complete","file",section + (lines ? ".ndjson" : ".json")));
        }
        caps.add("fluids",obj("status","ok","file","fluids.json"));
        caps.add("chemicals",mods.containsKey("mekanism")
                ? obj("status","ok","file","chemicals.json")
                : obj("status","unavailable","reason","Mekanism is not installed"));
        caps.add("categories", obj("status","unavailable"));
        JsonArray list = new JsonArray();
        new TreeMap<>(mods).forEach((id,v) -> list.add(obj("id",id,"version",v)));
        manifest = obj("bridge_schema_version",1,"mc_version","1.21.1","dump_id",UUID.randomUUID().toString(),
                "side", integrated ? "integrated_server" : "client","tag_system","registry_tags",
                "loader",obj("id",loader,"version",version),"mods",list,"capabilities",caps);
        resetIcons();
    }

    Bridge(JsonObject old, String loader) throws IOException {
        if (!"1.21.1".equals(old.get("mc_version").getAsString()) || old.get("bridge_schema_version").getAsInt()!=1
                || !loader.equals(old.getAsJsonObject("loader").get("id").getAsString())) throw new IOException("Wrong dump");
        manifest = old;
        caps = old.getAsJsonObject("capabilities");
        resetIcons();
    }

    private void resetIcons() {
        caps.add("icons",obj("status","complete","size",64,"origin","top_left","item_pattern",ITEM,"fluid_pattern",FLUID));
    }

    static String icon(String kind, String id) {
        if (!id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) throw new IllegalArgumentException(id);
        String[] parts = id.split(":");
        for (String part : id.split("[:/]",-1))
            if (part.isEmpty() || part.endsWith(".")) throw new IllegalArgumentException(id);
        return (kind.equals("fluid") ? FLUID : ITEM).replace("<namespace>",parts[0]).replace("<path>",parts[1]);
    }

    void warn(String message) {
        JsonObject recipes = caps.getAsJsonObject("recipes");
        if (!recipes.has("warnings")) recipes.add("warnings",new JsonArray());
        JsonArray warnings = recipes.getAsJsonArray("warnings");
        JsonPrimitive warning = new JsonPrimitive(message);
        if (warnings.size() < 100 && !warnings.contains(warning)) warnings.add(warning);
    }

    void partial(String section, String reason) {
        JsonObject cap = caps.getAsJsonObject(section);
        cap.addProperty("status","partial");
        if (!cap.has("reason")) cap.addProperty("reason",reason);
    }

    static JsonObject slot(String kind, boolean input, int index, int x, int y, int w, int h,
                           List<String> entries, long count) {
        JsonObject slot = obj("kind",kind,"role",input ? "input" : "output","index",index,
                "x",x,"y",y,"width",w,"height",h,"entries",entries,"count",count);
        if (kind.equals("fluid") || kind.equals("chemical") || kind.equals("energy")) {
            slot.addProperty("amount",count);
            if (!entries.isEmpty()) slot.addProperty("id",entries.getFirst());
        }
        return slot;
    }

    static String signature(JsonArray slots) {
        return signature(slots, false);
    }

    static String physicalSignature(JsonArray slots) {
        return signature(slots, true);
    }

    private static String signature(JsonArray slots, boolean skipEnergy) {
        List<String> parts = new ArrayList<>();
        for (JsonElement e : slots) {
            JsonObject s = e.getAsJsonObject();
            String kind = s.get("kind").getAsString();
            if (skipEnergy && "energy".equals(kind)) continue;
            List<String> ids = new ArrayList<>();
            for (JsonElement id : s.getAsJsonArray("entries")) ids.add(id.getAsString());
            if (s.has("variants")) for (var v : s.getAsJsonArray("variants")) ids.add(v.toString());
            Collections.sort(ids);
            if (s.has("tag")) ids.add("#"+s.get("tag").getAsString());
            if (ids.isEmpty() && !"energy".equals(kind)) continue;
            parts.add(s.get("kind").toString()+s.get("role")+s.get("count")+ids);
        }
        Collections.sort(parts);
        return parts.toString();
    }

    private JsonArray managerOutputs(JsonObject raw, JsonArray slots, boolean sync) {
        boolean create = raw.get("type").getAsString().startsWith("create:");
        boolean droplets = create && "fabric".equals(manifest.getAsJsonObject("loader").get("id").getAsString());
        JsonObject resources = sync && "mekanism:rotary".equals(raw.get("type").getAsString())
                ? rotaryDirection(raw,slots) : raw;
        Resources.append(this,resources,slots,droplets);
        if (mekanismEnergy != null) mekanismEnergy.append(this,raw,slots);
        if (create) FluidAmounts.apply(raw,slots,droplets);
        return RecipeOutputs.read(raw,slots,sync,droplets);
    }

    // A reversible recipe has four fields, but each rotary screen has just two tanks.
    // Keep the entire pack JSON for editing, including the opposite conversion.
    private static JsonObject rotaryDirection(JsonObject raw, JsonArray slots) {
        Set<String> tanks = new HashSet<>();
        for (var element : slots) {
            var slot = element.getAsJsonObject();
            String kind = slot.get("kind").getAsString();
            if (kind.equals("fluid") || kind.equals("chemical"))
                tanks.add(kind + "_" + slot.get("role").getAsString());
        }
        boolean condensing = tanks.equals(Set.of("chemical_input","fluid_output"));
        if (!condensing && !tanks.equals(Set.of("fluid_input","chemical_output"))) return raw;
        var direction = new JsonObject();
        Set<String> reverse = condensing
                ? Set.of("fluid_input","fluidInput","chemical_output","chemicalOutput")
                : Set.of("chemical_input","chemicalInput","fluid_output","fluidOutput");
        for (var field : raw.entrySet())
            if (!reverse.contains(field.getKey())) direction.add(field.getKey(),field.getValue());
        return direction;
    }

    static boolean informationalCategory(String id) {
        if (id == null) return false;
        int colon = id.indexOf(':');
        String path = colon >= 0 ? id.substring(colon + 1) : id;
        return switch (id) {
            case "jei:information", "minecraft:fuel", "minecraft:compostable",
                 "minecraft:grindstone", "minecraft:anvil", "minecraft:brewing" -> true;
            default -> path.startsWith("tag_recipes");
        };
    }

    private static boolean hasSlotContent(JsonArray slots, String role) {
        for (JsonElement e : slots) {
            JsonObject s = e.getAsJsonObject();
            if (!role.equals(s.get("role").getAsString())) continue;
            if (s.getAsJsonArray("entries").size() > 0 || s.has("tag") || "energy".equals(s.get("kind").getAsString()))
                return true;
        }
        return false;
    }

    void manager(BufferedWriter out, String id, JsonObject raw, JsonArray slots) throws IOException {
        manager(out,id,raw,slots,false);
    }

    void manager(BufferedWriter out, String id, JsonObject raw, JsonArray slots, boolean special) throws IOException {
        manager(out,id,raw,slots,special,null);
    }

    void manager(BufferedWriter out, String id, JsonObject raw, JsonArray slots, boolean special, Object recipe) throws IOException {
        manager(out,id,raw,slots,special,recipe,null);
    }

    private static String namespace(String id) {
        if (id == null) return "";
        int colon = id.indexOf(':');
        return colon >= 0 ? id.substring(0, colon) : "";
    }

    private static int categoryPriority(String categoryId, String recipeType, String stationType) {
        if (categoryId.equals(recipeType)) return 4;
        if (stationType != null && categoryId.equals(stationType)) return 3;
        String ns = namespace(categoryId);
        if (!ns.isEmpty() && (ns.equals(namespace(recipeType)) || ns.equals(namespace(stationType)))) return 2;
        return 1;
    }

    private static String outputKey(JsonArray outputs) {
        if (outputs == null || outputs.size() == 0) return "";
        List<String> parts = new ArrayList<>();
        for (JsonElement e : outputs) {
            JsonObject o = e.getAsJsonObject();
            String kind = o.has("kind") && !o.get("kind").isJsonNull() ? o.get("kind").getAsString() : "item";
            String id = o.has("id") && !o.get("id").isJsonNull() ? o.get("id").getAsString() : "";
            if (id.isEmpty() && o.has("entries") && o.get("entries").isJsonArray() && o.getAsJsonArray("entries").size() > 0) {
                id = o.getAsJsonArray("entries").get(0).getAsString();
            }
            if (id.isEmpty()) return "";
            long count = o.has("count") && !o.get("count").isJsonNull() ? o.get("count").getAsLong() : 1;
            if (o.has("amount") && !o.get("amount").isJsonNull()) count = o.get("amount").getAsLong();
            parts.add(kind + ":" + id + ":" + count);
        }
        Collections.sort(parts);
        return String.join("|", parts);
    }

    private static List<String> concreteInputs(JsonArray slots) {
        if (slots == null || slots.size() == 0) return List.of();
        List<String> parts = new ArrayList<>();
        for (JsonElement e : slots) {
            JsonObject s = e.getAsJsonObject();
            if (!"input".equals(s.get("role").getAsString())) continue;
            String kind = s.get("kind").getAsString();
            if ("energy".equals(kind)) continue;
            if (s.has("tag")) continue;
            JsonArray entries = s.getAsJsonArray("entries");
            if (entries == null || entries.size() != 1) continue;
            String id = entries.get(0).getAsString();
            if (id.isEmpty()) continue;
            long count = s.has("count") && !s.get("count").isJsonNull() ? s.get("count").getAsLong() : 1;
            if (s.has("amount") && !s.get("amount").isJsonNull()) count = s.get("amount").getAsLong();
            parts.add(kind + ":" + id + ":" + count);
        }
        Collections.sort(parts);
        return parts;
    }

    private static String inputKey(List<String> concrete) {
        return concrete.isEmpty() ? "" : String.join("|", concrete);
    }

    private static boolean isMultisetSubset(List<String> needle, List<String> haystack) {
        Map<String,Integer> counts = new HashMap<>();
        for (String item : haystack) counts.merge(item, 1, Integer::sum);
        for (String item : needle) {
            Integer left = counts.get(item);
            if (left == null || left <= 0) return false;
            counts.put(item, left - 1);
        }
        return true;
    }

    private static String disambiguateByConcreteInputs(List<RecipeCandidate> candidates, List<String> displayConcrete) {
        if (candidates == null || candidates.size() < 2 || displayConcrete.isEmpty()) return null;
        String bestId = null;
        int bestSize = -1;
        boolean tie = false;
        for (RecipeCandidate candidate : candidates) {
            List<String> req = candidate.concreteInputs();
            if (req.isEmpty() || !isMultisetSubset(req, displayConcrete)) continue;
            if (req.size() > bestSize) {
                bestId = candidate.id();
                bestSize = req.size();
                tie = false;
            } else if (req.size() == bestSize && !candidate.id().equals(bestId)) {
                tie = true;
            }
        }
        return tie ? null : bestId;
    }

    private static int matchRank(String matchKind) {
        if (matchKind == null) return 0;
        return switch (matchKind) {
            case "id" -> 3;
            case "signature" -> 2;
            case "output_unique" -> 1;
            default -> 0;
        };
    }

    private boolean canOverrideMatch(String recipeId, int priority, String matchKind) {
        int currentPriority = viewerPriority.getOrDefault(recipeId, 0);
        if (currentPriority == 0) return true;
        if (priority > currentPriority) return true;
        if (priority < currentPriority) return false;
        return matchRank(matchKind) > matchRank(viewerMatchKind.get(recipeId));
    }

    private void recordViewerLayout(String recipeId, String categoryId, JsonArray slots, int priority, String matchKind) {
        if (canOverrideMatch(recipeId, priority, matchKind)) {
            viewerSlots.put(recipeId, slots);
            viewerCategories.put(recipeId, categoryId);
            viewerPriority.put(recipeId, priority);
            viewerMatchKind.put(recipeId, matchKind);
        }
    }

    void manager(BufferedWriter out, String id, JsonObject raw, JsonArray slots, boolean special,
                 Object recipe, String stationType) throws IOException {
        String type = raw.get("type").getAsString();
        JsonArray outputs = managerOutputs(raw,slots,false);
        RecipeEnergy.runtime(this,type,raw,slots,recipe);
        JsonObject row = obj("id",id,"source","recipe_manager","id_origin","registry",
                "recipe_type",type,"raw_json",raw,"slots",slots,"outputs",outputs);
        RecipeEnergy.nativeCost(this,row,raw);
        if (stationType != null) {
            row.addProperty("station_type",stationType);
            stationTypes.put(id,stationType);
        }
        types.put(id,type);
        if (slots.size()>0) {
            String sig = signature(slots);
            signatures.putIfAbsent(sig,type);
            uniqueSignatureIds.merge(sig,id,(prev,next) -> prev.equals(next) ? prev : "");
            String physSig = physicalSignature(slots);
            if (!"[]".equals(physSig)) {
                physicalSignatures.putIfAbsent(physSig,type);
                uniquePhysicalSignatureIds.merge(physSig,id,(prev,next) -> prev.equals(next) ? prev : "");
            }
        }
        // Attach a viewer layout when (recipe_type|station_type, outputs) is strictly unique
        // across all recipes of that type, without stealing an existing higher-rank match.
        List<String> concreteIn = concreteInputs(slots);
        String inKey = inputKey(concreteIn);
        if (!inKey.isEmpty()) {
            uniqueInputIds.merge(type + "\n" + inKey, id, (prev, next) -> prev.equals(next) ? prev : "");
            if (stationType != null && !stationType.equals(type)) {
                uniqueInputIds.merge(stationType + "\n" + inKey, id, (prev, next) -> prev.equals(next) ? prev : "");
            }
        }
        String outKey = outputKey(outputs);
        if (!outKey.isEmpty()) {
            RecipeCandidate candidate = new RecipeCandidate(id, concreteIn);
            uniqueOutputIds.merge(type + "\n" + outKey, id, (prev, next) -> prev.equals(next) ? prev : "");
            outputCandidates.computeIfAbsent(type + "\n" + outKey, k -> new ArrayList<>()).add(candidate);
            if (stationType != null && !stationType.equals(type)) {
                uniqueOutputIds.merge(stationType + "\n" + outKey, id, (prev, next) -> prev.equals(next) ? prev : "");
                outputCandidates.computeIfAbsent(stationType + "\n" + outKey, k -> new ArrayList<>()).add(candidate);
            }
            String ns = namespace(type);
            if (!ns.isEmpty()) {
                uniqueNamespaceOutputIds.merge(ns + "\n" + outKey, id, (prev, next) -> prev.equals(next) ? prev : "");
                namespaceOutputCandidates.computeIfAbsent(ns + "\n" + outKey, k -> new ArrayList<>()).add(candidate);
            }
            String stationNs = namespace(stationType);
            if (!stationNs.isEmpty() && !stationNs.equals(ns)) {
                uniqueNamespaceOutputIds.merge(stationNs + "\n" + outKey, id, (prev, next) -> prev.equals(next) ? prev : "");
                namespaceOutputCandidates.computeIfAbsent(stationNs + "\n" + outKey, k -> new ArrayList<>()).add(candidate);
            }
        }
        if (special && outputs.size() == 0 && !hasSlotContent(slots,"input") && !hasSlotContent(slots,"output"))
            emptySpecialIds.add(id);
        out.write(JSON.toJson(row));
        out.newLine();
    }

    void error(BufferedWriter out, String id, Throwable e) throws IOException {
        partial("recipes",id + ": " + e);
        out.write(obj("id",id,"status","error","encoding_error",e.toString()).toString());
        out.newLine();
    }

    // Keep the RecipeManager id and pack JSON. A machine layout may also expose
    // tanks, secondary outputs or amounts that Recipe.getIngredients omits.
    void applyLayouts(Path file) throws IOException {
        // Categories are discovered in viewer order. Resolve aliases only once
        // all native stations are known, including ones registered last.
        for (JsonElement element : categories) {
            JsonObject category = element.getAsJsonObject();
            String id = category.get("id").getAsString();
            JsonArray links = category.getAsJsonArray("recipe_types");
            for (int i = links.size() - 1; i >= 0; i--) {
                String type = links.get(i).getAsString();
                if (!id.equals(type) && categoryIds.contains(type)) links.remove(i);
            }
        }
        if (viewerSlots.isEmpty() && emptySpecialIds.isEmpty()) return;
        Path updated = file.resolveSibling("recipes.tmp");
        try (BufferedReader in = Files.newBufferedReader(file);
             BufferedWriter out = Files.newBufferedWriter(updated)) {
            String line;
            JsonParser parser = new JsonParser();
            while ((line = in.readLine()) != null) {
                JsonObject row = parser.parse(line).getAsJsonObject();
                if (row.has("recipe_type")) {
                    String id = row.get("id").getAsString();
                    JsonArray slots = viewerSlots.remove(id);
                    if (slots != null) {
                        viewerPriority.remove(id);
                        String category = viewerCategories.remove(id);
                        if (category != null) row.addProperty("category_id",category);
                        String matchKind = viewerMatchKind.remove(id);
                        if (matchKind != null && !"id".equals(matchKind)) row.addProperty("layout_match",matchKind);
                        var energy = RecipeEnergy.input(row.getAsJsonArray("slots"));
                        var viewerEnergy = RecipeEnergy.input(slots);
                        if (viewerEnergy != null && (energy != null || RecipeEnergy.declared(row.getAsJsonObject("raw_json"))))
                            slots.remove(viewerEnergy);
                        if (energy != null) {
                            energy.addProperty("index",slots.size());
                            energy.addProperty("y",54+18*slots.size());
                            slots.add(energy);
                        }
                        // Keep manager patches when a viewer supplies only geometry and base IDs.
                        for (var element : slots) {
                            var target = element.getAsJsonObject();
                            if (target.has("variants") || !"item".equals(target.get("kind").getAsString())) continue;
                            JsonObject unique = null;
                            for (var old : row.getAsJsonArray("slots")) {
                                var candidate = old.getAsJsonObject();
                                if (!target.get("role").equals(candidate.get("role"))
                                        || !target.get("entries").equals(candidate.get("entries"))) continue;
                                if (unique != null) { unique = null; break; }
                                unique = candidate;
                            }
                            if (unique != null && unique.has("variants")) target.add("variants",unique.get("variants"));
                        }
                        row.add("slots",slots);
                        row.add("outputs",managerOutputs(row.getAsJsonObject("raw_json"),slots,true));
                        line = JSON.toJson(row);
                    } else if (emptySpecialIds.contains(id)) {
                        continue;
                    }
                }
                out.write(line);
                out.newLine();
            }
        }
        Files.move(updated,file,StandardCopyOption.REPLACE_EXISTING);
    }

    final class Category {
        final String id, source;
        final JsonArray recipeTypes = new JsonArray(), stations = new JsonArray();
        final JsonObject row;
        Runnable draw, alternateDraw;

        Category(String source, String id, String title, int w, int h) {
            this.source = source;
            this.id = id;
            categoryIds.add(id);
            row = obj("id",id,"title",title,"width",w,"height",h,"recipe_types",recipeTypes,
                    "workstations",stations,"icon_item",null,"slots",new JsonArray(),"background_png",null);
            link(id);
            if (id.equals("minecraft:crafting") || id.equals("minecraft:plugins/crafting")) {
                link("minecraft:crafting_shaped");
                link("minecraft:crafting_shapeless");
            }
            categories.add(row);
        }

        void link(String type) {
            JsonPrimitive key = new JsonPrimitive(type);
            if (!recipeTypes.contains(key)) recipeTypes.add(key);
        }

        void display(BufferedWriter out, String original, JsonArray slots) throws IOException {
            display(out,original,slots,null);
        }

        private boolean cooking() {
            return switch (id) {
                case "minecraft:furnace", "minecraft:smelting", "minecraft:blasting",
                     "minecraft:smoking", "minecraft:campfire", "minecraft:campfire_cooking",
                     "minecraft:plugins/smelting", "minecraft:plugins/blasting",
                     "minecraft:plugins/smoking", "minecraft:plugins/campfire_cooking" -> true;
                default -> false;
            };
        }

        private boolean singleOutput(JsonArray slots) {
            int outputs = 0;
            for (JsonElement slot : slots)
                if ("output".equals(slot.getAsJsonObject().get("role").getAsString())) outputs++;
            return outputs == 1 && slots.size() > 1;
        }

        private boolean overlaps(JsonObject a, JsonObject b, String axis, String size) {
            long delta = a.get(axis).getAsLong() - b.get(axis).getAsLong();
            return delta < b.get(size).getAsLong() && -delta < a.get(size).getAsLong();
        }

        private boolean betterTemplate(JsonArray slots) {
            JsonArray current = row.getAsJsonArray("slots");
            if (slots.size() == 0) return false;
            if (cooking()) {
                // JEI's wet sponge + bucket display has two offset result frames.
                // Keep it only as a fallback until a normal cooking display is available.
                if (current.size() > 0 && (singleOutput(current) || !singleOutput(slots))) return false;
            } else if (slots.size() <= current.size() || (source.equals("rei") && current.size() > 0)) {
                return false;
            }
            if (source.equals("rei")) return true;
            // Bridge readers may fill missing template positions from the recipe.
            // Prefer a complete layout, including empty cells, from a single display.
            for (int i = 0; i < slots.size(); i++) {
                JsonObject a = slots.get(i).getAsJsonObject();
                for (int j = 0; j < i; j++) {
                    JsonObject b = slots.get(j).getAsJsonObject();
                    if (source.equals("emi")) {
                        if (overlaps(a,b,"x","width") && overlaps(a,b,"y","height")) return false;
                        continue;
                    }
                    if (Math.abs(a.get("x").getAsLong() - b.get("x").getAsLong()) < 18
                            && Math.abs(a.get("y").getAsLong() - b.get("y").getAsLong()) < 18)
                        return false;
                }
            }
            return true;
        }

        void display(BufferedWriter out, String original, JsonArray slots, Runnable background) throws IOException {
            display(out,original,slots,background,row.get("width").getAsInt(),row.get("height").getAsInt());
        }

        void display(BufferedWriter out, String original, JsonArray slots, Runnable background,
                     int width, int height) throws IOException {
            display(out,original,slots,background,width,height,null);
        }

        void display(BufferedWriter out, String original, JsonArray slots, Runnable background,
                     int width, int height, Object recipe) throws IOException {
            JsonArray positions = slots;
            if (source.equals("emi")) {
                // A mixed ingredient has one frame shared by several resource kinds.
                positions = new JsonArray();
                Set<Integer> seen = new HashSet<>();
                for (var slot : slots)
                    if (seen.add(slot.getAsJsonObject().get("index").getAsInt())) positions.add(slot);
            }
            if (betterTemplate(positions) || (source.equals("emi") && draw == null && slots.size() == 0)) {
                row.addProperty("width",width);
                row.addProperty("height",height);
                JsonArray template = new JsonArray();
                for (JsonElement e : positions) {
                    JsonObject pos = new JsonObject();
                    e.getAsJsonObject().entrySet().forEach(p -> {
                        switch (p.getKey()) {
                            case "id","tag","entries","variants","count","chance","amount" -> { }
                            default -> pos.add(p.getKey(),p.getValue());
                        }
                    });
                    template.add(pos);
                }
                row.add("slots",template);
                if (background != null) draw = background;
            }
            // Energy is recipe metadata, not a physical slot in the viewer's background.
            RecipeEnergy.runtime(Bridge.this,types.getOrDefault(original,id),null,slots,recipe);
            JsonArray inputs = new JsonArray(), outputs = new JsonArray();
            for (JsonElement e : slots) {
                JsonObject s = e.getAsJsonObject();
                if (s.getAsJsonArray("entries").size()==0 && !s.has("tag") && !"energy".equals(s.get("kind").getAsString())) continue;
                JsonArray target = s.get("role").getAsString().equals("output") ? outputs : inputs;
                target.add(obj("kind",s.get("kind"),"entries",s.get("entries"),"count",s.get("count")));
            }
            if (types.containsKey(original)) {
                String type = types.get(original);
                String station = stationTypes.get(original);
                link(type);
                int priority = categoryPriority(id,type,station);
                // A missing compat tag can leave the native input slot empty.
                // Its output still has a precise position on this background.
                if (outputs.size()>0 && (priority >= 2 || inputs.size()>0)) {
                    recordViewerLayout(original,id,slots,priority,"id");
                }
                return;
            }
            // EMI and informational JEI cards do not produce craftable outputs.
            if ((source.equals("emi") && outputs.size()==0)
                    || (source.equals("jei") && informationalCategory(id))) return;
            if (inputs.size()==0 || outputs.size()==0) {
                if (slots.size()==0) throw new IllegalArgumentException("Incomplete display");
                warn(id+": incomplete viewer display");
                if (outputs.size()==0) return;
            }
            String key = signature(slots);
            if ((original == null || !types.containsKey(original)) && signatures.containsKey(key)) {
                String matchedType = signatures.get(key);
                link(matchedType);
                String uniqueId = uniqueSignatureIds.get(key);
                if (uniqueId != null && !uniqueId.isEmpty() && outputs.size()>0) {
                    int priority = categoryPriority(id,matchedType,stationTypes.get(uniqueId));
                    if (canOverrideMatch(uniqueId,priority,"signature")) {
                        recordViewerLayout(uniqueId,id,slots,priority,"signature");
                    }
                }
                return;
            }
            String physKey = physicalSignature(slots);
            if ((original == null || !types.containsKey(original))
                    && !"[]".equals(physKey) && physicalSignatures.containsKey(physKey)) {
                String matchedType = physicalSignatures.get(physKey);
                link(matchedType);
                String uniqueId = uniquePhysicalSignatureIds.get(physKey);
                if (uniqueId != null && !uniqueId.isEmpty() && outputs.size()>0) {
                    int priority = categoryPriority(id,matchedType,stationTypes.get(uniqueId));
                    if (canOverrideMatch(uniqueId,priority,"signature")) {
                        recordViewerLayout(uniqueId,id,slots,priority,"signature");
                    }
                }
                return;
            }
            if ((original == null || !types.containsKey(original))
                    && !id.startsWith("minecraft:")
                    && inputs.size()>0 && outputs.size()>0) {
                String outKey = outputKey(outputs);
                String exactKey = outKey.isEmpty() ? null : id + "\n" + outKey;
                String uniqueOutput = exactKey == null ? null : uniqueOutputIds.get(exactKey);
                String ns = namespace(id);
                if (exactKey != null && uniqueOutput == null && !uniqueOutputIds.containsKey(exactKey) && !ns.isEmpty()) {
                    uniqueOutput = uniqueNamespaceOutputIds.get(ns + "\n" + outKey);
                }
                if (uniqueOutput == null || uniqueOutput.isEmpty()) {
                    List<String> displayConcrete = concreteInputs(slots);
                    if (!outKey.isEmpty() && !displayConcrete.isEmpty()) {
                        List<RecipeCandidate> candidates = outputCandidates.get(exactKey);
                        if (candidates == null && !ns.isEmpty()) {
                            candidates = namespaceOutputCandidates.get(ns + "\n" + outKey);
                        }
                        uniqueOutput = disambiguateByConcreteInputs(candidates, displayConcrete);
                    }
                }
                if (uniqueOutput != null && !uniqueOutput.isEmpty()) {
                    int priority = categoryPriority(id,types.get(uniqueOutput),stationTypes.get(uniqueOutput));
                    if (canOverrideMatch(uniqueOutput,priority,"output_unique")) {
                        link(types.get(uniqueOutput));
                        recordViewerLayout(uniqueOutput,id,slots,priority,"output_unique");
                        return;
                    }
                }
                List<String> displayConcrete = concreteInputs(slots);
                String inKey = inputKey(displayConcrete);
                if (!inKey.isEmpty()) {
                    String uniqueInput = uniqueInputIds.get(id + "\n" + inKey);
                    if (uniqueInput != null && !uniqueInput.isEmpty()) {
                        int priority = categoryPriority(id,types.get(uniqueInput),stationTypes.get(uniqueInput));
                        if (canOverrideMatch(uniqueInput,priority,"input_unique")) {
                            link(types.get(uniqueInput));
                            recordViewerLayout(uniqueInput,id,slots,priority,"input_unique");
                            return;
                        }
                    }
                }
            }
            link(id);
            String synthetic = "modklin_bridge:"+source+"/"+UUID.nameUUIDFromBytes(
                    (id+key+original).getBytes(StandardCharsets.UTF_8));
            if (!displayIds.add(synthetic)) return;
            JsonObject raw = obj("type",id,"ingredients",inputs,"results",outputs);
            out.write(JSON.toJson(obj("id",synthetic,"source",source,"category_id",id,
                    "id_origin","synthetic","recipe_type",id,"slots",slots,
                    "raw_json",raw,"outputs",RecipeOutputs.read(raw,slots))));
            out.newLine();
        }
    }
}
