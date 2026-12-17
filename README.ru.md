# ![Modklin](icon.png) Modklin Dumper

[English](README.md) · **Русский** · [Сообщить об ошибке](https://github.com/Cashoffi/Modklin-dumper/issues) · [GPLv3](LICENSE)

Modklin Dumper — клиентский мод для Minecraft Java. Он сохраняет рецепты, теги и иконки предметов вашей сборки для работы в [редакторе Modklin](https://github.com/Cashoffi/Modklin).

## Как сделать снимок

1. Выберите JAR для вашей версии Minecraft и загрузчика. Поместите его в папку `mods` экземпляра. Для Fabric установите подходящую версию Fabric API.
2. Откройте одиночный мир с нужными модами и датапаками. Если хотите сохранить предыдущий снимок, сделайте его копию до выгрузки. Полный экспорт заменит старый снимок.
3. Введите в чате `/modklin dump`. Дождитесь сообщения о завершении, оставаясь в мире.
4. Откройте тот же экземпляр в Modklin. Редактор прочитает снимок из `.modklin/dump/` в игровой папке.

После смены ресурспака выполните `/modklin dump icons`, чтобы обновить иконки по последнему снимку. Если изменились моды или рецепты, сначала сделайте полный экспорт.

## Как выбрать сборку

Ссылки ведут на ветки с исходным кодом. В таблице перечислены существующие реализации. Работа в игре проверена не для всех сочетаний. Поддержка просмотрщиков рецептов зависит от ветки.

| Minecraft Java | Загрузчик | Java |
| --- | --- | --- |
| [1.12.2](https://github.com/Cashoffi/Modklin-dumper/tree/1.12.2) | Forge | 8 |
| [1.16.5](https://github.com/Cashoffi/Modklin-dumper/tree/1.16.5) | Forge, Fabric | 8 |
| [1.18.2](https://github.com/Cashoffi/Modklin-dumper/tree/1.18.2) | Forge, Fabric | 17 |
| [1.19.2](https://github.com/Cashoffi/Modklin-dumper/tree/1.19.2) | Forge, Fabric | 17 |
| [1.20.1](https://github.com/Cashoffi/Modklin-dumper/tree/1.20.1) | Forge, Fabric | 17 |
| [1.21.1](https://github.com/Cashoffi/Modklin-dumper/tree/1.21.1) | NeoForge, Fabric | 21 |

Файлы по-прежнему называются `modklin-bridge-<версия>+mc<версия_игры>-<загрузчик>.jar`. Внутренний ID мода — `modklin_bridge`. Устанавливайте только одну копию на экземпляр.

## Разработка

В основной ветке находится документация. Инструкции по сборке приведены в README соответствующей ветки. Порты на 26.1.2 и 26.4 пока в планах.

Для сообщений команд используйте одинаковые ключи перевода в `en_us` и `ru_ru`. Резервный язык — английский.

**Автор** — Cashoffi · [Исходный код](https://github.com/Cashoffi/Modklin-dumper) · [GNU GPL v3](LICENSE)
