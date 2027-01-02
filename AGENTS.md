# Overdeck — Project Rules

## Project & Stack
- **Mod:** `overdeck` ("Overdeck", `com.overdeck`, MIT; version in `gradle.properties`)
- **Minecraft:** 1.21.1 | **NeoForge:** 21.1.268 | **ModDevGradle:** `net.neoforged.moddev` 2.0.151
- **Java:** 21 (UTF-8, `-Xlint:deprecation`)
- **Optional compat:** JEI 19.76.1.484 (`compileOnly`), WATERMeDIA 3.0.4 (`compileOnly` from Modrinth Maven for optional synced YouTube music), client addon `addons/overdeck-lavaplayer` (`Dist.CLIENT`, Jar-in-Jar LavaPlayer + youtube-source)
- **Tests:** JUnit 5 (`src/test/java/com/overdeck/core/CoreModulesTest.java` and per-game tests under `src/test/java/com/overdeck/games/<game>/engine/`)

## Verification Commands (Windows PowerShell)
- **Per-stage verification (after every stage):** `.\gradlew.bat test --console=plain` (do NOT run `build` after intermediate stages; use `.\gradlew.bat compileJava --console=plain -q` for fast compile-only checks).
- **Full build (only once at the very end of the task / packaging):** `.\gradlew.bat build --console=plain`
- **Strict bans:** NEVER run `gradlew clean` (preserves release `.jar` artifacts in `build/libs/`). Do NOT launch `runClient` or `runServer` unless explicitly requested.

## Architecture & Boundaries (single source of truth: `ARCHITECTURE.md`)
- **Workflow:** Read `ARCHITECTURE.md` before adding features/games or changing package layout; skip reading it in full for targeted bugfixes when the prompt already specifies entry-point classes. For unplanned structural changes or new games, list files to create/edit first (skip if the user already provided an explicit spec/plan).
- **Hard boundaries (never violate):**
  - `core.*` MUST NOT import anything from `games.*`.
  - `common` / server logic MUST NOT import `client.*` or rendering classes.
  - Pure Java packages (`core/card`, `core/betting`, `core/team`, `core/lobby`, `core/game`, `core/media`, `core/util`, `games/<game>/engine`) MUST NOT import `net.minecraft.*` or `net.neoforged.*`.
  - Never duplicate shared table, chair, lobby, betting, team, pause-voting (`TablePauseVotes`), binary codec (`TableCodecUtils`), music, emote, card, network, or base UI infrastructure inside game modules.
- **Package map (full class list lives in `ARCHITECTURE.md`):**
  - `com.overdeck.OverdeckMod` — entrypoint: registers core registries, networking, and game modules.
  - `com.overdeck.core` — game-agnostic reusable engine (`card`, `betting`, `team`, `lobby`, `game`, `media`, `util` in pure Java; `catalog`, `radio`, `table`, `network`, `registry` in common MC; `client` under `Dist.CLIENT`).
  - `com.overdeck.games.<game>` — isolated game modules knowing only `core.*` (`*GameModule`, `engine` in pure Java, `common` for definition/codecs, `client` under `Dist.CLIENT`). Use `games.durak` as the reference implementation when adding new games.
  - `com.overdeck.compat` — isolated optional integrations (`jei`, `watermedia`).
  - `src/main/templates/META-INF/neoforge.mods.toml` — metadata template expanded from `gradle.properties`.

## Token-Saving & Editing Rules
- All game and client modules are decomposed into focused files under 800 lines — read and edit only the specific subsystem file instead of scanning unrelated classes.
- For mechanical renames or bulk replacements across 5+ files, use a temporary UTF-8 script in the terminal and delete it afterward instead of editing files one by one.
- When adding a new game or modifying game rules/AI, add or update unit tests in `games/<game>/engine/*Test.java` (or `CoreModulesTest.java` for core changes).
- Keep `src/main/resources/assets/overdeck/lang/en_us.json` and `ru_ru.json` in sync for any new or changed translation keys. NEVER use transliterations in `en_us.json` — always use the closest natural English equivalent (e.g., `Fool`, `Nines`, `Goat`, `Epaulets` instead of `Durak`, `Devyatka`, `Kozel`, `Epolets`).
- Update `ARCHITECTURE.md` ONLY when adding/removing/renaming classes, packages, network payloads, or game modules — do NOT modify it on minor UI or logic bugfixes. Keep `AGENTS.md` concise (no class lists).
- Asset generators: `tools/TextureGenerator.java` (pixel-art PNGs into `assets/overdeck/textures`), `tools/CardAtlasPacker.java` (packs 8×7 deck card atlases into `assets/overdeck/textures/gui/atlases/` — never commit 54+ loose per-card PNGs per style), and `tools/SoundEffectsGenerator.java` (WAVs; mod uses `.ogg` under `assets/overdeck/sounds/sfx/`).

## Performance, Networking & Safety Guardrails
- **Server ticks & chunk safety:** Always check `level.isLoaded(pos)` before reading neighbor `BlockState`/`BlockEntity` (e.g. chairs around a table) so ticks never force-load chunks. Short-circuit idle server ticks (`isIdleEmpty()`), and call `BlockEntity.setChanged()` ONLY when persisted data changes (never on runtime-only match/cursor/countdown ticks).
- **Network efficiency & validation:** Send high-frequency visual updates (cursor/magnifier moves) via lightweight `TableGameEvent` (`drainPendingVisualEvents`) and viewer-only countdowns via `broadcastViewerSnapshotsOnly()` — never `sendBlockUpdated()` / chunk NBT broadcasts. Enforce symmetric size caps on BOTH encode and decode, rate-limit spammy C2S packets, and require OP level 2 or singleplayer host for global server toggles (e.g. radio backend).
- **Shared game rules & codecs:** Use `TablePauseVotes.requiredMajorityVotes(...)` (`> 50%`) for `voteReplaceBot` across all games, and `TableCodecUtils` for optional UUID/Card/Rank serialization.
- **Client rendering & GPU batching:** NEVER call global `bufferSource.endBatch()` inside `BlockEntityRenderer` or `*WorldRenderer` — use `FlatCardBatch`, `renderCardStack`, and `renderBillboardNametagsBatch`. Keep frustum culling enabled (`shouldRenderOffScreen() == false`) and view distance/LOD intact; never scan large `BlockPos` volumes per frame. Avoid `synchronized` locks and per-frame allocations on hot render/tick paths (use `Card.fromId`/`Card.of` flyweights, reuse scratch matrices).
- **Client lifecycle & caches:** Wrap client registrations in `FMLClientSetupEvent` inside `event.enqueueWork(...)`. Cap and clear all static/per-table client caches (animators, hover/3D interaction, visual sync) on screen close, table unload, and `ClientPlayerNetworkEvent.LoggingOut`.
- **Audio & threading:** Stream built-in `.ogg` music via Minecraft OpenAL (`AbstractTickableSoundInstance` / `"stream": true`) instead of decoding full PCM tracks into heap. Keep external radio streams lazy/unloaded out of range, respect `OverdeckClientConfig.ALLOW_LOCAL_NETWORK_RADIO_STREAMS` for private/loopback URLs, and guarantee OpenAL/thread/child-process (`yt-dlp`) cleanup on every stop/error/logout path.

## NeoForge 1.21.1 APIs & Docs (Context7)
- Strictly use NeoForge 1.21.1 APIs (`CustomPacketPayload`, `DeferredRegister`, `DataComponents`). NEVER use legacy Forge 1.20.1 APIs (`SimpleChannel`, legacy `ForgeRegistries`, item NBT tags).
- When genuinely uncertain about a NeoForge 1.21.1 API, query Context7 (`context7_context7 -> query-docs`) directly with pre-resolved IDs instead of guessing (do not call Context7 for trivial or already verified APIs):
  - `/neoforged/documentation` (official guides)
  - `/websites/neoforged_net` (NeoForge docs site)
  - `/websites/nekoyue_github_io_forgejavadocs-ng_javadoc_1_21_x-neoforge` (1.21.x Javadocs)

## Git & GitHub Workflow
- **Repository:** `https://github.com/NoLiK2754/Overdeck` (public, default branch `main`, remote `origin`).
- **Windows tools:** If `git` is not in PATH, use `C:\Program Files\Git\cmd\git.exe`. Invoke GitHub CLI via `& "$env:USERPROFILE\.gemini\config\plugins\github\skills\github\scripts\gh.cmd"` (account `NoLiK2754`). Never run `gh auth setup-git` and never chain `gh` and `git` in one command.
- **Safe branching policy:**
  - Major refactors, architectural changes, MultiLoader migrations, and new game modules MUST be developed on a dedicated branch (`refactor/*` or `feat/*`), never directly on `main`.
  - **NEVER merge into `main` or push to `origin main` automatically** — any commit, merge, or push to `main` (including minor bugfixes) requires explicit user approval.
- **Stage approval & commit policy:**
  - After completing every stage of a prompt, run `.\gradlew.bat test --console=plain` (do NOT run `build` until the final stage).
  - Output a concise list of applied changes for user review and STOP.
  - Only after explicit user confirmation, create a local git commit on the active branch and proceed to the next stage.
- **Final build & changelog policy:**
  - Run `.\gradlew.bat build --console=plain` once at the very end of the task after all stages are completed and approved.
  - Only after a successful final build, update `CHANGELOG.md` with the finalized changes (prepend a new version section if `mod_version` in `gradle.properties` was bumped, or add under the current version / `Unreleased` section), then show the entry for confirmation before committing it.
  - On version releases, also sync the version in `README.md`, keep previous `.jar` artifacts in `build/libs/`, and use the `CHANGELOG.md` section as GitHub Release notes.