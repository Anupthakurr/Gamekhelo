# DuelArena — Google Play Release Checklist

**Prepared:** 2026-12-31
**Operating budget:** ₹0 / month (Cloudflare Workers Free + SQLite Durable Objects + static free HTML pages)
**One-time Google Play Console fee:** Separate from monthly operating cost — verify current fee directly at registration (owner decides when to pay/register).

---

## Status Overview
- [x] Offline modes built for all 7 games (`grid`, `chess`, `ludo`, `checkers`, `boxes`, `snakes`, plus OpenGL ES 3.0 `ember` mountain racing)
- [x] Pure Kotlin rules + Ember physics module (`:grid-duel-core`) & shared JSON test vectors (`replays.json` & `ember-fixtures.json`) verified across Kotlin and TypeScript
- [x] Cloudflare Workers Free SQLite Durable Object backend (`new_sqlite_classes`, Hibernation API, 6-game adapter, durable alarms, outage voiding, admission cap)
- [x] Debug APK (`applicationIdSuffix = ".debug"`) & unsigned local release AAB build configured
- [x] Zero ads, zero payment SDKs, zero wallet simulator, zero free-text chat
- [ ] **Owner Action:** Confirm final permanent `applicationId` (currently provisional `com.duelarena.app`)
- [ ] **Owner Action:** Install Android SDK Platform **API 36 (`platforms;android-36`)** and bump `compileSdk`/`targetSdk` to **36** (mandatory requirement for new Google Play mobile apps submitted after **August 31, 2026**)
- [ ] **Owner Action:** Generate private upload keystore outside this repo, configure Play App Signing, and build signed release AAB
- [ ] **Owner Action:** Capture 4 genuine phone screenshots (see `SCREENSHOT_CAPTURE_PLAN.md`)
- [ ] **Owner Action:** Add genuine support email & host `public-web/privacy-policy.html` + `delete-account.html` at free HTTPS URLs (e.g. Cloudflare Pages / GitHub Pages), then pass URLs via `-Pduelarena.privacyUrl=...` and `-Pduelarena.deleteAccountUrl=...`
- [ ] **Owner Action:** Deploy Cloudflare backend (`wrangler deploy`) only if Free plan requires zero billing; otherwise ship offline-only release variant with `-Pduelarena.serverUrl=`
- [ ] **Owner Action:** Verify Play Console registration, developer contact, identity/device verification, India gaming compliance, and Data safety form

---

## Closed Test Plan (Check Current Account Requirements)

Before starting a production rollout, **verify the exact closed-testing requirements for your Google Play Console account type** directly on the official Play Console Help page (`https://support.google.com/googleplay/android-developer/answer/14151465`) — personal developer accounts created after Nov 2023 currently require a closed test with opted-in testers over a mandatory day window before production access, whereas organization accounts have different verification/testing rules. Direct APK sideloading does **not** count toward Play closed-test eligibility.

### Suggested Test Scenarios for Testers
1. **First launch in airplane mode:** Verify Computer Play (Easy/Medium/Hard/Expert) and Pass & Play work immediately with zero network errors.
2. **Rotation & process death:** Start a match, make 3 moves, rotate phone and force-close/reopen; verify *Resume Saved Offline Match* restores the exact board.
3. **Restart while AI thinks:** Start Expert mode, trigger AI turn, immediately tap Restart/Back; verify no ghost move appears.
4. **Local Friend Wi-Fi / Hotspot:** Pair two phones on same Wi-Fi and hotspot; verify wrong invite code fails cleanly and permission denial shows retry instructions.
5. **Online Quick Match, Ranked, Private Room (if backend deployed):** Complete matches, cancel queue, verify reconnect after toggling Wi-Fi ↔ mobile data, verify Report/Block.
6. **Older / compact phones & large font (200%):** Check TalkBack labels, reduced motion, and confirm no overlapping/clipped buttons.
7. **Profile deletion:** Generate a Deletion Code, delete profile, confirm guest access is revoked immediately.

### Tester Feedback Log Template
| Date | Tester Alias | Device / Android Version | Mode | Issue / Observation | Severity | Status / Fix Commit |
| --- | --- | --- | --- | --- | --- | --- |
| YYYY-MM-DD | Tester-01 | e.g. Redmi Note 11 / Android 13 | Offline AI | | Low/Med/High | Open / Fixed |

---

## Official References (Recheck Before Upload)
- Registration and verification: https://support.google.com/googleplay/android-developer/answer/6112435
- Testing for new personal accounts: https://support.google.com/googleplay/android-developer/answer/14151465
- App bundles and signing: https://developer.android.com/guide/app-bundle
- Play App Signing: https://developer.android.com/studio/publish/app-signing
- Target API level: https://developer.android.com/google/play/requirements/target-sdk
- User data and deletion: https://support.google.com/googleplay/android-developer/answer/10144311
- Store assets: https://support.google.com/googleplay/android-developer/answer/9866151
- Country-specific rules: https://support.google.com/googleplay/android-developer/answer/6223646
- Cloudflare Workers limits: https://developers.cloudflare.com/workers/platform/limits/
- Durable Objects pricing & free tier: https://developers.cloudflare.com/durable-objects/platform/pricing/
