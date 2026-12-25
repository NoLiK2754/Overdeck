# DurakMod — Project Rules

## Project & Stack
- Mod: `durakmod` ("Durak Card Game", `com.durakmod`, MIT; version in `gradle.properties`, currently `1.7.0`)
- Minecraft: `1.21.1` | NeoForge: `21.1.268` | ModDevGradle: `net.neoforged.moddev` `2.0.151`
- Java: `21` (UTF-8, `-Xlint:deprecation`)
- Optional compat: JEI `19.76.1.484` (`compileOnly`)
- Tests: JUnit 5 (`src/test/java/com/durakmod/game/DurakGameEngineTest.java`)

## Verification Commands (Windows PowerShell)
- Game logic / AI changes: `.\gradlew.bat test`
- Compilation check (client + server + compat): `.\gradlew.bat compileJava`
- Full build (only when requested or packaging): `.\gradlew.bat build`
- Do NOT launch `runClient` or `runServer` unless the user explicitly asks.

## Architecture Map
- `com.durakmod.DurakMod` — mod entrypoint; registers all `DeferredRegister` holders and `ModNetworking::registerPayloads`.
- `com.durakmod.game` — pure Java game logic, decoupled from Minecraft classes (`DurakGameEngine.java` ~1668 LOC, `DurakBotAI.java`, `Card`, `Suit`, `Rank`, `GameMode`, `GamePhase`, `ClientGameSnapshot`, `TableWorldRenderState`, `EpoletRank`, `PlayerSessionStats`, `PlayerSeatState`, `SeatPlayerInfo`, `TableSlot`). Keep this package Minecraft-free so JUnit tests run fast without bootstrapping MC.
- `com.durakmod.block` & `com.durakmod.block.entity` — `DurakTableBlock`, `DurakTablePartBlock`, `DurakChairBlock`, `DurakTableBlockEntity` (~535 LOC; bridges server world state & `DurakGameEngine`).
- `com.durakmod.entity` & `com.durakmod.menu` — `SeatEntity`, `DurakTableMenu`.
- `com.durakmod.network` — `ModNetworking` (registrar `"1"`), `DurakActionPayload` (C2S), `DurakStateSyncPayload` / `DurakEmotePayload` / `DurakBluffCaughtPayload` (S2C).
- `com.durakmod.client` — `ClientSetup`, `ClientPacketHandler`, `DurakTableScreen`, `DurakTableView` (~1829 LOC; main UI layout, rendering, input), `DurakTableRenderer` (BER), `CardRenderer`, `DurakTableButton`, `DurakVolumeSlider`, `DurakTableMusic`.
- `com.durakmod.registry` — `ModBlocks`, `ModItems`, `ModBlockEntities`, `ModEntities`, `ModMenus`, `ModSounds`, `ModCreativeTabs`.
- `com.durakmod.compat.jei` — `DurakJeiPlugin`; `com.durakmod.util` — `FestiveSeason`.
- `src/main/templates/META-INF/neoforge.mods.toml` — mod metadata template expanded by `generateModMetadata` from `gradle.properties`.

## Token-Saving & Editing Rules
- `DurakTableView.java` (~1829 LOC) and `DurakGameEngine.java` (~1668 LOC) are large: search for target methods/symbols first and read only the needed line ranges instead of reading the entire file.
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
- Windows note: if `git` is not yet in `PATH`, use `C:\Program Files\Git\cmd\git.exe`.

