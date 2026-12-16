# Modklin Bridge 0.1.0 для Minecraft 1.12.2

Клиентский мод для Forge 14.23.5.2860 экспортирует данные мира для десктопного Modklin по контракту Bridge v1.

## Сборка

Запускайте Gradle Wrapper 8.14.3 на JDK 17 или 21. ForgeGradle 6.0.54 использует MCP stable 39. Для компиляции и тестов нужен JDK 8. Если он не установлен, Gradle скачает его через Foojay. Для первой сборки нужен интернет.

```sh
./gradlew clean build
```

В PowerShell используйте `.\gradlew.bat clean build`. Готовый файл после `reobfJar` находится в `build/libs/modklin-bridge-0.1.0+mc1.12.2-forge.jar`.

## Экспорт

1. Скопируйте JAR в папку `mods` клиента и запустите Forge 1.12.2.
2. Войдите в мир и выполните `/modklin dump`. Сбор реестров и рецептов синхронный. Иконки и фоны обрабатываются порциями в конце кадров. Дождитесь сообщения о завершении.
3. Откройте `.modklin/dump/manifest.json` в каталоге игры. Для одиночного мира ожидается `integrated_server`, для подключения к серверу — `client`. Данные ограничены тем, что доступно клиенту.

| Файл | Данные |
| --- | --- |
| `registries.json` | Предметы с реальными ID и метаданными, блоки, сущности, биомы и жидкости |
| `tags.json` | Группы OreDictionary. Значение 32767 хранится с `meta_wildcard: true` |
| `names.json`, `creative_tabs.json` | Названия на языке клиента и содержимое вкладок |
| `recipes.ndjson` | Рецепты верстака и печки, варианты ингредиентов и слоты. У печки синтетические ID |
| `loot_tables.ndjson` | Идентификаторы таблиц из `LootTableList.getAll()` |

Поле `raw_json` описывает восстановленные данные рецепта. Источник верстака обозначен как `forge_registry`. Для динамических рецептов без статического результата возможны записи с `encoding_error` и статус секции `partial`.

## Иконки

В `manifest.json` секция `capabilities.icons` содержит `size: 64`, статус `complete` или `partial` и три шаблона. Все пути отсчитываются от `.modklin/dump/`. PNG имеют размер 64×64.

| Поле | Условие | Шаблон |
| --- | --- | --- |
| `item_pattern` | `legacy_meta == 0` | `icons/items/<namespace>/<path>.png` |
| `item_meta_pattern` | `legacy_meta > 0` | `icons/items/<namespace>/<path>__meta_<meta>.png` |
| `fluid_pattern` | Жидкость | `icons/fluids/<namespace>/<path>.png` |

Для `minecraft:leaves` с метаданными 3 путь равен `icons/items/minecraft/leaves__meta_3.png`. Метаданные записываются десятичным числом. Для нескольких вариантов NBT одной пары ID и метаданных берётся первый из `registries.json`. Для ID жидкости без пространства имён используется `minecraft`, например `icons/fluids/minecraft/water.png`. Жидкость рисуется по неподвижной текстуре с цветом Forge.

Полный экспорт повторно использует непустые PNG иконок через жёсткие ссылки или копирование. После смены ресурспака выполните `/modklin dump icons`. Команда заново рисует иконки по сохранённому реестру и заменяет только `icons/` и манифест. Сначала нужен полный дамп. При изменении состава модов обновите полный дамп перед перерисовкой.

## Категории JEI 4

JEI 4.16–4.24 устанавливается отдельно на клиенте по желанию. Без JEI у `capabilities.categories` статус `unavailable`. При доступном API секция содержит `file: "categories.json"` и статус `complete` или `partial`.

`categories.json` — массив видимых категорий JEI. Каждая запись содержит `id`, `title`, логические размеры `width` и `height`, `icon_item` (стек или `null`), `workstations` (катализаторы с `id` и для предметов `legacy_meta`), `recipe_types`, `slots` и `background_png`.

- Сопоставляйте поле `recipe_type` из `recipes.ndjson` со списком `recipe_types`. Типы `minecraft:crafting_shaped` и `minecraft:crafting_shapeless` относятся к `minecraft.crafting`, тип `minecraft:smelting` к `minecraft.smelting`.
- Слоты первого рецепта содержат `kind` (`item` или `fluid`), индекс JEI `index`, `role` (`input` или `output`), `x`, `y`, `width`, `height`. У машин с динамической раскладкой другие рецепты могут отличаться.
- `background_png` указывает на `backgrounds/<index>_<sanitized_id>.png`. Индекс начинается с нуля, символы вне `[A-Za-z0-9._-]` заменяются на `_`. Фон содержит один кадр с дополнительной графикой категории без отрисовки содержимого слотов. Для наложения на исходный PNG умножайте координаты от левого верхнего угла и размеры слотов на 2. При сбое фон равен `null`, экспорт продолжается.

## Карта классов

Код находится в `src/main/java/dev/modklin/bridge`.

- `ModklinBridge` регистрирует клиентскую команду и выводит переводимые сообщения.
- `RenderJob` обрабатывает очередь иконок и категорий в `RenderTickEvent`.
- `Capture` рисует в прозрачный Framebuffer и записывает PNG.
- `JeiPlugin` получает реестр JEI, извлекает слоты и рисует фоны.
- `Snapshot` читает реестры, вкладки, названия, группы руд и таблицы лута.
- `Recipes` собирает строки NDJSON для верстака и печки.
- `Bridge` формирует манифест и JSON-записи Bridge v1.
- `Publisher` готовит каталог `pending-*` и публикует дамп. Если Windows запрещает переименование каталога, заменяет файлы по отдельности и переносит манифест последним.

Тесты `BridgeTest` лежат в `src/test/java`.
