# Overdeck

Modular tabletop card game collection (**Durak**, **Queen of Spades**, and more) for **Minecraft 1.21.1 NeoForge**.
Ух как же я тут навайбкодил
## Download
Download the latest JAR from [GitHub Releases](https://github.com/NoLiK2754/DurakMod/releases/latest) and place it in your `.minecraft/mods/` folder (Minecraft `1.21.1` + NeoForge `21.1+`).

See [CHANGELOG.md](CHANGELOG.md) for the full release history.

## Requirements & Stack
- **Minecraft:** `1.21.1`
- **NeoForge:** `21.1.268` (`[21.1,)`)
- **Java:** `21`
- **Mod Version:** `1.12.29`
- **Optional Integration:** JEI (`compileOnly` `mezz.jei:jei-1.21.1-neoforge-api:19.76.1.484`), WATERMeDIA (`compileOnly` `3.0+`, for synced YouTube table music)

## Development Commands (Windows PowerShell)
```powershell
.\gradlew.bat test         # Run JUnit 5 game logic tests
.\gradlew.bat compileJava  # Compile main sources (client + server + compat)
.\gradlew.bat build        # Full build and package JAR
```

## Project Layout
- `src/main/java/com/overdeck/core` — Game-agnostic engine (`card`, `lobby`, `game`, `media`, `util`, `table`, `radio`, `network`, `registry`, `client`).
- `src/main/java/com/overdeck/games` — Isolated game modules (`durak`, `queenofspades`).
- `src/main/java/com/overdeck/compat` — Optional integrations (`jei`, `watermedia`).
- `src/test/java/com/overdeck` — JUnit 5 unit tests (`CoreModulesTest`, `DurakGameEngineTest`, `QueenOfSpadesGameTest`, etc.).
- `tools/` — Standalone asset generators (`TextureGenerator.java`, `SoundEffectsGenerator.java`, etc.).

## License
MIT
