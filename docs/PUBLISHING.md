# Overdeck — Public Release Guide (CurseForge & Modrinth)

This document contains everything needed to publish **Overdeck** (and its optional client addon **Overdeck LavaPlayer**) on **Modrinth** and **CurseForge**.

---

## 1. Project Metadata & Store Settings

| Field | Value |
|---|---|
| **Project Name** | `Overdeck` |
| **Slug / URL ID** | `overdeck` |
| **License** | `MIT` (file: `LICENSE`) |
| **Icon** | `src/main/resources/logo.png` (512×512 PNG) |
| **Minecraft Version** | `1.21.1` |
| **Mod Loader** | `NeoForge` (`21.1+`) |
| **Environment** | **Client & Server** (required on both) |
| **Source Code** | `https://github.com/NoLiK2754/DurakMod` |
| **Issues** | `https://github.com/NoLiK2754/DurakMod/issues` |
| **Modrinth Categories** | `Decoration`, `Social`, `Game Mechanics` (or `Minigames` / `Equipment`) |
| **CurseForge Categories** | `Cosmetic`, `Addons` / `Server Utility`, `Miscellaneous` (or `Armor, Tools, and Weapons` → no, pick `Cosmetic` + `Server Utility` + `Miscellaneous`) |
| **Summary (short, ≤ 150 chars)** | `A modular card games mod for Minecraft.` |

### Dependencies (to configure on Modrinth & CurseForge)
- **Required:** None (vanilla NeoForge 1.21.1 only)
- **Optional:**
  - `Overdeck LavaPlayer` (client-only companion addon for YouTube / online radio streams)
  - `WATERMeDIA` (`3.0+`, alternative client-only media backend)
  - `Just Enough Items (JEI)` (`19.0+`)

> **Note on `overdeck-lavaplayer`:**
> Publish `addons/overdeck-lavaplayer` either as a separate companion project (`Overdeck LavaPlayer`, **Client-side only**, required dependency: `Overdeck`) or as an Additional File attached to the release on CurseForge. On Modrinth, a separate companion project with `Overdeck` marked as a required dependency gives the cleanest experience for modpack makers and launchers.

---

## 2. Ready-to-Paste Store Description (Modrinth & CurseForge)

```markdown
# Overdeck — 3D Tabletop Card Games for Minecraft

Bring classic tabletop card nights into your Minecraft world! Craft a wooden **Card Table**, surround it with **Chairs**, set down a **Tabletop Radio**, and play **4 complete card games** directly on an animated 3D felt table with friends or smart AI bots.

---

## Included Games

### Durak
The iconic Eastern European card game with **Throw-in** and **Transfer** modes, **24 / 36 / 52** card decks, trump card display, animated card flights, and a 3D discard-pile magnifier.

### Queen of Spades (Old Maid)
Pass and match pairs with **Color** or **Any Suit** rules, **Classic** or **Reverse** modes, a special royal gilded frame for the **Queen of Spades (♠Q)**, and interactive 3D fan-drawing from your opponent's hand.

### Devyatka (Nines / Fantan)
Build all four suit tracks outward from the **9 of Diamonds (9♦)** directly on the table felt. Supports **36 / 52** decks, **First Winner** or **Play to Last**, and optional **Free Pass**.

### Chest (Sunduchok / Go Fish)
Collect 4-of-a-kind chests in **Classic** mode (guess rank → exact count → exact suits) or **Simple** (Go Fish) mode, with **Lucky Draw**, hidden opponent chests, honest memory-based bots, and a 2-turn question history panel.

---

## Features

- **Full 3D Tabletop Experience:** First-person seated view and toggleable top-down camera, smooth card flight animations, contact shadows, player nameplates around the wooden rim, and seasonal festive decorations.
- **2–6 Players & AI Bots:** Play solo against localized bots (`Bot Steve`, `Bot Alex`, `Bot Villager`, `Bot Golem`, `Bot Piglin`) or mix friends and bots. Players can leave mid-game (a bot takes over) or claim a bot's seat at any time.
- **4 Deck Styles:** Switch instantly between **Classic**, **Obsidian**, **Gemstone**, and **Error** decks — table hints and tooltips automatically adapt to the active deck's suit colors.
- **Synced Tabletop & Standalone Radio:** Listen to built-in tracks or synchronized YouTube/stream audio around the table (requires optional **Overdeck LavaPlayer** addon or **WATERMeDIA** on the client).
- **Quality of Life Controls:**
  - `Space` — Auto-sort hand (or shuffle in Queen of Spades)
  - `F` — Toggle manual card reordering
  - `Q` — Lower your hand to inspect the table clearly
  - Focus mode & compact top-right dock for camera, radio, deck style, and match menu
- **Localization:** Full **English** and **Russian** translations included.

---

## Requirements & Compatibility

- **Minecraft:** `1.21.1`
- **Loader:** `NeoForge 21.1+`
- **Side:** Required on both **Client** and **Server**
- **Optional (Client):**
  - **Overdeck LavaPlayer** (recommended for YouTube / online radio playback)
  - **WATERMeDIA 3.0+** (alternative media backend)
  - **JEI** (recipe viewing & GUI compatibility)
```

---

## 3. Pre-Release Checklist

- [ ] **Clean version number:** Decide whether to release as `1.12.66` or bump to `1.0.0` / `2.0.0` in `gradle.properties`. Use `-PskipVersionBump` if you do not want `build.gradle` to auto-increment the patch number during the release build.
- [ ] **Run full test & build:**
  ```powershell
  .\gradlew.bat test --console=plain
  .\gradlew.bat build --console=plain -PskipVersionBump
  ```
- [ ] **Verify JAR contents:** Confirm `build/libs/overdeck-<version>.jar` contains:
  - `META-INF/neoforge.mods.toml` (with `logoFile="logo.png"`, `issueTrackerURL`, `displayURL`)
  - `META-INF/LICENSE`
  - `logo.png`
- [ ] **Capture 4–6 in-game screenshots** (1920×1080, hide HUD or use Focus mode where appropriate):
  1. Lobby / Game showcase view on the 3D table
  2. Active **Durak** match (top-down or 1st-person with cards & trump)
  3. **Devyatka** suit tracks on the felt
  4. **Chest** match with collected chests & interrogation panel
  5. **Queen of Spades** highlighting `♠Q`
  6. Deck styles showcase (**Obsidian** / **Gemstone**) + Tabletop Radio
- [ ] **Merge & Tag on GitHub:** Merge approved branch to `main`, create a git tag `v<version>`, and publish a GitHub Release with `CHANGELOG.md` notes and the built `.jar` files.
- [ ] **Upload to Modrinth & CurseForge:** Upload the exact same signed/built `.jar`, paste the store description above, attach `src/main/resources/logo.png` as the project icon, and upload screenshots.
