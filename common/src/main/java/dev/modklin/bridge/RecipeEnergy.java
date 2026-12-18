package dev.modklin.bridge;

import com.google.gson.*;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.*;

/** Electrical inputs only. Never infer a cost from a capacity, a multiplier or a tooltip percentage. */
final class RecipeEnergy {
    private static final List<String> TOTAL = List.of("total_energy","totalEnergy","energy_total","energyTotal",
            "energy_cost","energyCost","energy_input","energyInput","energy_required","energyRequired",
            "required_energy","requiredEnergy","process_energy","processEnergy","fe_cost","feCost","rf_cost","rfCost","energy");
    private static final List<String> RATE = List.of("energy_per_tick","energyPerTick","energy_usage_per_tick",
            "energyUsagePerTick","fe_per_tick","fePerTick","rf_per_tick","rfPerTick","fept","rfpt");
    private static final List<String> TICKS = List.of("duration_ticks","durationTicks","processing_ticks","processingTicks",
            "ticks","duration","processing_time","processingTime","process_time","processTime","time","cookTime","cookingtime");
    private static final List<String> UNITS = List.of("energy_unit","energyUnit");

    static boolean inputKey(String key) {
        return TOTAL.contains(key) || RATE.contains(key);
    }

    private static JsonElement first(JsonObject obj, List<String> keys) {
        for (String key : keys) if (obj.has(key) && !obj.get(key).isJsonNull()) return obj.get(key);
        return null;
    }

    static JsonObject input(JsonArray slots) {
        for (var element : slots) {
            var slot = element.getAsJsonObject();
            if ("energy".equals(slot.get("kind").getAsString()) && "input".equals(slot.get("role").getAsString()))
                return slot;
        }
        return null;
    }

    private static long positive(JsonElement value) {
        long amount = value.getAsBigDecimal().longValueExact();
        if (amount <= 0) throw new IllegalArgumentException("Expected positive energy or duration");
        return amount;
    }

    private static boolean generator(String type) {
        return type.endsWith(":generator") || type.endsWith("_generator") || type.endsWith(":fuel")
                || type.endsWith("_fuel") || type.endsWith(":energy_conversion");
    }

    private static boolean industrialization(String type) {
        return type.startsWith("modern_industrialization:") || type.startsWith("extended_industrialization:");
    }

    // Older Bridge readers assume FE for every energy slot. Keep EU costs separate.
    static void nativeCost(Bridge bridge, JsonObject row, JsonObject raw) {
        String type = raw.get("type").getAsString();
        if (!industrialization(type) || !raw.has("eu") || !raw.has("duration")) return;
        try {
            long rate = positive(raw.get("eu")), ticks = positive(raw.get("duration"));
            row.add("energy_cost",Bridge.obj("unit","EU","amount",Math.multiplyExact(rate,ticks),
                    "per_tick",rate,"duration",ticks));
        } catch (RuntimeException e) {
            bridge.warn(type+" invalid EU cost: "+e.getMessage());
        }
    }

    static void append(Bridge bridge, JsonObject raw, JsonArray slots) {
        if (input(slots) != null) return;
        if (generator(raw.get("type").getAsString()) && !raw.has("energy_input") && !raw.has("energyInput")) return;
        JsonElement value = first(raw,TOTAL);
        boolean rate = value == null;
        if (rate) value = first(raw,RATE);
        if (value == null || value.isJsonArray()) return;
        JsonElement unit = first(raw,UNITS);
        JsonElement ticks = first(raw,TICKS);
        try {
            if (value instanceof JsonObject spec) {
                if (spec.has("unit")) unit = spec.get("unit");
                if (ticks == null) ticks = first(spec,TICKS);
                value = first(spec,List.of("total","amount","value","energy","cost"));
                if (value == null) {
                    value = first(spec,List.of("per_tick","perTick","energy_per_tick","energyPerTick"));
                    rate = true;
                }
            }
            if (value == null || !value.isJsonPrimitive()) return;
            if (unit != null) {
                String symbol = unit.getAsString().trim().toUpperCase(Locale.ROOT);
                if (Set.of("FE/T","RF/T","FE/TICK","RF/TICK").contains(symbol)) rate = true;
                else if (!symbol.equals("FE") && !symbol.equals("RF")) {
                    bridge.warn(raw.get("type")+" unsupported energy unit "+symbol);
                    return;
                }
            }
            if (rate && ticks == null) {
                bridge.warn(raw.get("type")+" missing duration for energy per tick");
                return;
            }
            if (value.getAsBigDecimal().signum() == 0) return;
            long amount = positive(value);
            long duration = rate ? positive(ticks) : 1;
            long total = Math.multiplyExact(amount,duration);
            var slot = Bridge.slot("energy",true,slots.size(),0,54+18*slots.size(),18,18,List.of(),total);
            slot.addProperty("unit","FE");
            if (rate) {
                slot.addProperty("duration",duration);
                slot.addProperty("fe_per_tick",amount);
            }
            slots.add(slot);
        } catch (RuntimeException e) {
            bridge.warn(raw.get("type")+" invalid energy: "+e.getMessage());
        }
    }

    // Cache only public, zero-argument accessors. Do not retain recipe instances.
    private static final List<String> COST_METHODS = List.of("getTotalEnergy","getEnergyCost","getEnergyRequired",
            "getRequiredEnergy","getTotalProcessEnergy","energyCost","totalEnergy");
    private static final List<String> RATE_METHODS = List.of("getEnergyPerTick","getFePerTick","getRfPerTick","energyPerTick");
    private static final List<String> TIME_METHODS = List.of("getDuration","getProcessingTime","getProcessTime",
            "getTotalProcessTime","getTicksRequired","getTicks","duration");
    private static final ClassValue<Map<String,Method>> METHODS = new ClassValue<>() {
        @Override protected Map<String,Method> computeValue(Class<?> type) {
            Map<String,Method> result = new HashMap<>();
            for (Method method : type.getMethods()) {
                if (method.getParameterCount() != 0 || Modifier.isStatic(method.getModifiers())) continue;
                String key = method.getName();
                if (COST_METHODS.contains(key) || RATE_METHODS.contains(key) || TIME_METHODS.contains(key)
                        || key.equals("getEnergyUnit")) result.put(key,method);
            }
            return result;
        }
    };

    private static Number read(Object source, Map<String,Method> methods, List<String> keys)
            throws ReflectiveOperationException {
        for (String key : keys) {
            var method = methods.get(key);
            if (method != null && method.invoke(source) instanceof Number number) return number;
        }
        return null;
    }

    static boolean declared(JsonObject raw) {
        return first(raw,TOTAL) != null || first(raw,RATE) != null || raw.has("energy_output") || raw.has("energyOutput");
    }

    static void runtime(Bridge bridge, String type, JsonObject raw, JsonArray slots, Object source) {
        if (source == null || type.startsWith("mekanism:") || type.startsWith("minecraft:")
                || generator(type) || industrialization(type) || input(slots) != null) return;
        if (raw != null && declared(raw)) return;
        for (var element : slots)
            if ("energy".equals(element.getAsJsonObject().get("kind").getAsString())) return;
        try {
            var methods = METHODS.get(source.getClass());
            if (methods.isEmpty()) return;
            Number cost = read(source,methods,COST_METHODS);
            JsonObject data = Bridge.obj("type",type);
            if (cost != null) data.addProperty("energy_cost",cost);
            else {
                Number perTick = read(source,methods,RATE_METHODS);
                if (perTick == null) return;
                data.addProperty("energy_per_tick",perTick);
                JsonElement ticks = raw == null ? null : first(raw,TICKS);
                if (ticks != null) data.add("duration",ticks);
                else data.addProperty("duration",read(source,methods,TIME_METHODS));
            }
            JsonElement unit = raw == null ? null : first(raw,UNITS);
            if (unit != null) data.add("energy_unit",unit);
            else if (methods.containsKey("getEnergyUnit"))
                data.addProperty("energy_unit",String.valueOf(methods.get("getEnergyUnit").invoke(source)));
            append(bridge,data,slots);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            bridge.warn(type+" energy accessor: "+e);
        }
    }
}
