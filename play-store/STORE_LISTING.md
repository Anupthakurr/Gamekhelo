# DuelArena — Google Play Store Listing Draft (Free India Release)

> Draft prepared 2026-12-31. Review and verify against the final signed release build and live backend URL before uploading to Google Play Console.

## App Name (max 30 chars)
`DuelArena: 7 Classic & Racing` (29 chars)

## Short Description (max 80 chars)
`Six two-player board games plus Ember Pass 3D mountain racing. Play offline.` (77 chars)

## Full Description
DuelArena brings **six classic two-player board games** and **Ember Pass mountain arcade racing** together in one native offline-ready Android collection.

### Ember Pass — Mountain Arcade Racing (Offline)
Take the wheel of a sculpted mountain GT across three scenic elevation courses (**Lake Asahi** 2.24 km, **Cedar Crest** 2.88 km, and **Summit Run** 3.64 km):
- **Three Local Modes:** *Race* (4 staggered cars across Rookie, Sport, and Pro difficulty), *Time Trial* (millisecond personal bests and a non-colliding personal input ghost per route), and *2 Players* (timed sprints taking turns on one device with clear handoff).
- **Controls:** Auto or manual throttle, multi-touch left/right/brake/boost/gas pedals, mirrorable layout, calibrated tilt steering with RecentRE, hardware keyboard, and standard gamepad support.

### Six Board Games (Print Identity)
Face off as the **White Fox** or **Black Raven** across six complete strategy boards:
- **Grid Duel:** 7×7 five-in-a-row strategy with time-bounded difficulty levels.
- **Chess:** Full 8×8 rules including castling, en passant, promotion, check, checkmate, stalemate, repetition, 50-move rule, and insufficient material draws.
- **Ludo:** Two-seat race with four tokens (A–D), exact finishes, safe stars, captures, extra rolls, and three-sixes limit.
- **Checkers:** Mandatory captures, chain jumps, crowning ends turn, repetition, and quiet-king draws.
- **Dots & Boxes:** 5×5 dots, 16 boxes, double-box turns, and accessible edge controls.
- **Snakes & Ladders:** 10×10 serpentine board with exact-100 finish and fair dice.

### Offline Modes (No Internet Required)
- **Play Computer:** Four on-device difficulty levels — Easy, Medium, Hard (alpha-beta minimax), and Expert (iterative deepening). Runs completely on your phone, even in airplane mode.
- **Pass & Play:** Share one phone with a friend, with clear turn indicators and alternating starters on rematch.
- **Local Friend (Wi-Fi / Hotspot):** Two phones on the same Wi-Fi network or mobile hotspot play Grid Duel directly using a short-lived, one-time invite code (when the local network permits device-to-device traffic).
- **Interactive Tutorial, History & Settings:** Learn Grid Duel tactics in two guided steps, review local match results, and toggle sound, haptics, and reduced motion.

### Optional Online Pilot Modes (Board Games Only — Internet Connection Required)
*Available when connected to the hosted free-tier backend. Capacity is intentionally limited for the small pilot and online play may pause briefly when daily free quotas are reached. Ember Pass racing is completely offline.*
- **Quick Match & Ranked Match:** Pair with another waiting player across all six board games (60-second clock for Chess, 20 seconds for others; bots are never silently substituted). Ranked Elo applies to Chess, Grid Duel, Checkers, and Dots & Boxes (dice games Ludo and Snakes & Ladders are unranked).
- **Private Rooms:** Create or join an expiring 6-character room code for any of the six board games with ready checks and mutual rematch.
- **Cosmetics & Free Tournaments:** Earn non-monetary Arena Coins from completed online matches to unlock board themes and badges. Coins cannot be purchased, transferred, or redeemed.

### Free & Privacy-Focused
- No ads, no in-app purchases, no real-money stakes, and no paid upgrades.
- No free-text chat or user-uploaded images; public leaderboards use curated aliases.
- Supports in-app reporting, blocking, and profile deletion.

## Release Notes — v1.0.0 (Draft)
- Added Ember Pass native OpenGL ES 3.0 mountain racing (3 courses, Race, Time Trial with personal ghost, and 2-Player turn sprint; offline only).
- Six complete offline & online board games: Grid Duel, Chess, Ludo, Checkers, Dots & Boxes, and Snakes & Ladders.
- Offline modes: Computer AI, Pass & Play, same-network Local Friend (Grid Duel), saved unfinished board matches per game, TalkBack labels, and reduced-motion option.
- Optional small-pilot online modes (Quick Match, Ranked per-game Elo, Private Rooms, Leaderboard, Free Tournaments, cosmetic Arena Coins) when connected to a configured free backend.
