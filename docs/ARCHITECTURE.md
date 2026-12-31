# DuelArena — Architecture Overview

## 1. System Topology

DuelArena is a modular, monorepo-based, real-time multiplayer gaming platform designed for mobile-first web (PWA) with a clean REST + Socket.IO contract ready for future native Android and iOS clients.

```
duel-arena/ (workspace root)
├── apps/
│   ├── web/              # Mobile-first React 19 + Vite + Tailwind + Framer Motion PWA
│   ├── server/           # Authoritative Node.js + Express + Socket.IO + Prisma + Redis API
│   └── admin/            # Protected Admin Dashboard React + Vite app
├── packages/
│   ├── shared-types/     # Canonical TypeScript interfaces, enums, Socket.IO event map, constants
│   ├── game-engine/      # Pure UI-independent modular GameModule & GameRegistry + Grid Duel
│   ├── computer-ai/      # Pure AI opponents (Easy, Medium, Hard, Expert) + hint generator
│   ├── validation/       # Shared Zod validation schemas for REST & Socket.IO payloads
│   └── ui/               # Design tokens, Tailwind preset, shared UI primitives
├── database/
│   ├── prisma/           # Prisma PostgreSQL schema & config
│   ├── migrations/       # Versioned SQL migrations
│   └── seeds/            # Idempotent development seed script
├── dev-tools/
│   └── wallet-simulator/ # ISOLATED dev-only wallet UX simulator (excluded from prod builds)
├── infrastructure/
│   └── docker/           # Multi-stage Dockerfiles & Nginx configs for web/admin
├── tests/
│   ├── unit/             # Game engine, AI, Elo, validation unit tests
│   ├── integration/      # Auth, REST API, Socket.IO multiplayer, rewards, payments, security
│   ├── e2e/              # Playwright browser & responsive design tests
│   └── security/         # Production build exclusion tests for wallet-simulator
└── docs/                 # Architecture, API reference, Windows setup, Deployment, Checklist
```

## 2. Authoritative Multiplayer Architecture

```mermaid
flowchart LR
    Web["apps/web (PWA)"] <-->|"REST + Cookies + CSRF"| Server["apps/server (Express)"]
    Web <-->|"Socket.IO (Auth Cookie)"| Server
    Admin["apps/admin"] <-->|"REST (RBAC Admin)"| Server
    Server <-->|"Prisma ORM (ACID Tx)"| PG["PostgreSQL 16"]
    Server <-->|"Queues, Active State, Pub/Sub"| Redis["Redis 7"]
    Server --> Engine["packages/game-engine"]
    Web --> Engine
    Web --> AI["packages/computer-ai (Web Worker)"]
```

- **Server Authority**: Every online move, turn timer expiration, reconnection, forfeit, winner calculation, Elo rating change, and Arena Coin reward is computed and persisted exclusively by `apps/server`. Client-sent winners, scores, ratings, or reward amounts are never accepted.
- **Anti-Duplicate & Ordering Guarantees**: Every `game:move` carries a unique `actionId` (deduplicated via `GameMove.actionId` unique constraint and in-memory/Redis tracking) and an expected `stateVersion`. Stale or replayed actions are rejected with an explicit acknowledgement error.
- **Modular Game Engine**: Games implement `GameModule<TState, TMove, TConfig>` and register in `GameRegistry`. Adding Connect Four, Checkers, or Chess only requires adding a module in `packages/game-engine`, an optional AI in `packages/computer-ai`, and a board renderer in `apps/web`.
- **Disconnection & Recovery**: Disconnects trigger a 30-second reconnection window without resetting turn timers. Repeated disconnects cannot extend timers. Active states are snapshotted to Redis + `MatchSnapshot` in PostgreSQL so server restarts can recover or fairly cancel unrecoverable matches without corrupting Elo or coins.

## 3. Data & Economy Isolation

1. **Standard Gameplay**: 100% free (computer, quick match, ranked, private rooms, free tournaments). Guests can play Grid Duel vs Computer without creating an account.
2. **Arena Coins**: Non-monetary virtual currency stored in `RewardBalance` + append-only `RewardTransaction` ledger with unique `idempotencyKey`. Earned via gameplay, achievements, daily challenges, tutorials, and tournaments; spent strictly on cosmetics. Never purchasable, transferable, or withdrawable.
3. **Optional Premium Membership (UPI)**: Isolated `PaymentOrder` + `PaymentEvent` tables supporting gateway test mode and Razorpay-compatible HMAC-SHA256 webhook verification. Grants cosmetic/UX benefits only — zero competitive advantages, wagering, or prizes.
4. **Developer-Only Wallet Simulator**: Lives exclusively under `dev-tools/wallet-simulator/`. Uses mock in-memory data only, never imports production DB/payment clients, never connects to any real bank/UPI service, and is completely excluded from production Docker images and Vite production bundles (verified by automated tests).

## 4. Security Architecture

- **Password Hashing**: Argon2id (`memoryCost: 65536`, `timeCost: 3`, `parallelism: 4`).
- **Sessions**: Cryptographically random 32-byte tokens stored in `HttpOnly`, `SameSite=Lax`, `Secure` (in HTTPS/prod) cookies. Only SHA-256 token hashes are stored in PostgreSQL `Session` rows.
- **CSRF**: Double-submit cookie (`duelarena_csrf`) validated against `x-csrf-token` header on all state-mutating REST requests, plus strict `Origin` checking.
- **RBAC**: `AdminUser` verification on every `/api/admin/*` route; every admin mutation writes an immutable `AuditLog` entry.
- **Anti-Farming**: Ranked Elo detects repeated same-opponent win trading inside a rolling window, enforces account eligibility, and limits coin farming.
- **Rate Limiting**: Tiered rate limiters across global API, auth endpoints, matchmaking joins, private room creation, payments, and admin routes.
