# Architecture — Overdeck (`com.overdeck`)

Модульная архитектура для NeoForge 1.21.1 / Java 21, разделяющая переиспользуемое ядро стола (`core`), изолированные модули игр (`games.<name>`), опциональные интеграции (`compat`) и клиентский аудио-аддон (`addons/overdeck-lavaplayer`).

---

## 1. Карта пакетов

```text
com.overdeck
├── OverdeckMod.java                        # Entrypoint: регистрирует игры (DurakGameModule, QueenOfSpadesGameModule, DevyatkaGameModule, ChestGameModule, KozelGameModule, PokerGameModule) и core-реестры
├── core/                                # Переиспользуемое ядро (НЕ знает о games.*)
│   ├── card/                            # Чистая Java: Suit, Rank, Card, Deck, HandShuffler, HandOrderState
│   ├── betting/                         # Чистая Java: ChipDenomination, TableBettingConfig, BettingRuleProfile, TableMatchOutcome, TableBettingSettlement, TableBettingSnapshot, TableBettingSession
│   ├── team/                            # Чистая Java: TeamColorPalette, TeamRuleProfile, TeamDefinition, TableTeamSnapshot, TableTeamSession
│   ├── lobby/                           # Чистая Java: SeatPlayerInfo, SeatRing, SmartSeatPlanner, BotIdentityRegistry, TableHandHoverTracker, TableSeatRegistry
│   ├── game/                            # Чистая Java: контракты TableGameEngine, Snapshot, Action, Event, WorldState, TableAutoContinueController, TablePauseVotes
│   ├── media/                           # Чистая Java: YoutubeUrlValidator, DirectStreamResolver, AudioErrorClassifier, RadioSlotTracker, RadioAudioBackend
│   ├── util/                            # Чистая Java: ApproximateCardCount, FestiveSeason, RimNameplateFormat, TableSeatLayout, TableTransformMath
│   ├── catalog/                         # Common MC: CardGameDescriptor, GameCatalogRegistry (витрина игр и правила в лобби)
│   ├── radio/                           # Common MC: ActiveRadioManager, RadioBackendSavedData, RadioSource, RadioState, RadioBlock, RadioBlockEntity
│   ├── table/                           # Common MC: TableGameDefinition, TableGameRegistry, TableMusicState
│   │   ├── block/                       # TableBlock, TablePartBlock, ChairBlock, ChairBlockItem, TableChairSlots
│   │   ├── blockentity/                 # TableBlockEntity (хостит любой TableGameEngine + музыку + эмоции)
│   │   ├── entity/                      # SeatEntity (сиденье стула)
│   │   └── menu/                        # TableMenu (tablePos + gameId + TableGameSnapshot)
│   ├── network/                         # Common MC: CoreNetworking, ClientPacketRouter, TableCodecUtils (БЕЗ client.*)
│   │   └── payload/                     # Общие пакеты C2S/S2C (table: action, state, event, sync, reopen, select_game, emote, music, take_bot_seat, return_to_seat, hand_hover, hand_shuffle, deck_shuffle, betting_action, betting_sync, team_action, team_sync; radio: control, sync, open, music, limit, backend)
│   ├── registry/                        # Common MC: DeferredRegister-холдеры (ModBlocks, ModItems, ModBlockEntities, ModEntities, ModMenus, ModSounds, ModCreativeTabs)
│   └── client/                          # Dist.CLIENT: TableScreen, TableBlockEntityRenderer, ClientGameRegistry,
│                                        #   TableGameView, TableGameWorldRenderer, ClientPacketHandler, CoreClientSetup, ModKeyMappings, OverdeckClientConfig
│       ├── camera/                      # TableCameraEntity, TableCameraManager, TableCameraRaycaster, TableRadioInteraction, TableChipsInteraction (гибридная камера и 3D-рейкаст)
│       ├── render/                      # TableGeometry, CardRenderer, CardRenderTypes, DeckStyle, DeckStyleRegistry, HandFanLayout, HandSortButton3D, LocalHand3DController, TableDealAnimator, TableParticipantRenderer, TablePropsRenderer, TableRadioRenderer, TableChipsRenderer, TableVisualSyncState, SnowGlobeRenderer, TableClientTransform
│       ├── ui/                          # TableButton, TableIconButton, TableTopDock, TableVolumeSlider, TableEmoteController, TableMusicOverlay, RadioDeckChrome, TableDeckStyleOverlay, TableBettingOverlay, TableTeamModal, TableCardPreviewOverlay, LobbyGameShowcasePanel, GameInfoModal, RadioMusicScreen, BotNameLocalizer
│       ├── audio/                       # TableMusicManager, LocalOggMusicPlayer, YoutubeMusicPlayer, RadioStreamChannel, RadioBackendState, AutoFallbackChannel
│       └── radio/                       # StandaloneRadioManager, StandaloneRadioScreen
├── games/                               # Изолированные модули конкретных игр (знают только core.*)
│   ├── durak/
│   │   ├── DurakGameModule.java         # Common-регистрация игры (overdeck:durak) в TableGameRegistry
│   │   ├── engine/                      # Чистая Java: DurakGameEngine, DurakSeatAngleLayout и 10+ подсистем правил/ИИ
│   │   ├── common/                      # Common MC: DurakGameDefinition, DurakCodecs (NBT, WorldTag, StreamCodec)
│   │   └── client/                      # Dist.CLIENT: DurakClientModule, DurakTableView, DurakWorldRenderer,
│   │                                    #   DurakTable3DInteraction, DurakCardFlightAnimator, DurakTableLayout,
│   │                                    #   DurakHudRenderer, DurakAnimationController, DurakIcons, DurakMagnifierRenderer
│   ├── queenofspades/                   # «Пиковая дама» (Old Maid, 24/36/52, По цвету / Любая масть, Классика / Реверс)
│   │   ├── QueenOfSpadesGameModule.java # Common-регистрация игры (overdeck:queen_of_spades)
│   │   ├── engine/                      # Чистая Java: QosGameEngine, QosPairFinder, enums, snapshot/action/event/world state
│   │   ├── common/                      # Common MC: QosGameDefinition, QosCodecs
│   │   └── client/                      # Dist.CLIENT: QosClientModule, QosTableView, QosWorldRenderer, QosTable3DInteraction
│   ├── devyatka/                        # «Девятка» (Nines / Fantan, 36/52, старт с 9♦, 1-й победитель / до последнего, Свободный пас)
│   │   ├── DevyatkaGameModule.java      # Common-регистрация игры (overdeck:devyatka)
│   │   ├── engine/                      # Чистая Java: DevyatkaGameEngine, DevyatkaBoardState, DevyatkaSuitTrack, DevyatkaBotAI, enums, snapshot/action/event/world state
│   │   ├── common/                      # Common MC: DevyatkaGameDefinition, DevyatkaCodecs
│   │   └── client/                      # Dist.CLIENT: DevyatkaClientModule, DevyatkaTableView, DevyatkaWorldRenderer, DevyatkaTable3DInteraction
│   ├── chest/                           # «Сундучок» (Sunduchok / Go Fish, 36/52, Классика / Простой, Удачный добор, скрытые сундучки соперников, история вопросов)
│   │   ├── ChestGameModule.java         # Common-регистрация игры (overdeck:chest)
│   │   ├── engine/                      # Чистая Java: ChestGameEngine, ChestBotMemory, ChestBotAI, ChestQueryState, ChestQuestionRecord, enums, snapshot/action/event/world state
│   │   ├── common/                      # Common MC: ChestGameDefinition, ChestCodecs
│   │   └── client/                      # Dist.CLIENT: ChestClientModule, ChestTableView, ChestWorldRenderer, ChestTable3DInteraction
│   ├── kozel/                           # «Козёл» (24 карты без 7/8/9, 2×2 напротив, постоянные трефы + Д + В с главной 6♣, 60:60 «яйца», тихая автопересдача, лимит 12/8)
│   │   ├── KozelGameModule.java         # Common-регистрация игры (overdeck:kozel)
│   │   ├── engine/                      # Чистая Java: KozelGameEngine, KozelRules, KozelBotAI, KozelRoundRecord, enums, snapshot/action/event/world state
│   │   ├── common/                      # Common MC: KozelGameDefinition, KozelCodecs
│   │   └── client/                      # Dist.CLIENT: KozelClientModule, KozelTableView, KozelNotepadModal, KozelLastTrickModal, KozelWorldRenderer, KozelTable3DInteraction
│   └── poker/                           # «Техасский Холдем» (No-Limit Texas Hold'em, 2–6 игроков, Кеш-игра / Турнир, сайд-поты, All-in runout, Live Hand Helper, шпаргалка комбинаций)
│       ├── PokerGameModule.java         # Common-регистрация игры (overdeck:poker)
│       ├── engine/                      # Чистая Java: PokerGameEngine, PokerHandEvaluator, PokerPotManager, PokerBotAI, PokerBotPersonality, enums, snapshot/action/event/world state
│       ├── common/                      # Common MC: PokerGameDefinition, PokerCodecs
│       └── client/                      # Dist.CLIENT: PokerClientModule, PokerTableView, PokerCheatSheetModal, PokerWorldRenderer, PokerTable3DInteraction
└── compat/                              # Опциональные интеграции (compileOnly)
    ├── jei/                             # TableJeiPlugin (защищает TableScreen для всех игр)
    └── watermedia/                      # WaterMediaBridge, OverdeckAudioPlatform (единственный пакет с org.watermedia.*)

addons/overdeck-lavaplayer/              # Опциональный клиентский аддон-мод (`overdeck_lavaplayer`, Dist.CLIENT)
└── com.overdeck.lavaplayer/             # OverdeckLavaPlayerMod, LavaPlayerEngine, LavaPlayerChannel, OpenAlStreamSink (Jar-in-Jar LavaPlayer + youtube-source + 64-bit natives)
```

---

## 2. Жесткие границы (Запреты)

| Откуда | Куда | Статус |
|---|---|---|
| `core.*` | `games.*` | **ЗАПРЕЩЕНО** (инверсия зависимостей через реестры) |
| `core.catalog`, `core.table`, `core.radio`, `core.network`, `core.registry`, `games.*.common`, `OverdeckMod` | `*.client.*`, `compat.jei`, `compat.watermedia` | **ЗАПРЕЩЕНО** (риск краша на выделенном сервере) |
| `core.card`, `core.betting`, `core.team`, `core.lobby`, `core.game`, `core.media`, `core.util`, `games.*.engine` | `net.minecraft.*`, `net.neoforged.*`, `com.mojang.*` | **ЗАПРЕЩЕНО** (чистая Java для быстрых JUnit-тестов) |
| `games.<A>.*` | `games.<B>.*` | **ЗАПРЕЩЕНО** (игры не зависят друг от друга) |
| `com.overdeck.*` | `com.overdeck.lavaplayer.*` | **ЗАПРЕЩЕНО** (опциональный аддон подключается через `RadioBackendState.registerLavaPlayerFactory`) |

**Нейминг и совместимость:**
- Классы в `core.*` — нейтральные имена без префикса `Durak` (`TableBlock`, `ChairBlock`, `TableScreen`, `TableButton`).
- Классы в `games.<game>.*` — с префиксом игры (`DurakGameEngine`, `DurakAction`, `DurakCodecs`, `DurakTableView`).
- Корневой пакет `com.overdeck`, `MOD_ID = "overdeck"`, все registry ID (`card_table`, `card_table_part`, `card_chair`, `radio`, `seat`, `overdeck_tab`, звуки) и пути ассетов/локализации **не меняются**.
- **Не дублировать** общую инфраструктуру (стол, стулья, посадку, ботов-идентификаторы, музыку, эмоции, базовые карты/колоду, общие пакеты сети, базовые кнопки/слайдер) внутри пакетов конкретных игр.

---

## 3. Чек-лист «Как добавить новую игру / фичу»

1. **Pure Java движок** (`com.overdeck.games.<name>.engine`, 0 импортов Minecraft):
   - Реализуйте `TableGameEngine` (правила, боты, `handleAction`, `drainPendingEvents`, `consumePersistenceDirty`, `buildSnapshotFor`).
   - Реализуйте контракты: `<Name>ClientSnapshot` (`TableGameSnapshot`), `<Name>Action` (`TableGameAction`), `<Name>Event` (`TableGameEvent`, если нужны разовые FX-события), `<Name>WorldRenderState` (`TableWorldState`).
   - Переиспользуйте `core.card.{Suit, Rank, Card, Deck, HandOrderState, HandShuffler}`, `core.lobby.{SeatPlayerInfo, SeatRing, BotIdentityRegistry}`, `core.game.{TableAutoContinueController, TablePauseVotes}` и `core.util.TableTransformMath`.
   - Для `voteReplaceBot` используйте строгое большинство `TablePauseVotes.requiredMajorityVotes(...)`; высокочастотные визуальные обновления (курсор/лупа) отправляйте через `drainPendingVisualEvents()`, а не через полную пересинхронизацию чанка.
2. **Common MC-адаптер** (`com.overdeck.games.<name>.common`):
   - Создайте `<Name>Codecs` (бинарный encode/decode для action/snapshot/event, `writeWorldState`/`readWorldState`, переиспользуя `TableCodecUtils`).
   - Реализуйте `TableGameDefinition` в `<Name>GameDefinition`. В `writeWorldState(...)` индексы слотов стульев **обязательно** вычисляйте через `TableChairSlots.getSlotsForFacing(tableFacing)` (а не через NORTH-слоты по умолчанию), чтобы повёрнутые столы рендерились корректно.
   - Создайте `com.overdeck.games.<name>.<Name>GameModule` с `GAME_ID` и методом `register()`, который регистрирует и `TableGameRegistry.register(new <Name>GameDefinition())`, и `GameCatalogRegistry.register(new CardGameDescriptor(...))` (для витрины игр и правил в лобби).
3. **Регистрация common**:
   - Вызовите `<Name>GameModule.register();` в конструкторе `OverdeckMod` **до** регистрации блоков/сетевых обработчиков.
4. **Клиентский модуль** (`com.overdeck.games.<name>.client`, `Dist.CLIENT`):
   - Реализуйте `TableGameView<<Name>ClientSnapshot>` (игровые кнопки, HUD, клики; музыка, эмоции, громкость, фон стола, док и снег уже встроены в `TableScreen`).
   - Реализуйте `TableGameWorldRenderer<<Name>WorldRenderState>` (переиспользуйте `TableBlockEntityRenderer.FlatCardBatch` / `renderFlatQuad` / `renderCardStack`, `TableParticipantRenderer.renderBillboardNametagsBatch`, `TableClientTransform` и `TableVisualSyncState`; **не** вызывайте глобальный `bufferSource.endBatch()`) и при необходимости 3D-взаимодействие (`<Name>Table3DInteraction` + `LocalHand3DController` + `TableCameraRaycaster`).
   - Зарегистрируйте их через `event.enqueueWork(() -> ClientGameRegistry.register(GAME_ID, <Name>TableView::new, new <Name>WorldRenderer()))` в `@EventBusSubscriber(modid = OverdeckMod.MOD_ID, value = Dist.CLIENT)` на `FMLClientSetupEvent`, и очищайте статические клиентские кэши при закрытии экрана/выходе из мира.
   - Новые стили колод упаковывайте в 8×7 атласы через `tools/CardAtlasPacker.java` (`textures/gui/atlases/`), не добавляя отдельные PNG на каждую карту.
5. **Локализация и тесты**:
   - Синхронно добавьте ключи в `src/main/resources/assets/overdeck/lang/en_us.json` и `ru_ru.json`.
   - Добавьте чистые JUnit 5 тесты в `src/test/java/com/overdeck/games/<name>/engine/`.
6. **Проверка**:
   - `.\gradlew.bat compileJava --console=plain -q` для быстрой проверки компиляции, `.\gradlew.bat test --console=plain` после каждого этапа, и `.\gradlew.bat build --console=plain` один раз в финале (без `gradlew clean`).

---

## 4. Эталонные файлы (Reference Implementation)

- [DurakGameEngine.java](src/main/java/com/overdeck/games/durak/engine/DurakGameEngine.java) — образец крупного чистого Java-координатора `TableGameEngine` с делегированием подсистем и нулевыми импортами Minecraft.
- [DurakGameDefinition.java](src/main/java/com/overdeck/games/durak/common/DurakGameDefinition.java) — эталонный тонкий адаптер `TableGameDefinition`, связывающий движок с NBT, 3D world state и сетевыми кодеками.
- [DurakTableView.java](src/main/java/com/overdeck/games/durak/client/DurakTableView.java) — эталонная реализация `TableGameView`: только игровая логика интерфейса, без дублирования музыки, эмоций, громкости и фона стола.
- [ChestGameModule.java](src/main/java/com/overdeck/games/chest/ChestGameModule.java) и [DevyatkaWorldRenderer.java](src/main/java/com/overdeck/games/devyatka/client/DevyatkaWorldRenderer.java) — компактные примеры регистрации игры в `TableGameRegistry` + `GameCatalogRegistry` и современного 3D-рендера стола.
