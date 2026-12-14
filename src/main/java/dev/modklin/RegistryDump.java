package dev.modklin;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Stream;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;

record RegistryDump(String source, List<Entity> entities, Map<String,List<String>> entity_tags,
                    List<Named> biomes, Map<String,List<String>> biome_tags, List<String> dimensions,
                    List<String> structures, List<String> placed_features, List<Loot> loot_tables,
                    List<Advancement> advancements, List<Named> mob_effects, List<Named> enchantments) {
    record Entity(String id, String name, String category) {}
    record Named(String id, String name) {}
    record Loot(String id, String kind) {}
    record Advancement(String id, String title) {}

    static RegistryDump collect(Minecraft mc, RegistryAccess access) {
        var server = mc.getSingleplayerServer();
        var types = BuiltInRegistries.ENTITY_TYPE;
        var biomes = access.registryOrThrow(Registries.BIOME);
        var levels = server != null ? server.levelKeys() : Objects.requireNonNull(mc.player).connection.levels();
        return new RegistryDump(server == null ? "client_only" : "integrated_server",
            sorted(types.keySet()).map(id -> {
                var type = types.get(id);
                return new Entity(id.toString(), type.getDescription().getString(), type.getCategory().getName());
            }).toList(), Dump.tags(types, ""),
            sorted(biomes.keySet()).map(id -> {
                String key = id.toLanguageKey("biome");
                return new Named(id.toString(), I18n.exists(key) ? I18n.get(key) : id.toString());
            }).toList(), Dump.tags(biomes, ""),
            levels.stream().map(key -> key.location().toString()).sorted().toList(),
            server == null ? List.of() : ids(server.registryAccess().registry(Registries.STRUCTURE)),
            server == null ? List.of() : ids(server.registryAccess().registry(Registries.PLACED_FEATURE)),
            server == null ? List.of() : loot(server.reloadableRegistries().getKeys(Registries.LOOT_TABLE)),
            server == null ? List.of() : server.getAdvancements().getAllAdvancements().stream()
                .filter(holder -> !holder.id().getPath().startsWith("recipes/"))
                .map(holder -> new Advancement(holder.id().toString(), holder.value().display()
                    .map(display -> display.getTitle().getString()).orElse(holder.id().toString())))
                .sorted(Comparator.comparing(Advancement::id)).toList(),
            named(BuiltInRegistries.MOB_EFFECT, effect -> effect.getDisplayName().getString()),
            access.registry(Registries.ENCHANTMENT)
                .map(registry -> named(registry, enchantment -> enchantment.description().getString()))
                .orElse(List.of()));
    }

    private static Stream<ResourceLocation> sorted(Collection<ResourceLocation> keys) {
        return keys.stream().sorted(Comparator.comparing(ResourceLocation::toString));
    }

    private static List<String> ids(Optional<? extends Registry<?>> registry) {
        return registry.stream().flatMap(r -> r.keySet().stream()).map(Object::toString).sorted().toList();
    }

    private static <T> List<Named> named(Registry<T> registry, Function<T,String> name) {
        return sorted(registry.keySet())
            .map(id -> new Named(id.toString(), name.apply(registry.get(id)))).toList();
    }

    static List<Loot> loot(Collection<ResourceLocation> keys) {
        return sorted(keys).map(id -> {
            String path = id.getPath();
            String kind = switch (path.substring(0, path.indexOf('/') + 1)) {
                case "blocks/" -> "block";
                case "entities/" -> "entity";
                case "chests/" -> "chest";
                case "gameplay/" -> "gameplay";
                case "archaeology/" -> "archaeology";
                default -> "other";
            };
            return new Loot(id.toString(), kind);
        }).toList();
    }

    String summary() {
        return "Реестры: сущностей " + entities.size() + ", биомов " + biomes.size()
            + ", измерений " + dimensions.size() + ", структур " + structures.size()
            + ", фич " + placed_features.size() + ", лут-таблиц " + loot_tables.size();
    }
}
