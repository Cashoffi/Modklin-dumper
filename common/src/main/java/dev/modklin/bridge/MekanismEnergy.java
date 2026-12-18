package dev.modklin.bridge;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.*;
import java.util.function.LongSupplier;

// Baseline operation costs for Mekanism 10.7 machines without upgrades.
// Evaporation and solar activation have no electrical input.
final class MekanismEnergy {
    private static final Map<String,String> USAGE = Map.ofEntries(
            Map.entry("crushing","crusher"),
            Map.entry("enriching","enrichmentChamber"),
            Map.entry("smelting","energizedSmelter"),
            Map.entry("compressing","osmiumCompressor"),
            Map.entry("combining","combiner"),
            Map.entry("purifying","purificationChamber"),
            Map.entry("injecting","chemicalInjectionChamber"),
            Map.entry("metallurgic_infusing","metallurgicInfuser"),
            Map.entry("sawing","precisionSawmill"),
            Map.entry("painting","paintingMachine"),
            Map.entry("crystallizing","chemicalCrystallizer"),
            Map.entry("oxidizing","chemicalOxidizer"),
            Map.entry("dissolution","chemicalDissolutionChamber"),
            Map.entry("pigment_extracting","pigmentExtractor"),
            Map.entry("chemical_infusing","chemicalInfuser"),
            Map.entry("washing","chemicalWasher"),
            Map.entry("centrifuging","isotopicCentrifuge"),
            Map.entry("rotary","rotaryCondensentrator"),
            Map.entry("pigment_mixing","pigmentMixer"),
            Map.entry("reaction","pressurizedReactionBase"),
            Map.entry("nucleosynthesizing","antiprotonicNucleosynthesizer"));

    private final Map<String,Long> rates;
    private final double joulesPerFe;

    MekanismEnergy(Map<String,Long> rates, double joulesPerFe) {
        if (!Double.isFinite(joulesPerFe) || joulesPerFe <= 0) throw new IllegalArgumentException("Invalid FE conversion");
        this.rates = Map.copyOf(rates);
        this.joulesPerFe = joulesPerFe;
    }

    // Read once per dump. No Mekanism classes are required on other clients.
    static MekanismEnergy load(Bridge bridge) throws ReflectiveOperationException {
        Class<?> helper = Class.forName("mekanism.api.energy.IEnergyConversionHelper");
        Object fe = helper.getMethod("feConversion").invoke(helper.getField("INSTANCE").get(null));
        double ratio = (double)Class.forName("mekanism.api.energy.IEnergyConversion").getMethod("getConversion").invoke(fe);
        Object usage = Class.forName("mekanism.common.config.MekanismConfig").getField("usage").get(null);
        Map<String,Long> rates = new HashMap<>();
        for (var entry : USAGE.entrySet()) {
            try {
                var rate = (LongSupplier)usage.getClass().getField(entry.getValue()).get(usage);
                rates.put(entry.getKey(),rate.getAsLong());
            } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
                bridge.warn("Mekanism energy "+entry.getKey()+": "+e);
            }
        }
        try {
            var density = Class.forName("mekanism.common.util.ChemicalUtil").getMethod("hydrogenEnergyDensity");
            rates.put("separating",Math.multiplyExact(2L,(long)density.invoke(null)));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            bridge.warn("Mekanism separator energy: "+e);
        }
        return new MekanismEnergy(rates,ratio);
    }

    void append(Bridge bridge, JsonObject raw, JsonArray slots) {
        String type = raw.get("type").getAsString();
        if (!type.startsWith("mekanism:")) return;
        String machine = type.substring("mekanism:".length());
        Long base = rates.get(machine);
        if (base == null) return;
        for (var element : slots) {
            var slot = element.getAsJsonObject();
            if ("energy".equals(slot.get("kind").getAsString()) && "input".equals(slot.get("role").getAsString())) return;
        }
        try {
            long ticks = switch (machine) {
                case "reaction","nucleosynthesizing" -> number(raw,"duration",0);
                case "oxidizing","dissolution","pigment_extracting" -> 100;
                case "chemical_infusing","washing","centrifuging","rotary","pigment_mixing","separating" -> 1;
                default -> 200;
            };
            long perTick = switch (machine) {
                case "reaction" -> Math.addExact(base,number(raw,"energy_required",0));
                case "separating" -> Math.multiplyExact(base,number(raw,"energy_multiplier",1));
                default -> base;
            };
            if (ticks <= 0 || perTick < 0) throw new IllegalArgumentException("Invalid duration or rate");
            long total = (long)(Math.multiplyExact(perTick,ticks) / joulesPerFe);
            if (total <= 0) return;
            var input = Bridge.slot("energy",true,slots.size(),0,54+18*slots.size(),18,18,List.of(),total);
            input.addProperty("unit","FE");
            input.addProperty("duration",ticks);
            input.addProperty("joules_per_tick",perTick);
            slots.add(input);
        } catch (RuntimeException e) {
            bridge.warn(type+" energy: "+e);
        }
    }

    private static long number(JsonObject raw, String key, long fallback) {
        return raw.has(key) ? raw.get(key).getAsBigDecimal().longValueExact() : fallback;
    }
}
