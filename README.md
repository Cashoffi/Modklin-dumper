# ![Modklin](common/src/main/resources/assets/modklin_bridge/icon.png) Modklin Dumper · Minecraft 1.21.1

**English** · [Русский](README.ru.md) · [Releases](https://github.com/Cashoffi/Modklin-dumper/releases) · [Other versions](https://github.com/Cashoffi/Modklin-dumper#choose-a-build) · [Report a problem](https://github.com/Cashoffi/Modklin-dumper/issues)

**For [Modklin](https://github.com/Cashoffi/Modklin) users.** This client mod takes a snapshot of the recipes, tags and icons in your Minecraft **1.21.1** instance. Open that instance in the desktop editor to see what your pack actually loaded.

## Choose one JAR

Use Java **21** and match the last part of the filename to your loader. The table lists build dependencies. In-game coverage depends on the pack.

| Loader | File ending | Fabric API | Optional recipe viewer |
| --- | --- | --- | --- |
| NeoForge 21.1.219 | `-neoforge.jar` | — | JEI 19 / EMI 1.1 |
| Fabric Loader 0.16.14 | `-fabric.jar` | 0.116.6+1.21.1 | JEI 19 / EMI 1.1 / REI 16 |

The viewer adds machine layouts and backgrounds. You can export basic game data without one. Use `/modklin dump` for Bridge v1. NeoForge also provides `/modklin legacy` for older schema v2 projects. Back up your snapshot before switching formats.

## From Minecraft to Modklin

1. Place one matching JAR in the instance’s `mods` folder. Install Fabric API if you use Fabric.
2. Open a single-player world in the pack. Back up any snapshot you want to keep. A full export replaces `.modklin/dump/` in the game folder.
3. Enter `/modklin dump` in chat and keep the world open until the completion message appears.
4. Open the same instance in Modklin. After changing mods or recipes, repeat the full export.

**Changed a resource pack?** Run `/modklin dump icons` after the first snapshot to redraw only the icons.

**Missing data?** Check `capabilities` in `.modklin/dump/manifest.json`. If machine categories are missing, check the viewer version above and run a full export again.

Bridge v1 item rows in `registries.json` include an optional zero-based integer `sort_order`. Older dumps may omit it. JEI or EMI supplies the initial order. Remaining items follow creative tabs (Minecraft first), then registry order. Air is excluded and block rows require a matching item with the same ID. Run a full export to refresh this list.

In `recipes.ndjson`, `station_type` is the optional registered Minecraft RecipeType and `category_id` identifies the selected viewer layout. A modded serializer can use the standard crafting table. Keep its original `recipe_type` and patch `raw_json` in place to preserve custom fields. For reversible `mekanism:rotary` recipes, `slots` and `outputs` describe the displayed direction. `raw_json` retains both conversions.

For powered Mekanism machines, an input slot with `kind: "energy"` reports the total FE per operation without upgrades in `amount` and `count`. The dumper uses the loaded machine settings and FE conversion, with `duration` in ticks and `joules_per_tick` on the slot. The reaction chamber's `energy_required` adds to the base rate. Thermal evaporation and solar activation have no electrical input.

Bridge v1 also reads machine energy from recipe JSON and public recipe or viewer accessors on both loaders. A declared total takes precedence over a per-tick rate. Rates require a tick duration. Conventional unitless energy fields assume FE, RF is treated as equivalent, and explicitly incompatible units are skipped. A missing energy slot can mean the mod did not expose a cost.

Modern Industrialization and Extended Industrialization recipes with `eu` and `duration` have an optional `energy_cost` object with `unit` (EU), `amount` per operation, `per_tick` and `duration`. Readers that only support FE can ignore this object.

## Build from source

Use JDK 21. Run `sh gradlew clean build` on Linux or `.\gradlew.bat clean build` in Windows PowerShell. Look for `modklin-bridge-<version>+mc1.21.1-<loader>.jar` in each loader’s `build/libs/` folder.

[GPLv3](LICENSE) · Cashoffi

## Bridge v1 · ItemStack variants

For item slots and outputs, optional `variants` lists individual stacks with
`id`, `count` and an optional registry-encoded DataComponentPatch in `components`.
Missing components mean an unmodified stack unless `components_error` is set.
Multiple variants can share an ID. Match by ID and components, not by indexing
the legacy `entries`. Viewer examples do not grant permission to patch ingredients.
In registries.json, `kind: enchantment` includes id, name, language, max_level,
supported_items and exclusive_set from the synchronized registry.
