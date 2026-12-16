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
    final Map<String,String> types = new HashMap<>();
    final Map<String,String> signatures = new HashMap<>();
    final Map<String,JsonArray> viewerSlots = new HashMap<>();
    final Set<String> displayIds = new HashSet<>();
    final JsonArray categories = new JsonArray();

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
        caps.add("categories", obj("status","unavailable"));
        JsonArray list = new JsonArray();
        new TreeMap<>(mods).forEach((id,v) -> list.add(obj("id",id,"version",v)));
        manifest = obj("bridge_schema_version",1,"mc_version","1.18.2","dump_id",UUID.randomUUID().toString(),
                "side", integrated ? "integrated_server" : "client","tag_system","registry_tags",
                "loader",obj("id",loader,"version",version),"mods",list,"capabilities",caps);
        resetIcons();
    }

    Bridge(JsonObject old, String loader) throws IOException {
        if (!"1.18.2".equals(old.get("mc_version").getAsString()) || old.get("bridge_schema_version").getAsInt()!=1
                || !loader.equals(old.getAsJsonObject("loader").get("id").getAsString())) throw new IOException("Wrong dump");
        manifest = old;
        caps = old.getAsJsonObject("capabilities");
        resetIcons();
    }

    private void resetIcons() {
        caps.add("icons",obj("status","complete","size",64,"item_pattern",ITEM,"fluid_pattern",FLUID));
    }

    static String icon(String kind, String id) {
        if (!id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")) throw new IllegalArgumentException(id);
        String[] parts = id.split(":");
        for (String part : id.split("[:/]",-1))
            if (part.isEmpty() || part.endsWith(".")) throw new IllegalArgumentException(id);
        return (kind.equals("fluid") ? FLUID : ITEM).replace("<namespace>",parts[0]).replace("<path>",parts[1]);
    }

    void partial(String section, String reason) {
        JsonObject cap = caps.getAsJsonObject(section);
        cap.addProperty("status","partial");
        if (!cap.has("reason")) cap.addProperty("reason",reason);
    }

    static JsonObject slot(String kind, boolean input, int index, int x, int y, int w, int h,
                           List<String> entries, int count) {
        return obj("kind",kind,"role",input ? "input" : "output","index",index,
                "x",x,"y",y,"width",w,"height",h,"entries",entries,"count",count);
    }

    static String signature(JsonArray slots) {
        List<String> parts = new ArrayList<>();
        for (JsonElement e : slots) {
            JsonObject s = e.getAsJsonObject();
            List<String> ids = new ArrayList<>();
            for (JsonElement id : s.getAsJsonArray("entries")) ids.add(id.getAsString());
            Collections.sort(ids);
            if (ids.isEmpty()) continue;
            parts.add(s.get("kind").toString()+s.get("role")+s.get("count")+ids);
        }
        Collections.sort(parts);
        return parts.toString();
    }

    void manager(BufferedWriter out, String id, JsonObject raw, JsonArray slots) throws IOException {
        String type = raw.get("type").getAsString();
        String line = JSON.toJson(obj("id",id,"source","recipe_manager","id_origin","registry",
                "recipe_type",type,"raw_json",raw,"slots",slots,"outputs",RecipeOutputs.read(raw,slots)));
        types.put(id,type);
        if (slots.size()>0) signatures.putIfAbsent(signature(slots),type);
        out.write(line);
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
        if (viewerSlots.isEmpty()) return;
        Path updated = file.resolveSibling("recipes.tmp");
        try (BufferedReader in = Files.newBufferedReader(file);
             BufferedWriter out = Files.newBufferedWriter(updated)) {
            String line;
            JsonParser parser = new JsonParser();
            while ((line = in.readLine()) != null) {
                JsonObject row = parser.parse(line).getAsJsonObject();
                if (row.has("recipe_type")) {
                    JsonArray slots = viewerSlots.remove(row.get("id").getAsString());
                    if (slots != null) {
                        row.add("slots",slots);
                        row.add("outputs",RecipeOutputs.read(row.getAsJsonObject("raw_json"),slots));
                        line = JSON.toJson(row);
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
        Runnable draw;
        boolean published;

        Category(String source, String id, String title, int w, int h) {
            this.source = source;
            this.id = id;
            row = obj("id",id,"title",title,"width",w,"height",h,"recipe_types",recipeTypes,
                    "workstations",stations,"icon_item",null,"slots",new JsonArray(),"background_png",null);
            // Vanilla crafting is already represented by RecipeManager. Only
            // publish this category if the viewer contributes a new recipe.
            if (!id.equals("minecraft:crafting")) {
                link(id);
                categories.add(row);
                published = true;
            }
        }

        void link(String type) {
            if (id.equals("minecraft:crafting") && !type.equals(id)) return;
            JsonPrimitive key = new JsonPrimitive(type);
            if (!recipeTypes.contains(key)) recipeTypes.add(key);
        }

        void display(BufferedWriter out, String original, JsonArray slots) throws IOException {
            if (row.getAsJsonArray("slots").size()==0 && slots.size()>0) {
                JsonArray template = new JsonArray();
                for (JsonElement e : slots) {
                    JsonObject pos = new JsonObject();
                    e.getAsJsonObject().entrySet().forEach(p -> {
                        if (!p.getKey().equals("entries") && !p.getKey().equals("count") && !p.getKey().equals("chance")) pos.add(p.getKey(),p.getValue());
                    });
                    template.add(pos);
                }
                row.add("slots",template);
            }
            JsonArray inputs = new JsonArray(), outputs = new JsonArray();
            for (JsonElement e : slots) {
                JsonObject s = e.getAsJsonObject();
                if (s.getAsJsonArray("entries").size()==0) continue;
                JsonArray target = s.get("role").getAsString().equals("input") ? inputs : outputs;
                target.add(obj("kind",s.get("kind"),"entries",s.get("entries"),"count",s.get("count")));
            }
            if (types.containsKey(original)) {
                String type = types.get(original);
                link(type);
                if (!type.startsWith("minecraft:") && inputs.size()>0 && outputs.size()>0)
                    viewerSlots.putIfAbsent(original,slots);
                return;
            }
            if (inputs.size()==0 || outputs.size()==0) throw new IllegalArgumentException("Incomplete display");
            String key = signature(slots);
            if ((original == null || id.equals("minecraft:crafting")) && signatures.containsKey(key)) {
                link(signatures.get(key));
                return;
            }
            if (!published) {
                categories.add(row);
                published = true;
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
