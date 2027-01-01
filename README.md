# DuelArena (`Gamekhelo`)

<p align="center">
  <img src="play-store/feature-graphic-1024x500.png" alt="DuelArena Banner — Fox vs Raven" width="760" />
</p>

**DuelArena** is a native Android game collection built with **Kotlin, Jetpack Compose, Material 3, OpenGL ES 3.0, Room, DataStore, OkHttp**, and an optional **Cloudflare Workers Free + SQLite Durable Object** online backend, engineered for a **strict ₹0/month operating budget**.

It brings together **six offline-ready & online two-player strategy board games**, **Iron Circuit** (a 60 Hz industrial robot boxing game), and **Ember Pass** (a 3D mountain & coastal OpenGL ES 3.0 arcade racing game), across **portrait & responsive landscape layouts** (with an in-app `Auto / Landscape / Portrait` toggle).

---

## Eight Playable Games

### Arcade Racing (Offline Native OpenGL ES 3.0 PBR + Low-Bandwidth Online Sprint)
| ID | Game | Courses & Modes | Highlights |
| --- | --- | --- | --- |
| `ember` | **Ember Pass** | **8 Courses** (**Lake Asahi**, **Cedar Crest**, **Summit Run**, **Monsoon Ghats**, **Khardung Ridge**, **Breakwater Sprint** 1.12 km, **Foundry Quay** 3.40 km harbour circuit, **Skyline Stunt Bowl** 1.68 km low-gravity proving bowl) × **Reverse & Mirrored** toggles + **Track of the Day** (shared UTC seed, 3 attempts/day) + Road-Snapped **Track Editor** (with validation & headless CPU Dry Run) + **Night Cup** (3-stage series) — **18 Modes**: **Quick Race** (2–6 cars), **Career** (6 stages), **Time Trial** (w/ Personal Best Ghost & split delta), **Rally Stage** (loose surfaces, spoken/HUD Pace Notes & Service Park), **Long Drive** (connected route forks & Scenic Viewpoints), **Endurance** (60s clock / 90s cap, seeded escalating traffic & sector gates), **Free Roam** (with one-tap Impromptu Street Duels), **Police Chase** (Patrol/Detection/Intercept/Roadblock/Cooldown pursuit state machine), **Stunt Trial** (isolated low-gravity unranked run w/ separate PB & zero traffic/XP/credits/ghosts/achievements), **Co-op Relay**, **2P Turns**, **Split-Screen**, **Elimination**, **Drift**, **Drag 1km**, **Off-Road**, **Battle**, & **Spectate** | **14 Garage Cars** (custom bevelled PBR meshes w/ wheel wells, twin-bracket wing, 3 inset taillights, 4 hollow exhausts, scratches & wear restoration), **PLAY ONLINE** & **WI-FI PLAY** directly inside the Ember Pass lobby, **Floating 3D-Projected Car Name Tags** (mint-green friend tags w/ live distance + behind-you pill, dual-car spectator tags, closest 2 non-overlapping short AI rival names), **Local Wi-Fi / Hotspot Multiplayer** (UDP discovery on port `41975`, expiring 6-char room code, 1v1 Race & Private Roam Duel invites, read-only Spectator role, disconnect forfeit & mutual rematch), **Connected-Tier Gating** (hides unavailable cloud leaderboard details in offline builds), deterministic `1/120 s` fixed-step physics, brake-to-drift + **Exit Boost**, **Live Rear-View Mirror**, Cockpit/Chase/Hood/Bumper cams, **Replay Theatre** (5 cameras), **Free-Fly Photo Mode** (clean `PixelCopy` PNG gallery export), **Dynamic Music** (adaptive 6-state synth or user local songs with crossfade, playlists & 5-stem mixer), Virtual Analogue Stick + Touch Layout Editor, per-preset **Traffic / Patrol / Rival Skill** rules, cold-air exhaust vapour, & offline **Achievement Log** |

### Arcade Fighting (60 Hz Deterministic Simulation + Foundry Artwork)
| ID | Game | Fighters & Modes | Highlights |
| --- | --- | --- | --- |
| `iron` | **Iron Circuit** | **3 Robots** (**Rivet 07** vermilion boxer w/ Pile Driver, **Anvil 12** heavy tank w/ guard-breaking Fault Line, **Kestrel 03** fast striker w/ 3-hit Flywheel) — **VS Computer** (`Rookie` / `Fighter` / `Elite`), **2 Players** (independent multi-touch on 1 phone), & **Practice** | Fixed `60 ticks/sec` deterministic combat engine isolated in `:grid-duel-core` ([IronEngine.kt](android/grid-duel-core/src/main/kotlin/com/duelarena/core/IronEngine.kt)), timed Guard & 23-tick stun Parry, 11-tick input buffer, 100% `SPECIAL READY` super meter, keyboard (`WASD`/`FGH` & Arrows/`JKL`) + multi-touch controls, procedural foundry foley & haptic impact feedback |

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
  - **`grid-duel-core/`** — Pure Kotlin simulation & rules engine:
    - Board games: [ArenaEngine.kt](android/grid-duel-core/src/main/kotlin/com/duelarena/core/ArenaEngine.kt), [GridDuelEngine.kt](android/grid-duel-core/src/main/kotlin/com/duelarena/core/GridDuelEngine.kt), [GridDuelAi.kt](android/grid-duel-core/src/main/kotlin/com/duelarena/core/GridDuelAi.kt), [Protocol.kt](android/grid-duel-core/src/main/kotlin/com/duelarena/core/Protocol.kt)
    - Iron Circuit: [IronEngine.kt](android/grid-duel-core/src/main/kotlin/com/duelarena/core/IronEngine.kt)
    - Ember Pass: [EmberEngine.kt](android/grid-duel-core/src/main/kotlin/com/duelarena/core/EmberEngine.kt), [EmberM3Systems.kt](android/grid-duel-core/src/main/kotlin/com/duelarena/core/EmberM3Systems.kt), [EmberM4Lan.kt](android/grid-duel-core/src/main/kotlin/com/duelarena/core/EmberM4Lan.kt), [EmberPaceNotes.kt](android/grid-duel-core/src/main/kotlin/com/duelarena/core/EmberPaceNotes.kt), [EmberMusicModels.kt](android/grid-duel-core/src/main/kotlin/com/duelarena/core/EmberMusicModels.kt), [EmberCameraFraming.kt](android/grid-duel-core/src/main/kotlin/com/duelarena/core/EmberCameraFraming.kt), [EmberAchievements.kt](android/grid-duel-core/src/main/kotlin/com/duelarena/core/EmberAchievements.kt)
  - **`app/`** — Native Compose UI ([HomeScreen.kt](android/app/src/main/kotlin/com/duelarena/app/ui/screens/HomeScreen.kt), [ArenaBoards.kt](android/app/src/main/kotlin/com/duelarena/app/ui/components/ArenaBoards.kt), [DuelIntroOverlay.kt](android/app/src/main/kotlin/com/duelarena/app/ui/components/DuelIntroOverlay.kt), [PlayerAvatar.kt](android/app/src/main/kotlin/com/duelarena/app/ui/components/PlayerAvatar.kt)), **Social & Custom Profiles** (custom `2–18` char names, Android Photo Picker `96×96` compact JPEG avatars `< 18 KB`, 6 geometric fallback icons, **Players** directory w/ `All` / `Online` / `Following` / `Followers` counts, `Follow Back` / `Mutual`, **Followers** card in Profile, and real-time match requests), **Ember Pass** OpenGL ES 3.0 PBR renderer, audio, UI & LAN session manager ([ember/](android/app/src/main/kotlin/com/duelarena/app/ember), [EmberLanSessionManager.kt](android/app/src/main/kotlin/com/duelarena/app/ember/EmberLanSessionManager.kt)), **Iron Circuit** arena & rig renderer ([iron/](android/app/src/main/kotlin/com/duelarena/app/iron)), Room DB v2 (`duelarena.db`), DataStore preferences, AES-256-GCM Keystore vault, and OkHttp HTTPS/WSS client.
- **[backend/](backend/)** — TypeScript Cloudflare Worker + single SQLite-backed Durable Object (`new_sqlite_classes = ["DuelArenaCoordinator"]` in [wrangler.toml](backend/wrangler.toml)) **deployed live** at `https://duelarena-api.hintifyme123.workers.dev` (Version `5632850d-9b25-4f11-bfec-c081183f0538`), using the WebSocket Hibernation API, CSPRNG dice, per-game queues/rooms/ratings with expanding Ranked Elo tolerance, live lobby status (`GET /api/lobby`), **Players / Follow / Match Invites** (`GET /api/players`, `POST /api/follows`, `DELETE /api/follows/:id`, `GET /api/invites`, WS `invite_send` / `invite_accept` / `invite_decline`, bounded `users.avatar_data` JPEG/PNG avatars & custom names), Clubs, Track of the Day (`GET /api/totd`, `POST /api/totd/submit`), Livery Marketplace (`GET /api/liveries`, `POST /api/liveries`), Ember Pass Online Sprint / Co-op Relay & Friend Spectator Sabotage, 30s reconnect grace, 90s outage voiding, and `MAX_CONCURRENT_MATCHES = 50`. *(Note: `Iron Circuit` is currently offline / same-phone 2P only; real-time car-to-car `Ember Pass` racing & read-only Spectator run over `WI-FI PLAY`.)*
- **[shared-tests/](shared-tests/)** — Deterministic JSON test vectors shared across Kotlin and TypeScript/Node:
  - [`replays.json`](shared-tests/replays.json) (6 full deterministic board matches / 567 moves)
  - [`ember-fixtures.json`](shared-tests/ember-fixtures.json) (racing fixture runs across tracks & modes)
  - [`grid-duel-cases.json`](shared-tests/grid-duel-cases.json)
  - [`iron-replays.json`](shared-tests/iron-replays.json) (Iron Circuit deterministic robot combat replay vectors)
- **[play-store/](play-store/)** — Release checklist, store listing draft, Data safety worksheet, data inventory, load-estimate report, OFL font licenses, 512×512 icon, 1024×500 feature graphic, and static HTML pages under [`public-web/`](play-store/public-web).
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

# Build debug APK connected to the live Cloudflare Workers backend
# (quote -Pduelarena.serverUrl in PowerShell; android/gradle.properties defines duelarena.serverUrl= which shadows env vars)
.\gradlew.bat :app:assembleDebug "-Pduelarena.serverUrl=https://duelarena-api.hintifyme123.workers.dev" --no-daemon
```
- **Verified Unit Test Suite:** `66` Android/core tests (`grid-duel-core` + `app` debug unit tests, `0` lint errors / `26` warnings) + `32` Cloudflare backend tests (`backend/tests/`).
- **Latest Verified Device Runs:**
  - **Two-Phone Live Social & Profile Check (`22111317I` Android 14 + `I2223` Android 15):** Verified custom display names, Photo Picker profile pictures (`raone` + `jeewan`), live online presence dots, `Follows you` / `Follow Back` / `Followers` card, HTTP 401 session auto-recovery with `isCreatingGuest` single-flight guard, and clean player-facing `Play Online` UI (no server/debug jargon).
  - **Ember Pass Floating Name Tags (`22111317I`, Android 14):** Verified crisp non-overlapping 3D-projected AI name tags (`KENJI` above roof) at `48.0–59.7 fps` (`p95Ms = 20.00–22.25 ms`, `lowDetail = false`, `0 AndroidRuntime errors`). *(Live 2-device `WI-FI PLAY` mint-green friend tag, dual-car spectator stream, and 15-minute thermal soak remain pending two-phone LAN testing.)*
  - **Ember Pass M4 (`Skyline Stunt Bowl`, `22111317I`):** `COLD TotalTime: 2490 ms`; `56.7–94.2 fps` (`avgMs = 10.62–17.64 ms`, `p95Ms = 14.76–19.02 ms`, `lowDetail = false`, `0 AndroidRuntime errors`).
- **Debug APK (offline default / connected):** `android/app/build/outputs/apk/debug/app-debug.apk` (`applicationIdSuffix = ".debug"`, `21,675,392` bytes with live Cloudflare URL baked in)
- **Unsigned Release AAB:** `android/app/build/outputs/bundle/release/app-release.aab` (`11,900,275` bytes — *requires external upload keystore and upgrading SDK targets to API 36 before Play Console upload*)

### Install Debug APK on a Connected Android Phone
```powershell
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" install -r "android\app\build\outputs\apk\debug\app-debug.apk"
```

### Run Backend Typecheck, Integration Tests & Cloudflare Deploy
```powershell
cd backend
npm install
npm run typecheck
npm test
npx wrangler deploy   # Live at https://duelarena-api.hintifyme123.workers.dev
```
To test multiplayer locally across two phones with no cloud account, run `npx wrangler dev --ip 0.0.0.0 --port 8787` in `backend/` and enter `http://<YOUR-PC-LAN-IP>:8787` in the **Local Test Server** panel (shown in unconfigured `.debug` builds only; release builds enforce HTTPS/WSS only).

---

## Strict ₹0 Budget & Free Tier Guardrails

- **No ads, no in-app purchases, no UPI/payment SDKs, no real-money stakes, no analytics SDKs.** Virtual Arena Coins / Ember Credits are non-redeemable in-game rewards only.
- **Offline independence:** All eight games launch and play on first run in airplane mode with zero backend credentials.
- **Free online ceiling:** Runs within Cloudflare Workers Free (`100,000 req/day`, 5M SQL rows read/day, 100k SQL rows written/day, 13,000 GB-s/day, 5 GB storage — resets `00:00 UTC`). Based on [LOAD_TEST_REPORT.md](play-store/LOAD_TEST_REPORT.md), **SQLite writes** are the real bottleneck: safe pilot ceiling is **~250–350 realistic online matches/day** (~50–100 active daily players or ~250–350 casual players) and up to **100 concurrent players** (`MAX_CONCURRENT_MATCHES = 50`). Pause online play anytime via `ONLINE_ENABLED = "false"`. See [RELEASE_CHECKLIST.md](play-store/RELEASE_CHECKLIST.md).
