# ![Modklin](icon.png) Modklin Dumper

[English](README.md) · **Русский** · [Сообщить об ошибке](https://github.com/Cashoffi/Modklin-dumper/issues) · [GPLv3](LICENSE) · [Выпуски](https://github.com/Cashoffi/Modklin-dumper/releases)

Modklin Dumper — клиентский мод для Minecraft Java. Он сохраняет рецепты, теги и иконки предметов вашей сборки для работы в [редакторе Modklin](https://github.com/Cashoffi/Modklin).

## Как сделать снимок

1. Выберите JAR для вашей версии Minecraft и загрузчика. Поместите его в папку `mods` экземпляра. Для Fabric установите подходящую версию Fabric API.
2. Откройте одиночный мир с нужными модами и датапаками. Если хотите сохранить предыдущий снимок, сделайте его копию до выгрузки. Полный экспорт заменит старый снимок.
3. Введите в чате `/modklin dump`. Дождитесь сообщения о завершении, оставаясь в мире.
4. Откройте тот же экземпляр в Modklin. Редактор прочитает снимок из `.modklin/dump/` в игровой папке.

После смены ресурспака выполните `/modklin dump icons`, чтобы обновить иконки по последнему снимку. Если изменились моды или рецепты, сначала сделайте полный экспорт.

## Как выбрать сборку

Выберите версию Minecraft и загрузчик. В каждом выпуске есть файлы мода и контрольные суммы SHA-256. Если список пуст, для этой версии ещё нет опубликованных сборок. Работа в игре проверена не для всех сочетаний. Поддержка просмотрщиков рецептов зависит от ветки.

| Minecraft Java | Загрузчик | Java | Инструкции | Выпуски |
| --- | --- | --- | --- | --- |
| **1.12.2** | Forge | 8 | [EN](https://github.com/Cashoffi/Modklin-dumper/blob/1.12.2/README.md) · [RU](https://github.com/Cashoffi/Modklin-dumper/blob/1.12.2/README.ru.md) | [JAR](https://github.com/Cashoffi/Modklin-dumper/releases?q=mc1.12.2-v) |
| **1.16.5** | Forge, Fabric | 8 | [EN](https://github.com/Cashoffi/Modklin-dumper/blob/1.16.5/README.md) · [RU](https://github.com/Cashoffi/Modklin-dumper/blob/1.16.5/README.ru.md) | [JAR](https://github.com/Cashoffi/Modklin-dumper/releases?q=mc1.16.5-v) |
| **1.18.2** | Forge, Fabric | 17 | [EN](https://github.com/Cashoffi/Modklin-dumper/blob/1.18.2/README.md) · [RU](https://github.com/Cashoffi/Modklin-dumper/blob/1.18.2/README.ru.md) | [JAR](https://github.com/Cashoffi/Modklin-dumper/releases?q=mc1.18.2-v) |
| **1.19.2** | Forge, Fabric | 17 | [EN](https://github.com/Cashoffi/Modklin-dumper/blob/1.19.2/README.md) · [RU](https://github.com/Cashoffi/Modklin-dumper/blob/1.19.2/README.ru.md) | [JAR](https://github.com/Cashoffi/Modklin-dumper/releases?q=mc1.19.2-v) |
| **1.20.1** | Forge, Fabric | 17 | [EN](https://github.com/Cashoffi/Modklin-dumper/blob/1.20.1/README.md) · [RU](https://github.com/Cashoffi/Modklin-dumper/blob/1.20.1/README.ru.md) | [JAR](https://github.com/Cashoffi/Modklin-dumper/releases?q=mc1.20.1-v) |
| **1.21.1** | NeoForge, Fabric | 21 | [EN](https://github.com/Cashoffi/Modklin-dumper/blob/1.21.1/README.md) · [RU](https://github.com/Cashoffi/Modklin-dumper/blob/1.21.1/README.ru.md) | [JAR](https://github.com/Cashoffi/Modklin-dumper/releases?q=mc1.21.1-v) |

Файлы по-прежнему называются `modklin-bridge-<версия>+mc<версия_игры>-<загрузчик>.jar`. Внутренний ID мода — `modklin_bridge`. Устанавливайте только одну копию на экземпляр.

## Разработка

В основной ветке находится документация. Инструкции по сборке приведены в README соответствующей ветки. Порты на 26.1.2 и 26.4 пока в планах.

Для сообщений команд используйте одинаковые ключи перевода в `en_us` и `ru_ru`. Резервный язык — английский.

**Автор** — Cashoffi · [Исходный код](https://github.com/Cashoffi/Modklin-dumper) · [GNU GPL v3](LICENSE)

## Сборка и выпуски

При отправке изменений кода в версионную ветку GitHub Actions собирает и проверяет JAR. Для выпуска откройте [Modklin Dumper](https://github.com/Cashoffi/Modklin-dumper/actions/workflows/dumper.yml), нажмите **Run workflow** и выберите ветку `main`.

1. Выберите версию Minecraft или `all` для всех шести веток.
2. Выберите `build` для проверки, `draft` для черновиков или `publish` для публикации новых выпусков.
3. Проверьте результат в Actions. Каждый выпуск привязан к коммиту соответствующей ветки. Если черновик уже создан, откройте его в Releases и нажмите **Publish release**.

Перед повторным выпуском для той же версии Minecraft обновите версию мода в Gradle и метаданных всех загрузчиков. Пример тега — `mc1.21.1-v0.1.0`.
