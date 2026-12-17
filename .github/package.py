"""Validate the loader builds for one Minecraft branch and stage release assets."""
import hashlib
import json
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tomllib
import zipfile


def require(condition, message):
    if not condition:
        raise ValueError(message)


def verify(jar, loader, mc, version, java):
    with zipfile.ZipFile(jar) as archive:
        if mc == "1.12.2":
            meta = json.loads(archive.read("mcmod.info"))[0]
            identity = meta["modid"], meta["version"], meta["mcversion"]
            require(identity == ("modklin_bridge", version, mc), identity)
            icon = meta["logoFile"]
        elif loader == "fabric":
            meta = json.loads(archive.read("fabric.mod.json"))
            require(meta["id"] == "modklin_bridge", meta["id"])
            require(meta["version"] == f"{version}+mc{mc}", meta["version"])
            icon = meta["icon"]
        else:
            name = "neoforge.mods.toml" if loader == "neoforge" else "mods.toml"
            meta = tomllib.loads(archive.read(f"META-INF/{name}").decode())["mods"][0]
            require(meta["modId"] == "modklin_bridge", meta["modId"])
            require(meta["version"] == f"{version}+mc{mc}", meta["version"])
            icon = meta["logoFile"]
        require(archive.read(icon).startswith(b"\x89PNG"), f"Invalid icon in {jar}")
        ext = "lang" if mc == "1.12.2" else "json"
        for locale in ("en_us", "ru_ru"):
            require(archive.read(f"assets/modklin_bridge/lang/{locale}.{ext}"), locale)
        majors = {int.from_bytes(archive.read(n)[6:8], "big") for n in archive.namelist()
                  if n.startswith("dev/modklin/") and n.endswith(".class")}
        require(majors == {java + 44}, f"Unexpected bytecode in {jar}: {majors}")


def package(root, mc, dest):
    java = 8 if mc in ("1.12.2", "1.16.5") else 21 if mc == "1.21.1" else 17
    loaders = ["NeoForge" if mc == "1.21.1" else "Forge"]
    if mc != "1.12.2":
        loaders.append("Fabric")
    sha = subprocess.check_output(["git", "rev-parse", "HEAD"], cwd=root, text=True).strip()
    dest.mkdir()
    versions, rows, sums = set(), [], []
    for label in loaders:
        loader = label.lower()
        directory = root if mc == "1.12.2" else root / loader
        jars = list((directory / "build/libs").glob(f"modklin-bridge-*+mc{mc}-{loader}.jar"))
        require(len(jars) == 1, f"Expected one {label} JAR for {mc}, found {jars}")
        jar = jars[0]
        version = jar.name.removeprefix("modklin-bridge-").split("+")[0]
        require(re.fullmatch(r"[0-9]+\.[0-9]+\.[0-9]+", version), jar.name)
        verify(jar, loader, mc, version, java)
        versions.add(version)
        shutil.copyfile(jar, dest / jar.name)
        sums.append(f"{hashlib.sha256(jar.read_bytes()).hexdigest()}  {jar.name}")
        dependency = "Fabric API" if loader == "fabric" else "—"
        rows.append(f"| {label} | `{jar.name}` | {dependency} |")
    require(len(versions) == 1, "Loader versions differ")
    source = f"https://github.com/Cashoffi/Modklin-dumper/blob/{sha}"
    table = "\n".join(rows)
    viewers = {
        "1.12.2": "Forge · JEI 4",
        "1.16.5": "Forge · JEI 7 / Fabric · REI 5",
        "1.18.2": "Forge · JEI 9 / Fabric · JEI 10.2, REI 8",
        "1.19.2": "Forge · JEI 11 / Fabric · JEI 11, REI 9",
        "1.20.1": "Forge · JEI 15 / Fabric · JEI 15, REI 12",
        "1.21.1": "NeoForge · JEI 19, EMI 1.1 / Fabric · JEI 19, EMI 1.1, REI 16",
    }
    notes = f"""**Minecraft Java {mc} · Java {java} · Client / Клиент**

[Modklin](https://github.com/Cashoffi/Modklin) · [English guide]({source}/README.md) · [Инструкция]({source}/README.ru.md)

| Loader / Загрузчик | JAR | Dependency / Зависимость |
| --- | --- | --- |
{table}

**Optional viewers / Необязательные просмотрщики** — {viewers[mc]}

### English

Download **one JAR** for your loader from Assets and put it in `mods`. Open a single-player world and run `/modklin dump`. When the export finishes, open the same instance in Modklin to browse its recipes, tags and icons.

A full export replaces `.modklin/dump/`. Back up any snapshot you want to keep. After changing resource packs, use `/modklin dump icons`.

### Русский

Скачайте **один JAR** для своего загрузчика из раздела Assets и поместите в `mods`. Откройте одиночный мир и выполните `/modklin dump`. Дождитесь окончания выгрузки и откройте тот же экземпляр в Modklin для просмотра рецептов, тегов и иконок.

Полная выгрузка заменяет `.modklin/dump/`. Сохраните копию старого снимка, если он нужен. После смены ресурспака выполните `/modklin dump icons`.

---

Cashoffi · [GPLv3]({source}/LICENSE) · [Issues](https://github.com/Cashoffi/Modklin-dumper/issues)
"""
    for name, value in {"version.txt": versions.pop(), "commit.txt": sha,
                        "SHA256SUMS.txt": "\n".join(sums), "notes.md": notes}.items():
        (dest / name).write_text(value.rstrip() + "\n", encoding="utf-8", newline="\n")


if __name__ == "__main__":
    package(Path(sys.argv[1]), sys.argv[2], Path(sys.argv[3]))
