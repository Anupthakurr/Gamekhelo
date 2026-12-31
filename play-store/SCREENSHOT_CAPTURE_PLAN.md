# Phone Screenshots — Real Device Captures (Seven-Game Edition)

Captured from live USB-connected Android 14 phone (`22111317I`, `sunstone_in`, `1080×2400`) running `com.duelarena.app.debug`:

- [x] **`play-store/screenshots/six-01-picker.png`** — Earlier Arena board picker with kit `duel_wordmark`, `duel_rivals`, 6 bespoke board emblems, live `SAVED MATCH` migration badge under Grid Duel, and ink-black bottom rail.
- [x] **`play-store/screenshots/screenshot-02-match.png`** — Live Grid Duel Pass & Play match capture (Move #28).
- [x] **`play-store/screenshots/seven-02-ember-race.png`** — Live Ember Pass OpenGL ES 3.0 mountain race (Lake Asahi `0:35.775`, `200 KM/H`, corner chevron warning, autumn foliage).
- [x] **`play-store/screenshots/seven-04-home-banner.png`** — Polished Ember Pass race (`3 / 4`, `0:14.033`, `171 KM/H`, staggered rivals, refined speedometer below rear exhausts, edge-to-edge sunset panorama).
- [x] **`play-store/screenshots/seven-06-ember-live.png`** — Ember Pass crimson bridge sector (`199 KM/H`, `BOOST` held, bridge rails, skyline & 3 AI GT cars).
- [ ] **Manual Store Captures Needed Before Play Upload:** Seven-game `GamePicker` (showing the new `EMBER PASS` top banner + `"BOARD GAMES"` grid), an active Chess/Ludo board screen, and a completed match result card.

## Quick Capture Command
```powershell
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" shell screencap -p /sdcard/shot.png
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" pull /sdcard/shot.png "play-store\screenshots\shot.png"
```
