# ![Modklin](icon.png) Modklin Dumper

**English** · [Русский](README.ru.md) · [Report a problem](https://github.com/Cashoffi/Modklin-dumper/issues) · [GPLv3](LICENSE)

Modklin Dumper is a client mod for Minecraft Java. It saves the recipes, tags and item icons from your pack so you can work with them in the [Modklin desktop editor](https://github.com/Cashoffi/Modklin).

## Export a snapshot

1. Choose the JAR for your exact Minecraft version and loader. Put it in the instance’s `mods` folder. On Fabric, install the matching Fabric API.
2. Open a single-player world with the mods and datapacks you want to inspect. Back up any snapshot you want to keep. A full export replaces the previous snapshot.
3. Enter `/modklin dump` in chat. Stay in the world until the export finishes.
4. Open the same instance in Modklin. The editor reads `.modklin/dump/` inside the game folder.

After changing a resource pack, run `/modklin dump icons` to refresh icons from the last snapshot. If you changed mods or recipes, run the full export first.

## Choose a build

The links below lead to source branches. They show where implementations exist. In-game behavior has not been verified for every combination. Recipe viewer integrations vary by branch.

| Minecraft Java | Loader | Java |
| --- | --- | --- |
| [1.12.2](https://github.com/Cashoffi/Modklin-dumper/tree/1.12.2) | Forge | 8 |
| [1.16.5](https://github.com/Cashoffi/Modklin-dumper/tree/1.16.5) | Forge, Fabric | 8 |
| [1.18.2](https://github.com/Cashoffi/Modklin-dumper/tree/1.18.2) | Forge, Fabric | 17 |
| [1.19.2](https://github.com/Cashoffi/Modklin-dumper/tree/1.19.2) | Forge, Fabric | 17 |
| [1.20.1](https://github.com/Cashoffi/Modklin-dumper/tree/1.20.1) | Forge, Fabric | 17 |
| [1.21.1](https://github.com/Cashoffi/Modklin-dumper/tree/1.21.1) | NeoForge, Fabric | 21 |

JAR names still follow `modklin-bridge-<version>+mc<minecraft>-<loader>.jar`. The internal mod ID is `modklin_bridge`. Install one copy per instance.

## Development

The default branch contains documentation. See the README on the relevant version branch for build instructions. The planned 26.1.2 and 26.4 ports are not listed as available builds.

Use matching translation keys in `en_us` and `ru_ru` for all command messages. English is the fallback language.

**Author** — Cashoffi · [Source](https://github.com/Cashoffi/Modklin-dumper) · [GNU GPL v3](LICENSE)
