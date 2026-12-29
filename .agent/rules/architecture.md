# Architecture Rules (Mandatory)

1. Перед добавлением новой фичи, игры или правкой структуры пакетов ОБЯЗАТЕЛЬНО прочитай `ARCHITECTURE.md` в корне проекта.
2. Перед написанием кода всегда сначала выводи список создаваемых/изменяемых файлов и явно проверяй, что ни один из них не нарушает границы слоев (`core` / `common` / `client` / `engine`).
3. **Запрет `core -> games`:** пакет `com.overdeck.core.*` никогда не импортирует `com.overdeck.games.*`. Связь только через `TableGameRegistry` и `ClientGameRegistry`.
4. **Запрет `common/server -> client`:** `core.table`, `core.network`, `core.registry`, `games.*.common` и `OverdeckMod` не импортируют `*.client.*`, `compat.jei` или `compat.watermedia`.
5. **Чистая Java:** `core.card`, `core.lobby`, `core.game`, `core.media`, `core.util` и `games.*.engine` НЕ импортируют `net.minecraft.*`, `net.neoforged.*` или `com.mojang.*`.
6. **Изоляция игр:** модули `games.<A>` и `games.<B>` не импортируют друг друга напрямую.
7. **Запрет дублирования:** не копируй стол, стулья, посадку, ботов-идентификаторы (`BotIdentityRegistry`), музыку, эмоции, базовые карты/колоду (`core.card`), общую сеть (`CoreNetworking`) или базовые виджеты (`TableButton`, `TableVolumeSlider`, `TableEmoteController`, `TableMusicOverlay`) внутрь модулей игр.
8. **Нейминг и ID:** в `core.*` — нейтральные имена без префикса `Durak`; в `games.<game>.*` — с префиксом игры; `com.overdeck`, `MOD_ID`, registry ID и пути ассетов не переименовывать.
9. **Локализация:** любые новые/измененные ключи синхронно добавляй в `en_us.json` и `ru_ru.json`.
10. **Верификация:** на промежуточных шагах прогоняй `.\gradlew.bat compileJava --console=plain -q`, перед завершением задачи — `.\gradlew.bat build` (никогда не запускай `gradlew clean`).
