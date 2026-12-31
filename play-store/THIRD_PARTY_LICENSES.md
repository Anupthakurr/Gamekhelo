# Third-Party Licenses & Original Assets

## Original Assets & Bundled Fonts
All DuelArena adaptive launcher icon XMLs, print vector chrome, bespoke board game emblems (`arena_*.xml`), procedural OpenGL ES 3.0 foliage/car geometry, `icon-512x512.png`, `feature-graphic-1024x500.png`, board glyphs, and synthesized audio effects (board SFX + procedural engine/tyre synthesis) are original or owner-supplied kit assets from `DuelArena_Seven_Games_Kit`. The Fox vs Raven woodblock illustration (`duel_rivals.png`), `ember_gt.png`, and `ember_horizon.png` were provided by the project owner for this app.

Bundled local typefaces from `DuelArena_Seven_Games_Kit` (full OFL license texts under `play-store/licenses/`):
- **Barlow Condensed Bold** (`res/font/duel_condensed.ttf`) — SIL Open Font License 1.1 (`barlow-condensed-OFL.txt`)
- **DM Sans Regular & Bold** (`res/font/duel_text.ttf`, `res/font/duel_bold.ttf`) — SIL Open Font License 1.1 (`dm-sans-OFL.txt`)

## Runtime & Build Dependencies
| Library | License |
| --- | --- |
| Kotlin Standard Library, Coroutines, Serialization | Apache License 2.0 |
| AndroidX Core, Lifecycle, Activity, Navigation, Room, DataStore | Apache License 2.0 |
| Jetpack Compose & Material 3 | Apache License 2.0 |
| OkHttp (`com.squareup.okhttp3:okhttp`) | Apache License 2.0 |
| Cloudflare Workers Types & Wrangler (dev/server only) | Apache License 2.0 / MIT |
| Vitest (server tests only) | MIT License |
| JUnit 4 (tests only) | Eclipse Public License 1.0 |
