# DurakMod (Durak Card Game)

Classic Russian card game **Durak** for **Minecraft 1.21.1 NeoForge**.
Ух как же я тут навайбкодил
## Download
Download the latest JAR from [GitHub Releases](https://github.com/NoLiK2754/DurakMod/releases/latest) and place it in your `.minecraft/mods/` folder (Minecraft `1.21.1` + NeoForge `21.1+`).

See [CHANGELOG.md](CHANGELOG.md) for the full release history.

## Requirements & Stack
- **Minecraft:** `1.21.1`
- **NeoForge:** `21.1.268` (`[21.1,)`)
- **Java:** `21`
- **Mod Version:** `1.12.2`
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
