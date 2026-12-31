# Overdeck

**Overdeck** is a modular card games mod for **Minecraft 1.21.1 (NeoForge)** — play classic card games with friends or AI bots, customize your deck style, and listen to synced tabletop music right in your world.

---

## Included Card Games

- **Durak** — Throw-in and transfer modes, 24 / 36 / 52-card decks, 2–6 players or bots, trump card indicator, animated card flights, and discard-pile magnifier.
- **Queen of Spades (Old Maid)** — 24 / 36 / 52-card decks, Color / Any-suit pair rules, Classic / Reverse modes, royal highlight for the Queen of Spades (`♠Q`), and interactive fan-drawing from the donor's hand.
- **Devyatka (Nines / Fantan)** — 36 / 52-card decks starting from `9♦`, first-winner or play-to-last mode, optional Free Pass rule, and 4 glowing suit tracks directly on the felt.
- **Chest (Sunduchok / Go Fish)** — 36 / 52-card decks, Classic (rank → count → exact suits) and Simple (Go Fish) modes, Lucky Draw option, hidden opponent chests, honest memory-based bots, and a 2-turn question history panel.

## Key Features

- **3D Interactive Tabletop** — Craft a Card Table, Chairs, and Tabletop Radio; sit down for an immersive first-person or top-down view with 3D card physics, hover highlights, manual/auto hand sorting (`Space` / `F`), hand-lowering (`Q`), and Focus mode.
- **Play Solo or Multiplayer** — Seamlessly mix real players and localized AI bots (`Bot Steve`, `Bot Alex`, `Bot Villager`, `Bot Golem`, `Bot Piglin`), with mid-game bot substitution if a player disconnects or takes over a bot seat.
- **4 Deck Styles** — Switch on the fly between **Classic**, **Obsidian**, **Gemstone**, and **Error** decks with matching suit palettes across table hints and tooltips.
- **Synced Tabletop Radio & Standalone Radio** — Play built-in local tracks or synchronized online streams/YouTube music via the optional **Overdeck LavaPlayer** client addon (recommended) or **WATERMeDIA**.
- **Full Localization** — Complete English (`en_us`) and Russian (`ru_ru`) translations.

---

## Installation

1. Install **Minecraft 1.21.1** with **NeoForge 21.1+** (tested on `21.1.268`).
2. Download the latest `overdeck-*.jar` from [GitHub Releases](https://github.com/NoLiK2754/DurakMod/releases/latest) (or CurseForge / Modrinth once published) and place it in your `.minecraft/mods/` folder (required on both **client and server**).
3. *(Optional, client-only)* For YouTube / online radio playback, install **`overdeck-lavaplayer-*.jar`** (recommended, self-contained) or **WATERMeDIA 3.0+**.
4. *(Optional, client-only)* Compatible with **JEI** (`19.0+`).

See [CHANGELOG.md](CHANGELOG.md) for the full release history.

---

## Requirements & Stack

- **Minecraft:** `1.21.1`
- **NeoForge:** `21.1.268` (`[21.1,)`)
- **Java:** `21`
- **Current Version:** `2.0.0`
- **Optional Integrations:**
  - `overdeck_lavaplayer` — optional client-side LavaPlayer + OpenAL audio backend addon (`addons/overdeck-lavaplayer`)
  - `WATERMeDIA` (`3.0+`) — optional synced YouTube / media backend
  - `JEI` (`19.0+`) — recipe viewing and UI overlay compatibility

---

## Development

### Build Commands (Windows PowerShell)
```powershell
.\gradlew.bat test --console=plain          # Run JUnit 5 game logic & core tests
.\gradlew.bat compileJava --console=plain   # Compile main sources
.\gradlew.bat build --console=plain         # Full build & JAR packaging (use -PskipVersionBump to keep version)
```

### Project Layout
- `src/main/java/com/overdeck/core` — Game-agnostic engine (`card`, `lobby`, `game`, `media`, `util`, `catalog`, `table`, `radio`, `network`, `registry`, `client`).
- `src/main/java/com/overdeck/games` — Isolated game modules (`durak`, `queenofspades`, `devyatka`, `chest`).
- `src/main/java/com/overdeck/compat` — Optional integrations (`jei`, `watermedia`).
- `addons/overdeck-lavaplayer` — Optional client-only LavaPlayer audio addon.
- `src/test/java/com/overdeck` — Pure-Java JUnit 5 unit tests.
- `tools/` — Standalone texture, icon, and sound effect generators.

---

## License

Licensed under the [MIT License](LICENSE).
