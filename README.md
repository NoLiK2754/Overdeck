# DurakMod (Durak Card Game) — Legacy Branch (`v1.12.3`)

Classic Russian card game **Durak** for **Minecraft 1.21.1 NeoForge** (final standalone DurakMod version before the **Overdeck** multi-game rewrite on `main`).

## Download (Release `v1.12.3`)
- **Release page:** [DurakMod v1.12.3 (MC 1.21.1 NeoForge)](https://github.com/NoLiK2754/Overdeck/releases/tag/v1.12.3)
- **Direct JAR download:** [`durakmod-1.12.3.jar`](https://github.com/NoLiK2754/Overdeck/releases/download/v1.12.3/durakmod-1.12.3.jar)

Place `durakmod-1.12.3.jar` in your `.minecraft/mods/` folder (Minecraft `1.21.1` + NeoForge `21.1+`, required on both client and server).

See [CHANGELOG.md](CHANGELOG.md) for the release history of this branch.

## Requirements & Stack
- **Minecraft:** `1.21.1`
- **NeoForge:** `21.1.268` (`[21.1,)`)
- **Java:** `21`
- **Release Version:** `1.12.3`
- **Optional Integration:** JEI (`compileOnly` `mezz.jei:jei-1.21.1-neoforge-api:19.76.1.484`), WATERMeDIA (`compileOnly` `3.0+`, for synced YouTube table music)

## Development Commands (Windows PowerShell)
```powershell
.\gradlew.bat test         # Run JUnit 5 game logic tests
.\gradlew.bat compileJava  # Compile main sources (client + server + compat)
.\gradlew.bat build        # Full build and package JAR
```

## Project Layout
- `src/main/java/com/durakmod/game` — Pure Java game engine, AI, and models (decoupled from Minecraft for fast unit testing).
- `src/main/java/com/durakmod/block` & `entity` & `menu` — Table/chair blocks, block entity, seating entity, and container menu.
- `src/main/java/com/durakmod/network` — NeoForge custom payloads for client/server synchronization.
- `src/main/java/com/durakmod/client` — Screens, rendering, audio, and UI components.
- `src/test/java/com/durakmod/game` — JUnit 5 unit tests (`DurakGameEngineTest`).
- `tools/` — Standalone asset generators (`TextureGenerator.java`, `SoundEffectsGenerator.java`).

## License
MIT