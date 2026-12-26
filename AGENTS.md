# DurakMod — Project Rules

## Project & Stack
- Mod: `durakmod` ("Durak Card Game", `com.durakmod`, MIT; version in `gradle.properties`, currently `1.12.3`)
- Minecraft: `1.21.1` | NeoForge: `21.1.268` | ModDevGradle: `net.neoforged.moddev` `2.0.151`
- Java: `21` (UTF-8, `-Xlint:deprecation`)
- Optional compat: JEI `19.76.1.484` (`compileOnly`), WATERMeDIA `3.0.4` (`compileOnly` from Modrinth Maven for optional synced YouTube music)
- Tests: JUnit 5 (`src/test/java/com/durakmod/games/durak/engine/DurakGameEngineTest.java`, `src/test/java/com/durakmod/core/CoreModulesTest.java`)

## Verification Commands (Windows PowerShell)
- Game logic / AI changes: `.\gradlew.bat test`
- Compilation check (client + server + compat): `.\gradlew.bat compileJava`
- Full build (only when requested or packaging): `.\gradlew.bat build`
- Do NOT launch `runClient` or `runServer` unless the user explicitly asks.

## Architecture Map (see `ARCHITECTURE.md` & `.agent/rules/architecture.md`)
- **Mandatory rule:** Read `ARCHITECTURE.md` before adding features/games or changing package layout. Never violate `core -> games`, `common/server -> client`, or `pure engine -> net.minecraft.*` boundaries. Never duplicate shared table/lobby/music/emote/card/network/UI infrastructure inside game modules. Verify edits with `.\gradlew.bat compileJava --console=plain -q` per step and `.\gradlew.bat build` at completion (never run `gradlew clean`).
- `com.durakmod.DurakMod` — mod entrypoint; calls `DurakGameModule.register()`, registers `core.registry.*`, attaches `CoreNetworking::registerPayloads`.
- `com.durakmod.core` — game-agnostic reusable core (neutral names, zero `games.*` imports):
  - Pure Java (zero MC imports): `card` (`Suit`, `Rank`, `Card`, `Deck`), `lobby` (`SeatPlayerInfo`, `BotIdentityRegistry`), `game` (`TableGameEngine`, `TableGameSnapshot`, `TableGameAction`, `TableGameEvent`, `TableWorldState`), `media` (`YoutubeUrlValidator`), `util` (`FestiveSeason`).
  - `table` — `TableGameDefinition`, `TableGameRegistry`, `TableMusicState`, `block` (`TableBlock`, `TablePartBlock`, `ChairBlock`), `blockentity` (`TableBlockEntity`), `entity` (`SeatEntity`), `menu` (`TableMenu`).
  - `network` — `CoreNetworking` (registrar `"1"`), `ClientPacketRouter`, `payload` (`TableActionPayload`, `TableStateSyncPayload`, `TableEventPayload`, `TableRequestSyncPayload`, `TableSendEmotePayload`, `TableEmotePayload`, `TableSetMusicPayload`, `TableMusicControlPayload`, `TableMusicSyncPayload`).
  - `registry` — `ModBlocks`, `ModItems`, `ModBlockEntities`, `ModEntities`, `ModMenus`, `ModSounds`, `ModCreativeTabs`.
  - `client` (`Dist.CLIENT`) — `CoreClientSetup`, `ClientPacketHandler`, `ClientGameRegistry`, `TableGameView`, `TableGameWorldRenderer`, `TableScreen`, `TableBlockEntityRenderer`, `render` (`TableGeometry`, `TableBackdropRenderer`, `CardRenderer`), `ui` (`TableButton`, `TableVolumeSlider`, `TableEmoteController`, `TableMusicOverlay`), `audio` (`TableMusicManager`, `LocalOggMusicPlayer`, `YoutubeMusicPlayer`).
- `com.durakmod.games.durak` — isolated Durak game module (`Durak*` class prefix):
  - `DurakGameModule` — registers `durakmod:durak` in `TableGameRegistry`.
  - `engine` (pure Java, zero MC imports) — `DurakGameEngine`, `DurakBotAI`, `DurakBotRegistry`, `DurakMoveValidator`, `DurakBluffManager`, `DurakDrawManager`, `DurakPauseController`, `DurakSessionState`, `DurakSeatingManager`, `DurakBoutResolver`, `DurakSnapshotBuilder`, `DurakAction`, `DurakBluffCaughtEvent`, `DurakClientSnapshot`, `DurakWorldRenderState`, `DurakEpoletRank`, `DurakGameMode`, `DurakGamePhase`, `DurakPlayerSeatState`, `DurakPlayerSessionStats`, `DurakTableSlot`.
  - `common` — `DurakGameDefinition`, `DurakCodecs` (StreamCodec, NBT with legacy root fallback, 3D world view tag).
  - `client` (`Dist.CLIENT`) — `DurakClientModule`, `DurakTableView`, `DurakTableLayout`, `DurakHudRenderer`, `DurakCardsRenderer`, `DurakAnimationController`, `DurakWorldRenderer`, `DurakIcons`.
- `com.durakmod.compat` — `jei.TableJeiPlugin` (covers `TableScreen` for all games), `watermedia.WaterMediaBridge`.
- `src/main/templates/META-INF/neoforge.mods.toml` — mod metadata template expanded by `generateModMetadata` from `gradle.properties`.

## Token-Saving & Editing Rules
- All game and client modules are decomposed into focused files under 800 lines — read and edit the specific subsystem file directly instead of scanning unrelated classes.
- When adding or changing game rules or AI, update or add unit tests in `DurakGameEngineTest.java` and run `.\gradlew.bat test`.
- Keep `src/main/resources/assets/durakmod/lang/en_us.json` and `ru_ru.json` in sync for any new or changed translation keys.
- Asset generators live in `tools/TextureGenerator.java` (pixel-art PNGs into `src/main/resources/assets/durakmod/textures`) and `tools/SoundEffectsGenerator.java` (synthesizes WAVs; mod uses `.ogg` under `src/main/resources/assets/durakmod/sounds/sfx/`).

## NeoForge 1.21.1 Docs (Context7)
- Do not guess NeoForge 1.21.1 APIs. Query Context7 (`context7_context7` -> `query-docs`) directly with pre-resolved IDs:
  - `/neoforged/documentation` (official guides)
  - `/websites/neoforged_net` (NeoForge docs site)
  - `/websites/nekoyue_github_io_forgejavadocs-ng_javadoc_1_21_x-neoforge` (1.21.x Javadocs)

## Git & GitHub Workflow
- Repository: `https://github.com/NoLiK2754/DurakMod` (public, default branch `main`, remote `origin`).
- GitHub CLI: invoke via `& "C:\Users\V\.gemini\config\plugins\github\skills\github\scripts\gh.cmd"` (connected account `NoLiK2754`). Never run `gh auth setup-git` and never chain `gh` and `git` in one command.
- Repo management: ongoing Git/GitHub maintenance is delegated to the agent — after verified changes (`test` / `compileJava`), commit with a clear message and push to `origin main`.
- Release & changelog policy: maintain `CHANGELOG.md` for every release version — whenever bumping `mod_version` in `gradle.properties`, add a new version section at the top of `CHANGELOG.md`, keep `README.md` version in sync, preserve previous `.jar` artifacts in `build/libs/` (never run `gradlew clean`), and use the `CHANGELOG.md` entry as the release notes when publishing a GitHub Release.
- Windows note: if `git` is not yet in `PATH`, use `C:\Program Files\Git\cmd\git.exe`.
