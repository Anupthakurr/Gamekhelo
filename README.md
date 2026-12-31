# DuelArena (`Gamekhelo`)

<p align="center">
  <img src="play-store/feature-graphic-1024x500.png" alt="DuelArena Banner — Fox vs Raven" width="760" />
</p>

**DuelArena** is a native Android game collection built with **Kotlin, Jetpack Compose, Material 3, OpenGL ES 3.0, Room, DataStore, OkHttp**, and an optional **Cloudflare Workers Free + SQLite Durable Object** online backend, engineered for a **strict ₹0/month operating budget**.

It pairs **six offline-ready & online two-player strategy board games** with **Ember Pass**, a 3D mountain arcade racing game, across **portrait & responsive landscape layouts** (with an in-app `Auto / Landscape / Portrait` toggle).

---

## Seven Playable Games

### Racing (Offline Native OpenGL ES 3.0 + Low-Bandwidth Online Sprint)
| ID | Game | Courses & Modes | Highlights |
| --- | --- | --- | --- |
| `ember` | **Ember Pass** | **5 Tracks** (**Lake Asahi**, **Cedar Crest**, **Summit Run**, **Monsoon Ghats**, **Khardung Ridge**) × **Reverse & Mirrored** toggles + **Track of the Day** (shared UTC seed, 3 attempts/day) + **Track Editor** & **Free Roam** — **14 Modes**: **Quick Race** (2–6 cars), **Career** (6 events), **Time Trial**, **Co-op Relay** (pit-lane handovers), **2P Turns**, **Split-Screen**, **Elimination**, **Drift**, **Drag 1km**, **Off-Road**, **Police Chase**, **Battle**, **Spectate & Sabotage**, & **Online Sprint** | **14 Garage Cars** with persistent odometer/scratches/trophy stickers & restoration, **Team Management** (mechanics, sponsors, stage 1–3 upgrades), **AI Rivalry memory**, **Livery Marketplace** (share paint designs & earn virtual Credits), deterministic `1/120s` physics, drifting, slipstream drafting, jump ramps, hazards, shortcuts, collectibles, sim wear & pit stops, 4s Rewind, weather/day-night lighting, Photo Mode, Replays, TTS commentator, synthwave BGM, colour-blind & landscape HUD presets |

### Six Board Games (Print Identity: Paper `#F8EAD6`, Ink `#1D1A16`, Vermilion `#C53119`)
| ID | Game | Core Mechanics | Offline Modes | Online Turn Clock / Elo |
| --- | --- | --- | --- | --- |
| `grid` | **Grid Duel** | 7×7 grid, connect 5 horizontally, vertically, or diagonally | Computer (Easy / Medium / Hard / Expert AI), Pass & Play, Local Wi-Fi Friend, Tutorial | 20s clock · Ranked Elo eligible |
| `chess` | **Chess** | 8×8 full rules (castling, en passant, promotion, checkmate, stalemate, 3-fold, 50-move, insufficient material) | Computer AI, Pass & Play | 60s clock · Ranked Elo eligible |
| `ludo` | **Ludo** | 15×15 cross board, 4 tokens (A–D), safe stars, captures, bonus rolls, 3-sixes forfeit, exact home | Computer AI, Pass & Play | 20s clock · Unranked (CSPRNG die) |
| `checkers` | **Checkers** | 8×8 dark squares, mandatory captures, multi-jump chains, king promotion, draw rules | Computer AI, Pass & Play | 20s clock · Ranked Elo eligible |
| `boxes` | **Dots & Boxes** | 5×5 dots, 16 boxes, double-box extra turns, legal edge selector | Computer AI, Pass & Play | 20s clock · Ranked Elo eligible |
| `snakes` | **Snakes & Ladders** | 10×10 serpentine board, exact-100 finish, fair die | Computer AI, Pass & Play | 20s clock · Unranked (CSPRNG die) |

---

## Real Device Captures (`22111317I`, Android 14)

<p align="center">
  <img src="play-store/screenshots/six-01-picker.png" alt="Board Game Picker" width="220" />
  <img src="play-store/screenshots/screenshot-02-match.png" alt="Grid Duel Match" width="220" />
  <img src="play-store/screenshots/seven-04-home-banner.png" alt="Ember Pass 3D Race" width="220" />
  <img src="play-store/screenshots/seven-06-ember-live.png" alt="Ember Pass Bridge Sector" width="220" />
</p>

---

## Architecture & Repository Layout

- **[android/](android/)** — Runnable Android Studio Gradle 8.11.1 project (Kotlin DSL):
  - **`grid-duel-core/`** — Pure Kotlin rules engine ([ArenaEngine.kt](android/grid-duel-core/src/main/kotlin/com/duelarena/core/ArenaEngine.kt), [GridDuelEngine.kt](android/grid-duel-core/src/main/kotlin/com/duelarena/core/GridDuelEngine.kt), [GridDuelAi.kt](android/grid-duel-core/src/main/kotlin/com/duelarena/core/GridDuelAi.kt)), Ember physics + RLE ghost engine ([EmberEngine.kt](android/grid-duel-core/src/main/kotlin/com/duelarena/core/EmberEngine.kt)), Elo, wire DTOs ([Protocol.kt](android/grid-duel-core/src/main/kotlin/com/duelarena/core/Protocol.kt)).
  - **`app/`** — Native Compose UI ([HomeScreen.kt](android/app/src/main/kotlin/com/duelarena/app/ui/screens/HomeScreen.kt), [ArenaBoards.kt](android/app/src/main/kotlin/com/duelarena/app/ui/components/ArenaBoards.kt), [DuelIntroOverlay.kt](android/app/src/main/kotlin/com/duelarena/app/ui/components/DuelIntroOverlay.kt)), OpenGL ES 3.0 racing renderer ([ember/](android/app/src/main/kotlin/com/duelarena/app/ember)), Room DB v2 per-game saves (`duelarena.db`), DataStore preferences, AES-256-GCM Keystore token vault, LAN Wi-Fi/Hotspot session manager, and OkHttp HTTPS/WSS client.
- **[backend/](backend/)** — TypeScript Cloudflare Worker + single SQLite-backed Durable Object (`new_sqlite_classes = ["DuelArenaCoordinator"]` in [wrangler.toml](backend/wrangler.toml)) using the WebSocket Hibernation API, CSPRNG dice, per-game queues/rooms/ratings with expanding Ranked Elo tolerance, live per-game waiting counts (`GET /api/lobby` + WS `lobby_status`), seasonal metadata & crossplay readiness (`Season 1 · Monsoon Sprint`), Clubs (`GET /api/clubs`, `POST /api/clubs/:id/join`), **Track of the Day** (`GET /api/totd`, `POST /api/totd/submit` with 3-attempt daily cap), **Livery Marketplace** (`GET /api/liveries`, `POST /api/liveries`, `POST /api/liveries/:id/use` with idempotent virtual creator rewards), low-bandwidth **Ember Pass Online Sprint / Co-op Relay** (`0..4`), **Friend Spectator Sabotage** (`room_spectate` + `sabotage_vote` triggering live rain/wind/oil/barriers), 30s reconnect grace, 90s outage voiding, and `MAX_CONCURRENT_MATCHES = 50`.
- **[shared-tests/](shared-tests/)** — Deterministic JSON test vectors shared across Kotlin and TypeScript/Node:
  - [`replays.json`](shared-tests/replays.json) (6 full deterministic board matches / 567 moves)
  - [`ember-fixtures.json`](shared-tests/ember-fixtures.json) (15 racing runs across all 3 tracks & modes)
  - [`grid-duel-cases.json`](shared-tests/grid-duel-cases.json)
- **[play-store/](play-store/)** — Release checklist, store listing draft, Data safety worksheet, data inventory, load-estimate report, OFL font licenses, 512×512 icon, 1024×500 feature graphic, and free static HTML pages under [`public-web/`](play-store/public-web).
- **[README_ANDROID.md](README_ANDROID.md)** — Detailed setup, keystore/signing notes, LAN play instructions, Cloudflare quota usage, and outage vs disconnect handling.
- *(Preserved earlier full-stack reference scaffold in [database/](database/), [docs/](docs/), [infrastructure/](infrastructure/), [docker-compose.yml](docker-compose.yml), and [package.json](package.json).)*

---

## Quick Start (Windows PowerShell)

### Build Android Tests, Lint, Debug APK & Unsigned Release AAB
```powershell
$env:JAVA_HOME = "C:\Users\tanup\.local\jdk-17"
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
cd android

.\gradlew.bat :grid-duel-core:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug :app:bundleRelease --no-daemon
```
- **Debug APK:** `android/app/build/outputs/apk/debug/app-debug.apk` (`applicationIdSuffix = ".debug"`)
- **Unsigned Release AAB:** `android/app/build/outputs/bundle/release/app-release.aab` *(requires external upload keystore and upgrading SDK targets to API 36 before Play Console upload)*

### Install Debug APK on a Connected Android Phone
```powershell
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" install -r "android\app\build\outputs\apk\debug\app-debug.apk"
```

### Run Backend Typecheck, Integration Tests & Wrangler Dry-Run
```powershell
cd backend
npm install
npm run typecheck
npm test
npm run deploy:dry
```
To test multiplayer locally across two phones with no cloud account, run `npx wrangler dev --ip 0.0.0.0 --port 8787` in `backend/` and enter `http://<YOUR-PC-LAN-IP>:8787` in the **Debug LAN Server Override** panel inside **Play Online** (available in `.debug` builds only; release builds enforce HTTPS/WSS only).

---

## Strict ₹0 Budget & Free Tier Guardrails

- **No ads, no in-app purchases, no UPI/payment SDKs, no real-money stakes, no analytics SDKs.** Arena Coins are earned solely from online results for cosmetic board unlocks.
- **Offline independence:** All seven games launch and play on first run in airplane mode with zero backend configuration.
- **Free online ceiling:** Runs within Cloudflare Workers Free (`100,000 req/day`, 5M SQL rows read/day, 100k SQL rows written/day, 5 GB storage) with admission caps (`MAX_CONCURRENT_MATCHES = 50`) and emergency kill switch (`ONLINE_ENABLED = "false"`). See [LOAD_TEST_REPORT.md](play-store/LOAD_TEST_REPORT.md) and [RELEASE_CHECKLIST.md](play-store/RELEASE_CHECKLIST.md).
