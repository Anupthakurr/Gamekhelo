# DuelArena — Native Android (Strict ₹0 Budget)

DuelArena is a native Android collection of **six classic board games** plus **Ember Pass**, an offline OpenGL ES 3.0 mountain arcade racing game, built with **Kotlin, Jetpack Compose, Material 3, OpenGL ES 3.0, Coroutines, StateFlow, ViewModel, Room, DataStore, OkHttp, and a pure Kotlin rules & physics module (`:grid-duel-core`)**. Its optional online pilot backend for the six board games runs on **Cloudflare Workers Free + SQLite-backed Durable Objects** (`new_sqlite_classes`) using the **WebSocket Hibernation API**.

> Earlier web-app scaffold files remain preserved untouched in `database/`, `docs/`, `infrastructure/`, `docker-compose.yml`, and `package.json`.

---

## 1. Cost Table (Strict ₹0 Monthly Operating Budget)

| Dependency / Service | Cost | Free Limit | Behavior on Exhaustion |
| --- | --- | --- | --- |
| Offline modes (Computer AI, Pass & Play, Local Wi-Fi Friend) | ₹0 | Unlimited (on-device) | Never affected by cloud limits or internet loss |
| Android Studio / JDK 17 / Gradle / Android SDK | ₹0 | Unlimited (local) | Runs locally on your Windows PC |
| Room & DataStore + Android Keystore | ₹0 | On-device storage | Local only |
| Cloudflare Workers Free (HTTPS + WS upgrades) | ₹0 | **100,000 requests / day** | Requests fail with error / 429 until **00:00 UTC reset**; zero overage billing |
| Cloudflare Durable Objects (SQLite backend) | ₹0 | **5 GB storage**, **5M SQL rows read / day**, **100k SQL rows written / day**, **13,000 GB-s / day** | Operations fail until **00:00 UTC reset**; DO startup blocked if daily row cap hit; zero overage billing |
| `workers.dev` HTTPS/WSS subdomain | ₹0 | Included on Free plan | Free TLS certificate included |
| Direct debug APK sideloading | ₹0 | Unlimited devices | Independent of Google Play Console |

> **Free-plan check:** Cloudflare Workers Free supports SQLite-backed Durable Objects via `new_sqlite_classes` (verified against `developers.cloudflare.com` docs). Legacy KV-backed DOs (`new_classes`) are NOT on the Free plan and are NOT used. Always verify current quotas in your Cloudflare Dashboard → *Workers & Pages → Usage*.

---

## 2. Project Layout

- `android/` — Runnable Android Studio project with checked-in Gradle 8.11.1 wrapper
  - `grid-duel-core/` — Pure Kotlin rules for all 6 board games (`grid`, `chess`, `ludo`, `checkers`, `boxes`, `snakes`), 4-tier AI, Elo, curated aliases/avatars, wire DTOs, AND deterministic `EmberEngine` fixed `1/120s` mountain racing physics + RLE personal ghost replay
  - `app/` — Native Compose UI (print-identity board suite + `ember/` OpenGL ES 3.0 3D mountain racer with depth buffer, 3 courses, Race / Time Trial + personal ghost / 2-Player handoff sprint, procedural engine audio, calibrated tilt & controller support), adaptive icon, Room, DataStore, Keystore token vault, LAN Wi-Fi/Hotspot host-guest, OkHttp HTTPS/WS client, reporting/blocking, deletion code support
- `backend/` — TypeScript Cloudflare Worker + single SQLite-backed `DuelArenaCoordinator` Durable Object supporting all 6 board games (`wrangler.toml`, `MAX_CONCURRENT_MATCHES = 50`, CSPRNG dice, per-game Elo, 60s Chess / 20s other board turn clocks; Ember Pass excluded from online)
- `shared-tests/` — `grid-duel-cases.json`, `replays.json` (6-game deterministic vectors), and `ember-fixtures.json` (15 Ember Pass racing vectors) verified by **both** Kotlin JVM tests and TypeScript/Node tests
- `play-store/` — Draft store listing, original 512×512 icon & 1024×500 feature graphic, screenshot capture plan, Data safety worksheet, data inventory, release checklist, load test report, licenses, and hostable ₹0 static `public-web/` HTML pages (`privacy-policy.html`, `delete-account.html`)

---

## 3. Windows PowerShell Commands

### A. Build & Run Tests (Offline / Android)

```powershell
$env:JAVA_HOME = "C:\Users\tanup\.local\jdk-17"
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
cd c:\Users\tanup\OneDrive\Desktop\game\android

# Run pure Kotlin rules/AI/Elo tests + Android unit tests + lint + debug APK
.\gradlew.bat :grid-duel-core:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

Debug APK output path:
```
c:\Users\tanup\OneDrive\Desktop\game\android\app\build\outputs\apk\debug\app-debug.apk
```
Unsigned local release AAB command & output path:
```powershell
.\gradlew.bat :app:bundleRelease
# Output: c:\Users\tanup\OneDrive\Desktop\game\android\app\build\outputs\bundle\release\app-release.aab
```
> **Signing distinctions (NOT signed yet — NOT upload-ready):**
> - **Debug APK (`.debug`):** Uses auto-generated Android debug key; installs alongside the Play release app with **separate** private data and guest accounts.
> - **Local test signing:** Temporary keystore for testing AAB-generated APKs via `bundletool`.
> - **Upload key:** Your private release keystore stored **outside** this repo (env vars `DUELARENA_KEYSTORE_PATH`, `DUELARENA_KEYSTORE_PASSWORD`, `DUELARENA_KEY_ALIAS`, `DUELARENA_KEY_PASSWORD` or `local.signing.properties` gitignored).
> - **Play App Signing:** Google Play holds the final distribution signing key after you enroll.
>
> **Validate AAB with `bundletool` (optional, download `bundletool-all.jar` from GitHub Releases):**
> ```powershell
> java -jar bundletool-all.jar validate --bundle="c:\Users\tanup\OneDrive\Desktop\game\android\app\build\outputs\bundle\release\app-release.aab"
> java -jar bundletool-all.jar build-apks --bundle="...\app-release.aab" --output="duelarena.apks" --mode=universal
> ```
> **Mapping file (R8):** `c:\Users\tanup\OneDrive\Desktop\game\android\app\build\outputs\mapping\release\mapping.txt` — keep privately for de-obfuscating crash reports.
>
> **Provisional `applicationId`:** Currently `com.duelarena.app` (`com.duelarena.app.debug` for debug). Confirm your permanent owner-controlled ID and upgrade `compileSdk`/`targetSdk` to **API 36** (`platforms;android-36`) before the first Google Play upload.

### B. Install Debug APK on a Connected Android Phone (No Play Console Needed)

1. Enable *Developer Options → USB Debugging* on the phone and connect via USB.
2. Run:
```powershell
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" devices
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" install -r "c:\Users\tanup\OneDrive\Desktop\game\android\app\build\outputs\apk\debug\app-debug.apk"
```

### C. Play From Two Devices (Zero Internet — Local Wi-Fi / Hotspot)

1. Put both phones on the **same Wi-Fi network** (or turn on Phone A's **Mobile Hotspot** and connect Phone B to it).
2. Open **DuelArena → Local Friend** on both phones.
3. On Phone A tap **Host Local Match**. Note the displayed **IP**, **Port**, and **one-time 6-character invite code** (or tap *Share Invite*).
4. On Phone B enter the IP, Port, and Invite Code, then tap **Connect & Join**.
   - If Android denies *Nearby devices* permission, tap *Retry Permission* or enable it in Android Settings → Apps → DuelArena → Permissions.
   - Some public/campus Wi-Fi networks enable AP/client isolation — use a phone hotspot if devices cannot reach each other.

### D. Start the Local Online Backend (Wrangler, No Cloud Account Required)

```powershell
cd c:\Users\tanup\OneDrive\Desktop\game\backend
npm install
npm test          # Runs shared JSON rules + Durable Object integration tests
npm run dev       # Starts local Wrangler dev server at http://127.0.0.1:8787
```

Build the **debug** Android APK pointing at your local Wrangler server:
```powershell
cd c:\Users\tanup\OneDrive\Desktop\game\android
# Android emulator uses 10.0.2.2; physical phones on same Wi-Fi use your PC's LAN IPv4
.\gradlew.bat :app:assembleDebug -Pduelarena.serverUrl=http://10.0.2.2:8787
```
> Debug builds allow cleartext **only** to `localhost`, `127.0.0.1`, and `10.0.2.2` (`app/src/debug/res/xml/network_security_config.xml`). Release builds strictly block cleartext HTTP/WS.

### E. Configure a Free Cloudflare Workers Endpoint (Manual Account Step — Not Auto-Deployed)

Nothing has been deployed to any external account. When you want internet play across phones:
1. Create a free Cloudflare account (no payment method should be required for Workers Free; **do not enable billing**).
2. Login and deploy from `backend/`:
   ```powershell
   cd c:\Users\tanup\OneDrive\Desktop\game\backend
   npx wrangler login
   npx wrangler deploy
   ```
   If Cloudflare asks for a paid plan or billing card during deployment, **stop** — keep offline/local builds running.
3. Rebuild your APK with the assigned free `workers.dev` HTTPS address:
   ```powershell
   cd c:\Users\tanup\OneDrive\Desktop\game\android
   .\gradlew.bat :app:assembleDebug -Pduelarena.serverUrl=https://duelarena-api.<your-subdomain>.workers.dev
   ```
4. Check quota usage anytime in Cloudflare Dashboard → *Workers & Pages → duelarena-api → Metrics / Usage* or `npx wrangler tail` (never log tokens!).
5. Emergency free-tier pause: set `ONLINE_ENABLED = "false"` in `wrangler.toml` and redeploy — clients gracefully display *"Online play is temporarily unavailable"* and offer offline modes.

---

## 4. How Server Outages Are Distinguished From Player Disconnects

- Each online player gets **one 30-second disconnect grace period per match** with remaining turn time stored in SQLite.
- Normal turn timeouts use an absolute `turn_deadline_ms` (20s per turn; 2 consecutive missed turns by that player forfeits).
- When the Durable Object `alarm()` wakes up **more than 90 seconds past the earliest pending active deadline** (`OUTAGE_LATENESS_MS = 90_000`), the server treats it as a platform/outage interruption rather than player inaction: it marks the match **`VOID_OUTAGE`**, makes **zero Elo changes**, and awards **zero coins**.
- Simultaneous unrecovered disconnects are likewise voided cleanly.

---

## 5. Security & Credentials Checklist

- Raw guest session tokens are returned only in HTTPS POST response bodies and sent in `Authorization: Bearer` headers or the first WebSocket JSON frame (`{"type":"auth","token":"..."}`) — **never** in URLs or logs.
- Backend stores only SHA-256 token verifiers in SQLite.
- Android encrypts the raw token with an **AES-256-GCM key inside `AndroidKeyStore`** before writing ciphertext to DataStore.
- Never commit signing keystores (`*.jks`, `*.keystore`), `.dev.vars`, or Cloudflare tokens to the repository.

---

## 6. Local Environment Notes (SDK Components)

- **Android Emulator & System Images:** Not installed in `C:\Users\tanup\AppData\Local\Android\Sdk` (no `emulator/` or `system-images/` folders). Verification runs directly against an attached USB physical Android 14 phone (`adb devices`) or any developer phone connected via USB Debugging.
- **Target API Level Note:** Local builds compile and target **API 35** (`android-35` installed locally). Install `platforms;android-36` and update `compileSdk` / `targetSdk` to **36** before submitting a release AAB to Google Play.
- **Android Studio GUI:** Not installed in `C:\Program Files\Android\Android Studio`, though the full CLI SDK (`android-35`, `build-tools 34.0.0 & 35.0.0`, `platform-tools`, `cmdline-tools`), JDK 17, and Gradle 8.11.1 wrapper work natively.
- **Bundletool CLI:** Not pre-installed locally; download `bundletool-all.jar` from official GitHub releases when validating or generating universal APKs from `.aab`.
