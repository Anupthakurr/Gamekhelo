# Google Play Console Declarations — Draft Responses (2026-12-31)

> **Important:** These are drafts based strictly on the current codebase. The developer/owner **must verify** every declaration before submission and supply genuine identity, legal, and contact details. Do not treat drafts as legal advice or guaranteed approval.

## 1. App Access
- **Offline modes (Ember Pass 3D mountain racing, Play Computer across six board games, Pass & Play, Local Friend):** Fully accessible on first launch with **no login** and **no internet connection**.
- **Online pilot modes (board games only, when configured):** Uses an automatic device-bound guest profile (no email/password/SMS required). Ember Pass has no online mode.
- **Special reviewer credentials needed?** **No** (no paid walls, no OTP, no pre-seeded admin credentials required).

### Step-by-Step Reviewer Instructions — Two Devices & Racing
1. **Ember Pass (offline, no account needed):** Tap the dark **Ember Pass** banner on the Arena screen, choose **Race** / **Time Trial** / **2 Players** and one of the 3 mountain tracks, then tap **Start Race**.
2. **Offline Local Friend test (no backend needed):**
   - Phone A: Choose **Grid Duel → Play a Friend → Local Wi-Fi / Hotspot** → tap **Host Local Match**. Note IP, Port, and 6-character invite code.
   - Phone B: Choose **Grid Duel → Play a Friend → Local Wi-Fi / Hotspot** → enter IP, Port, and invite code → tap **Connect & Join**.
3. **Online Private Room test (requires configured backend URL, supports all 6 board games):**
   - Phone A & Phone B: Open **Play Online** (guest profiles auto-create using curated aliases) and select the same board game (e.g., Grid Duel or Chess).
   - Phone A: Tap **Create 6-Char Room**.
   - Phone B: Enter the 6-character code → tap **Join Room**.
   - Both phones tap **Ready** → match begins automatically with a 60-second clock for Chess or 20-second clock for other board games.

## 2. Ads Declaration
- **Contains ads?** **No.** (No ad SDKs are included in `android/app/build.gradle.kts`.)

## 3. Content Rating (IARC Questionnaire — Owner Must Submit)
- Category: Game (Board / Abstract Strategy)
- Violence / Gore / Fear / Sexual content / Profanity: **No**
- Gambling / Real-money gaming / Loot boxes / Paid items: **No** (Arena Coins are strictly free, non-purchasable, non-transferable, non-redeemable cosmetics only.)
- User interaction: Optional online turn-based matching with curated aliases only (no free-text chat, no voice, no user uploads). Includes report and block controls.
- *Owner must complete the official IARC questionnaire in Play Console.*

## 4. Target Audience & Content
- **[OWNER TO DECIDE]** Do not assume or fabricate the target age band. Select appropriate age groups in Play Console carefully (note: if targeting under 13, Google Play Families Policy requirements apply).

## 5. Country-Specific Gaming Requirements (India)
- Recheck official Google Play policy for India (`https://support.google.com/googleplay/android-developer/answer/6223646`) and current Indian gaming regulations before launch.
- This build contains **no real-money entry fees, no wagering, no pooled stakes, no cash prizes, no UPI/payment SDKs, no withdrawals, no ads, and no remote switches to enable money features**.

## 6. Data Safety Worksheet (Draft from Final Code)

*Never assume guest login means "no data collected." Verify live Cloudflare logging/retention settings before submitting.*

| Data Type | Collected? | Shared? | Purpose | Ephemeral / Deletion |
| --- | --- | --- | --- | --- |
| User IDs (device-bound random guest ID & curated alias) | Yes (only if user enters Online Pilot) | No third-party sharing | App functionality, matchmaking, leaderboard | Deleted via in-app **Delete Profile** or outside-app **Deletion Code** |
| App activity / Game history & Elo rating | Yes (online matches only; offline stays on device) | Public leaderboard shows curated alias + Elo + wins only | App functionality, rankings | Bounded to 30 recent matches/user; deleted with profile |
| Crash / error logs & third-party analytics | No analytics SDKs bundled | No | — | Cloudflare platform logs/rate-limit buckets may briefly process IP per Cloudflare policy (**owner must verify Cloudflare dashboard settings**) |
| Approximate IP address | Transiently processed for rate-limiting (`CF-Connecting-IP` hashed/bucketed for 60s window in SQLite `rate_limits`) | No | Fraud/abuse prevention (rate limiting) | Auto-purged by batched cleanup alarm after 5 minutes |
| Photos / Audio / Contacts / Location / Financial info | **No** | No | — | Not requested or collected |

- **Data encrypted in transit?** **Yes** in release builds (HTTPS/WSS enforced; cleartext blocked via `network_security_config.xml`). Local Friend Wi-Fi runs peer-to-peer on a trusted local LAN only.
- **Can users request data deletion?** **Yes** — both in-app (**Play Online → Delete Profile**) and outside-app via the hosted deletion page using the optional saved SHA-256-verified deletion code.
