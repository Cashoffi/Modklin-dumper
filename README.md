# ![Modklin](common/src/main/resources/assets/modklin_bridge/icon.png) Modklin Dumper · Minecraft 1.20.1

**English** · [Русский](README.ru.md) · [Releases](https://github.com/Cashoffi/Modklin-dumper/releases) · [Other versions](https://github.com/Cashoffi/Modklin-dumper#choose-a-build) · [Report a problem](https://github.com/Cashoffi/Modklin-dumper/issues)

**For [Modklin](https://github.com/Cashoffi/Modklin) users.** This client mod takes a snapshot of the recipes, tags and icons in your Minecraft **1.20.1** instance. Open that instance in the desktop editor to see what your pack actually loaded.

## Choose one JAR

Use Java **17** and match the last part of the filename to your loader. The table lists build dependencies. In-game coverage depends on the pack.

| Loader | File ending | Fabric API | Optional recipe viewer |
| --- | --- | --- | --- |
| Forge 47.3.0 | `-forge.jar` | — | JEI 15 |
| Fabric Loader 0.16.14 | `-fabric.jar` | 0.92.2+1.20.1 | JEI 15 / REI 12 |

The viewer adds machine layouts and backgrounds. You can export basic game data without one. For Create recipes, the snapshot records fluid amounts in mB independently of the tank fill shown in JEI.

## From Minecraft to Modklin

1. Place one matching JAR in the instance’s `mods` folder. Install Fabric API if you use Fabric.
2. Open a single-player world in the pack. Back up any snapshot you want to keep. A full export replaces `.modklin/dump/` in the game folder.
3. Enter `/modklin dump` in chat and keep the world open until the completion message appears.
4. Open the same instance in Modklin. After changing mods or recipes, repeat the full export.

**Changed a resource pack?** Run `/modklin dump icons` after the first snapshot to redraw only the icons.

**Missing data?** Check `capabilities` in `.modklin/dump/manifest.json`. If machine categories are missing, check the viewer version above and run a full export again.

## Build from source

Use JDK 17. Run `sh gradlew clean build` on Linux or `.\gradlew.bat clean build` in Windows PowerShell. Look for `modklin-bridge-<version>+mc1.20.1-<loader>.jar` in each loader’s `build/libs/` folder.

[GPLv3](LICENSE) · Cashoffi
