# DuelArena — Data Inventory

Prepared from the actual codebase on **2026-12-31**. Owner must re-verify after configuring the live Cloudflare account and before submitting the Google Play Data safety form.

## A. On-Device Local Data (`android/app`)

| Store | Data Stored | Purpose | Shared Off-Device? | Retention / Deletion | Access Control |
| --- | --- | --- | --- | --- | --- |
| Room DB (`duelarena.db`) | `match_history` (mode, opponent label, result, moves, Elo delta, timestamp) | Local history screen | No (excluded from Android Auto Backup) | Cleared via Settings → *Clear Local Match History* or uninstall | Private app sandbox |
| Room DB (`duelarena.db`) | `local_achievements` (5 offline milestone badges) | Local progress | No | Removed on uninstall | Private app sandbox |
| Room DB (`duelarena.db`) | `saved_offline_games` (JSON board state of unfinished match) | Resume across rotation & process death | No | Deleted when match finishes or on uninstall | Private app sandbox |
| DataStore (`duelarena_prefs`) | Display alias, sound/haptics/reduced-motion toggles, AI difficulty, board style, tutorial flag | Preferences | No (excluded from backup) | Updated in Settings or cleared on uninstall | Private app sandbox |
| DataStore (`ember_pass_prefs`) & `files/ember_ghosts/` | Ember Pass control prefs, per-course millisecond Time Trial bests + `physicsVersion`, compact RLE input ghost JSON | Racing settings & offline personal ghost | No (excluded from backup) | Cleared on app data clear / uninstall | Private app sandbox |
| DataStore + Android Keystore | AES-256-GCM encrypted online guest session token, guest ID, alias | Authenticate to optional online backend | Sent only via `Authorization: Bearer` header or first WS JSON frame over TLS | Cleared on Logout, Delete Profile, or uninstall | Encrypted by `AndroidKeyStore` key |

## B. Backend SQLite Data (`backend/` — Cloudflare Durable Object)

*Only created if the user connects to a configured backend and taps **Play Online**. Ember Pass never sends data to the backend.*

| Table | Fields | Purpose | Retention & Cleanup | Deletion Behavior |
| --- | --- | --- | --- | --- |
| `users` & `ratings` | `user_id`, curated `display_name`, `avatar_id`, optional `deletion_code_hash` (SHA-256), per-game `ratings` (`grid`, `chess`, `checkers`, `boxes`), `coins`, `wins`, `losses`, `draws`, `unlocked_cosmetics`, timestamps | Guest profile, per-game Elo, cosmetic unlocks | Kept while guest profile is active | Hard-deleted on in-app delete or deletion-code request |
| `sessions` | `verifier_hash` (SHA-256 of session token — raw token never stored), `user_id`, `expires_at_ms` | Authenticate HTTPS & WebSocket sessions | 30-day expiry; batch-purged (`LIMIT 50`) in `alarm()` | Deleted on Logout / Profile Delete |
| `queue` | `user_id`, `mode`, `game_id`, `rules_version`, `rating`, `joined_at_ms` | Matchmaking waiting line | Removed on match, cancel, or disconnect | Deleted on Profile Delete |
| `rooms` | `room_code`, `host_id`, `guest_id`, `game_id`, `rules_version`, ready flags, `expires_at_ms` | Private friend lobby | 15-minute TTL; batch-purged | Deleted on Profile Delete |
| `matches` | `match_id`, `mode`, `game_id`, `rules_version`, `turn_duration_ms`, `missed_p1`, `missed_p2`, `status`, `p1_id`, `p2_id`, `state_json`, absolute deadlines, grace flags, settlement totals | Authoritative live match & replay snapshot | Compact single row per match | Anonymized/historical outcome kept for opponent history; owner should document retention window |
| `match_actions` | `action_id`, `match_id`, `response_json` (for exact CSPRNG die retry), `created_at_ms` | Deduplicate replayed moves & dice rolls | Batch-purged after 24 hours | — |
| `history` | `user_id`, `match_id`, `game_id`, `mode`, `opponent_name`, `result`, `rating_delta`, `coins_awarded` | Match history view | Bounded to `MAX_HISTORY_PER_USER` (default 30) | Deleted on Profile Delete |
| `blocks` | `blocker_id`, `blocked_id`, `created_at_ms` | Prevent matching blocked players | While profile exists | Deleted on Profile Delete |
| `reports` | `reporter_id`, `reported_user_id`, `match_id`, fixed `reason` enum, `created_at_ms` | Player safety review (no free-text) | Operator review (**owner to define retention**) | Reporter FK removed on delete |
| `rate_limits` | `bucket_key` (e.g. `guest:<ip>`), `window_start_ms`, `count` | Abuse & free-quota protection | Batch-purged after 5 minutes | Auto-expired |
| `reward_ledger` | `idempotency_key`, `user_id`, `amount`, `reason`, `created_at_ms` | Guarantee exactly-once Arena Coin awards | Retained to prevent replay/double claims | Check owner compliance note before purging |

## C. Third-Party SDKs & Cloud Behavior (Owner Must Verify)
- **Android SDK libraries:** Jetpack Compose, Material 3, Room, DataStore, Navigation, OkHttp, kotlinx-serialization. **Zero** analytics, crash-reporting, ad, or payment SDKs.
- **Cloudflare Workers platform:** Cloudflare may process standard TLS/network metadata (such as client IP) for DDoS protection, routing, and Workers metrics. Owner must verify exact retention settings in their Cloudflare dashboard.
