# Local Backend Load Estimate Report

**Measured:** 2026-12-31
**Tool:** `backend/tests/load-estimate.mjs` (bundled via `esbuild` and executed against `DuelArenaCoordinator` using Node.js 22 `node:sqlite` in-memory SQLite).
> *Note:* Local measurements exclude Cloudflare network TLS overhead and SQLite secondary-index write amplification (assume a conservative **2× write multiplier** on Cloudflare Durable Objects).

## Raw Measured Output (20 Full Ranked Matches, 2 New Guest Accounts Each)

```json
{
  "matchesSimulated": 20,
  "elapsedMs": 909.6,
  "perMatch": {
    "approxWsMessagesIn": 13,
    "approxRowsRead": 165,
    "approxRowsWritten": 75,
    "avgBytesPerMatchWithNewUsers": 11264
  },
  "dailyBudgetEstimateAt100Matches": {
    "requests": 1700,
    "rowsRead": 16500,
    "rowsWritten": 7410,
    "storageMBAt1000Matches": 10.74
  }
}
```

## Headroom vs Cloudflare Workers Free Plan

| Metric | Free Daily / Total Limit | Est. @ 100 Short Matches/Day | Conservative Est. @ 100 Long (25-move) Matches/Day (2× index writes) |
| --- | --- | --- | --- |
| Requests (HTTP + WS messages) | 100,000 / day | ~1,700 (1.7%) | ~3,500 (3.5%) |
| SQLite Rows Read | 5,000,000 / day* | ~16,500 (0.33%) | ~44,000 (0.88%) |
| SQLite Rows Written | 100,000 / day | ~7,410 (7.41%) | ~29,000 (29%) |
| SQLite Storage | 5 GB account total | ~10.74 MB / 1,000 matches | Bounded by `MAX_HISTORY_PER_USER=30` & alarm cleanup |

\* *Verify current Cloudflare Free limits in your dashboard before launch (`https://developers.cloudflare.com/workers/platform/limits/` and `https://developers.cloudflare.com/durable-objects/platform/pricing/`). Note that third-party summaries occasionally confuse D1/DO daily read figures; plan conservatively against 5M rows read/day and 100k rows written/day.*

## Pilot Capacity Safeguards Enabled
- **`MAX_CONCURRENT_MATCHES = 50`** admission cap in `backend/wrangler.toml` reserves headroom for active games before admitting new queues/rooms.
- **`ONLINE_ENABLED = "false"`** emergency kill switch immediately returns HTTP 503 (`Online play is temporarily unavailable`) so clients seamlessly fall back to offline modes.
- **No per-second timer broadcasts or polling:** Turn countdowns run locally on clients from absolute server deadlines, waking the Durable Object only on moves or a single scheduled `alarm()`.
- **Estimated safe pilot ceiling:** ~**250–350 realistic online matches/day** on a single Free Durable Object before approaching the 100k daily SQLite write cap. Never advertise unlimited capacity.
