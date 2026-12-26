# DurakMod — Project Rules

## Project & Stack
- **Mod:** `durakmod` ("Durak Card Game", `com.durakmod`, MIT; version in `gradle.properties`, currently `1.12.3`)
- **Minecraft:** 1.21.1 | **NeoForge:** 21.1.268 | **ModDevGradle:** `net.neoforged.moddev` 2.0.151
- **Java:** 21 (UTF-8, `-Xlint:deprecation`)
- **Optional compat:** JEI 19.76.1.484 (`compileOnly`), WATERMeDIA 3.0.4 (`compileOnly` from Modrinth Maven for optional synced YouTube music)
- **Tests:** JUnit 5 (`src/test/java/com/durakmod/core/CoreModulesTest.java` and per-game tests under `src/test/java/com/durakmod/games/<game>/engine/`)

## Verification Commands (Windows PowerShell)
- **Game logic / AI / core changes:** `.\gradlew.bat test`
- **Fast compilation check (per step, client + server + compat):** `.\gradlew.bat compileJava --console=plain -q`
- **Full build (once at task completion or packaging):** `.\gradlew.bat build`
- **Strict bans:** NEVER run `gradlew clean` (preserves release `.jar` artifacts in `build/libs/`). Do NOT launch `runClient` or `runServer` unless explicitly requested.

## Architecture & Boundaries (see `ARCHITECTURE.md` & `.agent/rules/architecture.md`)
- **Mandatory workflow:** Read `ARCHITECTURE.md` before adding features/games or changing package layout. Before writing code for structural changes or new games, list the files to create/edit and confirm they respect all module boundaries.
- **Hard boundaries (never violate):**
  - `core.*` MUST NOT import anything from `games.*`.
  - `common` / server logic MUST NOT import `client.*` or rendering classes.
  - Pure Java packages (`core/card`, `core/lobby`, `core/game`, `core/media`, `core/util`, `games/<game>/engine`) MUST NOT import `net.minecraft.*` or `net.neoforged.*`.
  - Never duplicate shared table, chair, lobby, music, emote, card, network, or base UI infrastructure inside game modules.
- **Package map (full class list lives in `ARCHITECTURE.md`):**
  - `com.durakmod.DurakMod` — entrypoint: registers core registries, networking, and game modules.
  - `com.durakmod.core` — game-agnostic reusable engine (`card`, `lobby`, `game`, `media`, `util` in pure Java; `table`, `network`, `registry` in common MC; `client` under `Dist.CLIENT`).
  - `com.durakmod.games.<game>` — isolated game modules knowing only `core.*` (`*GameModule`, `engine` in pure Java, `common` for definition/codecs, `client` under `Dist.CLIENT`). Use `games.durak` as the reference implementation when adding new games.
  - `com.durakmod.compat` — isolated optional integrations (`jei`, `watermedia`).
  - `src/main/templates/META-INF/neoforge.mods.toml` — metadata template expanded from `gradle.properties`.

## Token-Saving & Editing Rules
- All game and client modules are decomposed into focused files under 800 lines — read and edit only the specific subsystem file instead of scanning unrelated classes.
- When adding a new game or modifying game rules/AI, add or update unit tests in the corresponding `games/<game>/engine/*Test.java` (or `CoreModulesTest.java` for core changes) and run `.\gradlew.bat test`.
- Keep `src/main/resources/assets/durakmod/lang/en_us.json` and `ru_ru.json` in sync for any new or changed translation keys.
- When adding a new shared pattern or game module, update `ARCHITECTURE.md` at the end of the task (keep `AGENTS.md` concise; do not list individual classes here).
- Asset generators: `tools/TextureGenerator.java` (pixel-art PNGs into `assets/durakmod/textures`) and `tools/SoundEffectsGenerator.java` (WAVs; mod uses `.ogg` under `assets/durakmod/sounds/sfx/`).

## NeoForge 1.21.1 Docs (Context7)
- Do not guess NeoForge 1.21.1 APIs. Query Context7 (`context7_context7 -> query-docs`) directly with pre-resolved IDs:
  - `/neoforged/documentation` (official guides)
  - `/websites/neoforged_net` (NeoForge docs site)
  - `/websites/nekoyue_github_io_forgejavadocs-ng_javadoc_1_21_x-neoforge` (1.21.x Javadocs)

## Git & GitHub Workflow
- **Repository:** `https://github.com/NoLiK2754/DurakMod` (public, default branch `main`, remote `origin`).
- **Windows tools:** If `git` is not in PATH, use `C:\Program Files\Git\cmd\git.exe`. Invoke GitHub CLI via `& "C:\Users\V\.gemini\config\plugins\github\skills\github\scripts\gh.cmd"` (account `NoLiK2754`). Never run `gh auth setup-git` and never chain `gh` and `git` in one command.
- **Safe branching policy:**
  - Major refactors, architectural changes, MultiLoader migrations, and new game modules MUST be developed on a dedicated branch (`refactor/*` or `feat/*`), never directly on `main`.
  - Commit verified intermediate milestones locally on the active branch (`test` / `compileJava` must pass first).
  - **NEVER merge into `main` or push to `origin main` automatically** after refactors, migrations, or new game additions — wait for explicit user approval after in-game testing. Routine small bugfixes on `main` may be committed and pushed only if explicitly requested or already on `main` for a minor fix.
- **Release & changelog policy:** Maintain `CHANGELOG.md` for every release version — when bumping `mod_version` in `gradle.properties`, prepend a new section in `CHANGELOG.md`, sync `README.md` version, keep previous `.jar` files in `build/libs/`, and use the `CHANGELOG.md` section as GitHub Release notes.

## Subagent Workflow
- **Code writing (`code-writer`):** Delegate code implementation and refactoring tasks to the `code-writer` subagent using `invoke_subagent` with `TypeName: "code-writer"` and `Model: "Gemini Neon (Medium)"`.
- **Code review (`code-reviewer`):** Delegate code reviews to the `code-reviewer` subagent using `invoke_subagent` with `TypeName: "code-reviewer"` and `Model: "Gemini Helium (Medium)"`.
- Subagent definitions live in `.agents/plugins/durakmod-subagents/agents/` (`code-writer.md`, `code-reviewer.md`). If they are not yet registered in the active session, define them from those files via `define_subagent` before invoking with the models above.
