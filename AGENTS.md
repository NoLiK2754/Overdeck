# DurakMod — Project Rules

## Project & Stack
- Mod: `durakmod` ("Durak Card Game", `com.durakmod`, MIT; version in `gradle.properties`, currently `1.12.1`)
- Minecraft: `1.21.1` | NeoForge: `21.1.268` | ModDevGradle: `net.neoforged.moddev` `2.0.151`
- Java: `21` (UTF-8, `-Xlint:deprecation`)
- Optional compat: JEI `19.76.1.484` (`compileOnly`), WATERMeDIA `3.0.4` (`compileOnly` from Modrinth Maven for optional synced YouTube music)
- Tests: JUnit 5 (`src/test/java/com/durakmod/game/DurakGameEngineTest.java`)

## Verification Commands (Windows PowerShell)
- Game logic / AI changes: `.\gradlew.bat test`
- Compilation check (client + server + compat): `.\gradlew.bat compileJava`
- Full build (only when requested or packaging): `.\gradlew.bat build`
- Do NOT launch `runClient` or `runServer` unless the user explicitly asks.

## Architecture Map
- `com.durakmod.DurakMod` — mod entrypoint; registers all `DeferredRegister` holders and `ModNetworking::registerPayloads`.
- `com.durakmod.game` — pure Java game logic, strictly Minecraft-free (fast JUnit tests without bootstrapping MC):
  - `DurakGameEngine` — authoritative match coordinator & public API.
  - `DurakBotRegistry` — bot UUIDs, names, effective seat building, bot move scheduling.
  - `DurakBotAI` — AI move selection (attack, defend, transfer, draw, bluff inspect).
  - `DurakMoveValidator` — pure rule checks (attack/transfer legality, first turn, epaulets).
  - `DurakBluffManager` — bluff eligibility, main-attacker inspection, caught-event queue.
  - `DurakDrawManager` — manual post-bout draw queue (classic order, defender last).
  - `DurakPauseController` — mid-match departure pause, return, majority bot-substitution voting.
  - `DurakSessionState` — cross-round stats, round counter, last loser, epaulet award state.
  - `DurakSeatingManager` — seated humans, bot count clamping, host selection.
  - `DurakBoutResolver` — bout auto-finish checks, card resolution, status line formatting.
  - `DurakSnapshotBuilder` — anti-cheat per-viewer snapshot builder (zero move hints).
  - `YoutubeUrlValidator` — pure Java YouTube URL / video ID validator and canonicalizer.
  - Domain types: `Card`, `Suit`, `Rank`, `GameMode`, `GamePhase`, `ClientGameSnapshot`, `TableWorldRenderState`, `EpoletRank`, `PlayerSessionStats`, `PlayerSeatState`, `SeatPlayerInfo`, `TableSlot`.
- `com.durakmod.block` & `com.durakmod.block.entity` — `DurakTableBlock`, `DurakTablePartBlock`, `DurakChairBlock`, `DurakTableBlockEntity` (~580 LOC; bridges server world state & `DurakGameEngine`).
- `com.durakmod.entity` & `com.durakmod.menu` — `SeatEntity`, `DurakTableMenu`.
- `com.durakmod.network` — `ModNetworking` (registrar `"1"`), `DurakActionPayload` / `DurakSetMusicPayload` / `DurakMusicControlPayload` (C2S), `DurakStateSyncPayload` / `DurakEmotePayload` / `DurakBluffCaughtPayload` / `DurakMusicSyncPayload` (S2C).
- `com.durakmod.client` — strictly client-only (`Dist.CLIENT`):
  - `DurakTableScreen` — container screen wrapper and packet dispatcher.
  - `DurakTableView` — GUI coordinator, widget lifecycle, mouse input dispatch.
  - `TableLayout` — palette constants, hit-box records, 1:1 round table & seat/slot/hand geometry.
  - `TableAnimationController` — card flight animations, snapshot-diff SFX, bluff-caught flash.
  - `TableEmoteController` — 4x4 emote picker popup and floating sticker animations.
  - `TableBackdropRenderer` — festive snowfall, round felt tabletop, top-center header & turn bar.
  - `TableHudRenderer` — lobby panel, opponent badges, session plaque, role banner, overlays, tooltips.
  - `TableCardsRenderer` — deck/trump/discard piles, playfield slots, arched player hand.
  - Supporting client classes: `ClientSetup`, `ClientPacketHandler`, `DurakTableRenderer` (BER), `CardRenderer`, `DurakTableButton`, `DurakVolumeSlider`, `DurakTableMusic`, `LocalOggMusicPlayer`, `YoutubeMusicPlayer`.
- `com.durakmod.registry` — `ModBlocks`, `ModItems`, `ModBlockEntities`, `ModEntities`, `ModMenus`, `ModSounds`, `ModCreativeTabs`.
- `com.durakmod.compat.jei` — `DurakJeiPlugin`; `com.durakmod.compat.watermedia` — `WaterMediaBridge` (isolated optional WATERMeDIA 3.x player bridge); `com.durakmod.util` — `FestiveSeason`.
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
