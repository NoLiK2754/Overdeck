<div align="center">
  <img src="src/main/resources/logo.png" alt="Overdeck Logo" width="140" />
  <h1>Overdeck</h1>
  <p><strong>A modular 3D tabletop card games mod for Minecraft 1.21.1 (NeoForge)</strong></p>

  <p>
    <strong>🇬🇧 English</strong> &nbsp;|&nbsp; <a href="README.ru.md">🇷🇺 Русский</a>
  </p>

  <p>
    <a href="https://github.com/NoLiK2754/DurakMod/releases/latest"><img src="https://img.shields.io/badge/version-2.0.0-2ea043?style=flat-square" alt="Version 2.0.0" /></a>
    <img src="https://img.shields.io/badge/Minecraft-1.21.1-52a535?style=flat-square" alt="Minecraft 1.21.1" />
    <img src="https://img.shields.io/badge/NeoForge-21.1%2B-d97706?style=flat-square" alt="NeoForge 21.1+" />
    <img src="https://img.shields.io/badge/Java-21-007396?style=flat-square" alt="Java 21" />
    <a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-blue?style=flat-square" alt="MIT License" /></a>
  </p>
</div>

---

**Overdeck** brings classic tabletop card nights into your Minecraft world. Craft a wooden **Card Table**, place **Chairs** around it, set down a **Tabletop Radio**, and play **4 complete card games** directly on an animated 3D felt table with friends or smart AI bots.

---

## Included Card Games

| Game | Deck & Players | Highlights |
| :--- | :--- | :--- |
| **Durak** | 24 / 36 / 52 cards · 2–6 players | **Throw-in** and **Transfer** modes, trump card indicator, animated card flights, optional **Bluff** mechanic with a 3D discard-pile **Magnifier** and final bluff check, plus **Epolets**. |
| **Queen of Spades** *(Old Maid)* | 24 / 36 / 52 cards · 2–6 players | **Color** or **Any Suit** pair matching, **Classic** or **Reverse** rules, special royal gilded highlight for the **Queen of Spades (`♠Q`)**, and interactive 3D fan-drawing from the donor's hand. |
| **Devyatka** *(Nines / Fantan)* | 36 / 52 cards · 2–6 players | Build all four suit tracks outward from **`9♦`** directly on the felt, **First Winner** or **Play to Last** endings, optional **Free Pass** rule, and legal-move slot highlights. |
| **Chest** *(Sunduchok / Go Fish)* | 36 / 52 cards · 2–6 players | **Classic** mode (rank → exact count → exact suits) and **Simple** (Go Fish) mode, **Lucky Draw** option, hidden opponent chests, honest memory-based bots, and a 2-turn question history panel. |

---

## Key Features

- **3D Interactive Tabletop** — First-person seated view and toggleable top-down camera, smooth 3D card flights, contact shadows, raised wooden rim with player nameplates, seasonal festive decorations, and a compact top-right dock for camera, radio, deck style, and match menu.
- **Play Solo or Multiplayer** — Seamlessly mix real players and localized AI bots (`Bot Steve`, `Bot Alex`, `Bot Villager`, `Bot Golem`, `Bot Piglin`), with automatic mid-game bot substitution if a player disconnects or takes over a bot's seat.
- **4 Deck Styles** — Switch on the fly between **Classic**, **Obsidian**, **Gemstone**, and **Error** decks. Table suit hints, badges, and tooltips automatically adapt to the active deck's palette.
- **Synced Tabletop & Standalone Radio** — Play built-in local OGG tracks or synchronized YouTube / online radio streams around the table via the optional **Overdeck LavaPlayer** client addon (recommended) or **WATERMeDIA**.
- **Full Localization** — Complete **English** (`en_us`) and **Russian** (`ru_ru`) translations.

---

## Controls

| Key | Action |
| :---: | :--- |
| `Space` | Auto-sort your hand *(or shuffle in Queen of Spades)* |
| `F` | Toggle manual card reordering mode *(also clickable on the 3D sort medallion)* |
| `Q` | Lower / raise your hand for an unobstructed view of the table |
| `H` | Toggle **Focus Mode** *(hides secondary HUD while keeping active turn controls and 3D interactions)* |

---

## Installation

1. Install **Minecraft 1.21.1** with **NeoForge 21.1+** (tested on `21.1.268`).
2. Download **`overdeck-2.0.0.jar`** from [GitHub Releases](https://github.com/NoLiK2754/DurakMod/releases/latest) and place it in your `.minecraft/mods/` folder (**required on both client and server**).
3. *(Optional, client-only)* For YouTube / online radio playback, download **`overdeck-lavaplayer-2.0.0.jar`** from the same release (recommended, self-contained LavaPlayer + OpenAL backend) or install **WATERMeDIA 3.0+**.
4. *(Optional, client-only)* Compatible with **JEI** (`19.0+`).

See [CHANGELOG.md](CHANGELOG.md) for the full release history.

> **Looking for the classic standalone DurakMod?**
> The legacy single-game version (`durakmod` **v1.12.3**) is preserved on the [`Durak`](https://github.com/NoLiK2754/DurakMod/tree/Durak) branch and its [v1.12.3 release](https://github.com/NoLiK2754/DurakMod/releases/tag/v1.12.3).

---

## Requirements & Stack

- **Minecraft:** `1.21.1`
- **NeoForge:** `21.1.268` (`[21.1,)`)
- **Java:** `21`
- **Current Version:** `2.0.0`
- **Optional Integrations:**
  - `overdeck_lavaplayer` — optional client-only LavaPlayer + OpenAL audio addon (`addons/overdeck-lavaplayer`)
  - `WATERMeDIA` (`3.0+`) — optional synced YouTube / media backend
  - `JEI` (`19.0+`) — recipe viewing and GUI overlay compatibility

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

See [ARCHITECTURE.md](ARCHITECTURE.md) for the full package map and module boundaries.

---

## License

Licensed under the [MIT License](LICENSE).
