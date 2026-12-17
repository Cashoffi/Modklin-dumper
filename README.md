# ![Modklin](icon.png) Modklin Dumper

**English** · [Русский](README.ru.md) · [Report a problem](https://github.com/Cashoffi/Modklin-dumper/issues) · [GPLv3](LICENSE) · [Releases](https://github.com/Cashoffi/Modklin-dumper/releases)

Modklin Dumper is a client mod for Minecraft Java. It saves the recipes, tags and item icons from your pack so you can work with them in the [Modklin desktop editor](https://github.com/Cashoffi/Modklin).

## Export a snapshot

1. Choose the JAR for your exact Minecraft version and loader. Put it in the instance’s `mods` folder. On Fabric, install the matching Fabric API.
2. Open a single-player world with the mods and datapacks you want to inspect. Back up any snapshot you want to keep. A full export replaces the previous snapshot.
3. Enter `/modklin dump` in chat. Stay in the world until the export finishes.
4. Open the same instance in Modklin. The editor reads `.modklin/dump/` inside the game folder.

After changing a resource pack, run `/modklin dump icons` to refresh icons from the last snapshot. If you changed mods or recipes, run the full export first.

## Choose a build

Pick your Minecraft version and loader. Each release has its own files and SHA-256 checksums. If the release list is empty, no build has been published for that version yet. In-game behavior has not been verified for every combination. Recipe viewer integrations vary by branch.

| Minecraft Java | Loader | Java | Guides | Releases |
| --- | --- | --- | --- | --- |
| **1.12.2** | Forge | 8 | [EN](https://github.com/Cashoffi/Modklin-dumper/blob/1.12.2/README.md) · [RU](https://github.com/Cashoffi/Modklin-dumper/blob/1.12.2/README.ru.md) | [JAR](https://github.com/Cashoffi/Modklin-dumper/releases?q=mc1.12.2-v) |
| **1.16.5** | Forge, Fabric | 8 | [EN](https://github.com/Cashoffi/Modklin-dumper/blob/1.16.5/README.md) · [RU](https://github.com/Cashoffi/Modklin-dumper/blob/1.16.5/README.ru.md) | [JAR](https://github.com/Cashoffi/Modklin-dumper/releases?q=mc1.16.5-v) |
| **1.18.2** | Forge, Fabric | 17 | [EN](https://github.com/Cashoffi/Modklin-dumper/blob/1.18.2/README.md) · [RU](https://github.com/Cashoffi/Modklin-dumper/blob/1.18.2/README.ru.md) | [JAR](https://github.com/Cashoffi/Modklin-dumper/releases?q=mc1.18.2-v) |
| **1.19.2** | Forge, Fabric | 17 | [EN](https://github.com/Cashoffi/Modklin-dumper/blob/1.19.2/README.md) · [RU](https://github.com/Cashoffi/Modklin-dumper/blob/1.19.2/README.ru.md) | [JAR](https://github.com/Cashoffi/Modklin-dumper/releases?q=mc1.19.2-v) |
| **1.20.1** | Forge, Fabric | 17 | [EN](https://github.com/Cashoffi/Modklin-dumper/blob/1.20.1/README.md) · [RU](https://github.com/Cashoffi/Modklin-dumper/blob/1.20.1/README.ru.md) | [JAR](https://github.com/Cashoffi/Modklin-dumper/releases?q=mc1.20.1-v) |
| **1.21.1** | NeoForge, Fabric | 21 | [EN](https://github.com/Cashoffi/Modklin-dumper/blob/1.21.1/README.md) · [RU](https://github.com/Cashoffi/Modklin-dumper/blob/1.21.1/README.ru.md) | [JAR](https://github.com/Cashoffi/Modklin-dumper/releases?q=mc1.21.1-v) |

JAR names still follow `modklin-bridge-<version>+mc<minecraft>-<loader>.jar`. The internal mod ID is `modklin_bridge`. Install one copy per instance.

## Development

The default branch contains documentation. See the README on the relevant version branch for build instructions. The planned 26.1.2 and 26.4 ports are not listed as available builds.

Use matching translation keys in `en_us` and `ru_ru` for all command messages. English is the fallback language.

**Author** — Cashoffi · [Source](https://github.com/Cashoffi/Modklin-dumper) · [GNU GPL v3](LICENSE)

## Builds and releases

A code push to a Minecraft branch builds and checks the JARs in GitHub Actions. To prepare a release, open [Modklin Dumper](https://github.com/Cashoffi/Modklin-dumper/actions/workflows/dumper.yml), select **Run workflow** and use the `main` branch.

1. Select one Minecraft version or `all` for all six branches.
2. Select `build` to verify artifacts, `draft` to prepare drafts or `publish` to publish new releases.
3. Check the run in Actions. Each release targets the exact commit built from its Minecraft branch. To publish an existing draft, open it in Releases and select **Publish release**.

Before another release for the same Minecraft version, bump the mod version in Gradle and each loader’s metadata. Example tag — `mc1.21.1-v0.1.0`.
