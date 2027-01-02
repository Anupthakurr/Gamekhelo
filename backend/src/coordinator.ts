import {
  ARENA_GAME_META,
  ArenaEngineState,
  ArenaGameId,
  EmberOnlineState,
  ONLINE_GAME_META,
  OnlineGameId,
  applyServerAction,
  createArenaGame,
  createEmberOnlineState,
  isArenaGameId,
  isOnlineGameId,
} from './arenaAdapter';
import {
  DISCONNECT_GRACE_MS,
  ROOM_TTL_MS,
  OUTAGE_LATENESS_MS,
  REWARD_POLICY,
  PlayerMark,
} from './rules';
import { computeElo, DEFAULT_RATING, tierFromRating } from './elo';
import { constantTimeEqual, generateRoomCode, generateSessionToken, generateShortId, sha256Hex } from './crypto';
import { COSMETIC_CATALOG, CURATED_ALIASES, CURATED_AVATARS, REPORT_REASONS, SCHEMA_STATEMENTS } from './schema';

export interface Env {
  COORDINATOR: DurableObjectNamespace;
  ONLINE_ENABLED?: string;
  MAX_HISTORY_PER_USER?: string;
  MAX_CONCURRENT_MATCHES?: string;
}

interface SqlExec {
  exec<T = Record<string, unknown>>(query: string, ...bindings: unknown[]): {
    toArray(): T[];
    one(): T;
    rowsWritten?: number;
  };
}

interface UserRow {
  user_id: string;
  display_name: string;
  avatar_id?: string;
  avatar_data?: string | null;
  deletion_code_hash?: string | null;
  rating: number;
  coins: number;
  wins: number;
  losses: number;
  draws: number;
  unlocked_cosmetics: string;
  equipped_board_style: string;
}

interface MatchRow {
  match_id: string;
  mode: string;
  game_id: string;
  rules_version: number;
  turn_duration_ms: number;
  first_seat: number;
  missed_p1: number;
  missed_p2: number;
  status: string;
  winner_seat: number | null;
  end_reason: string | null;
  room_code: string | null;
  p1_id: string;
  p2_id: string;
  state_json: string;
  turn_deadline_ms: number | null;
  p1_disconnected_until_ms: number | null;
  p2_disconnected_until_ms: number | null;
  p1_grace_used: number;
  p2_grace_used: number;
  remaining_turn_ms_p1: number | null;
  remaining_turn_ms_p2: number | null;
  rematch_p1: number;
  rematch_p2: number;
  rating_delta_p1: number;
  rating_delta_p2: number;
  coins_p1: number;
  coins_p2: number;
  rewards_settled: number;
  updated_at_ms: number;
}

interface RoomRow {
  room_code: string;
  host_id: string;
  guest_id: string | null;
  game_id: string;
  rules_version: number;
  options_json?: string | null;
  host_ready: number;
  guest_ready: number;
  active_match_id: string | null;
  expires_at_ms: number;
}

interface WsAttachment {
  connId: string;
  userId: string | null;
  spectateMatchId?: string | null;
  activeEmberMatchId?: string | null;
  activeEmberOppId?: string | null;
  activeEmberName?: string | null;
}

interface WsIncoming {
  type?: string;
  token?: string;
  mode?: string;
  gameId?: string;
  rulesVersion?: number;
  roomCode?: string;
  matchId?: string;
  expectedVersion?: number;
  actionId?: string;
  row?: number;
  col?: number;
  action?: Record<string, unknown>;
  ready?: boolean;
  emberTrack?: number;
  emberCarCount?: number;
  emberLevel?: number;
  coopRelay?: boolean;
  finishMillis?: number;
  topSpeedKmh?: number;
  sabotageKind?: string;
  targetUserId?: string;
  inviteId?: string;
  carId?: string;
  s?: number;
  x?: number;
  v?: number;
  yaw?: number;
  roll?: number;
  steer?: number;
  jumpY?: number;
  brake?: boolean;
  boost?: boolean;
}

const SESSION_TTL_MS = 30 * 24 * 60 * 60 * 1000;
const INVITE_TTL_MS = 2 * 60 * 1000;
const CLEANUP_INTERVAL_MS = 5 * 60 * 1000;

/**
 * Single SQLite-backed Durable Object coordinator for the DuelArena ₹0 pilot.
 * Uses the WebSocket Hibernation API — zero reliance on volatile in-memory state across hibernation.
 * Exposes `new_sqlite_classes = ["DuelArenaCoordinator"]` in wrangler.toml.
 */
export class DuelArenaCoordinator {
  private readonly ctx: DurableObjectState;
  private readonly env: Env;
  private readonly sql: SqlExec;
  private initialized = false;

  constructor(ctx: DurableObjectState, env: Env) {
    this.ctx = ctx;
    this.env = env;
    this.sql = (ctx.storage as unknown as { sql: SqlExec }).sql;
  }

  private ensureInitialized(): void {
    if (this.initialized) return;
    for (const stmt of SCHEMA_STATEMENTS) {
      this.sql.exec(stmt);
    }
    // Safe additive migrations in case an existing pilot DO SQLite instance upgrades in-place
    const optionalAlters = [
      `ALTER TABLE queue ADD COLUMN game_id TEXT NOT NULL DEFAULT 'grid'`,
      `ALTER TABLE queue ADD COLUMN rules_version INTEGER NOT NULL DEFAULT 1`,
      `ALTER TABLE queue ADD COLUMN options_json TEXT`,
      `ALTER TABLE rooms ADD COLUMN game_id TEXT NOT NULL DEFAULT 'grid'`,
      `ALTER TABLE rooms ADD COLUMN rules_version INTEGER NOT NULL DEFAULT 1`,
      `ALTER TABLE rooms ADD COLUMN options_json TEXT`,
      `ALTER TABLE matches ADD COLUMN game_id TEXT NOT NULL DEFAULT 'grid'`,
      `ALTER TABLE matches ADD COLUMN rules_version INTEGER NOT NULL DEFAULT 1`,
      `ALTER TABLE matches ADD COLUMN turn_duration_ms INTEGER NOT NULL DEFAULT 20000`,
      `ALTER TABLE matches ADD COLUMN first_seat INTEGER NOT NULL DEFAULT 0`,
      `ALTER TABLE matches ADD COLUMN missed_p1 INTEGER NOT NULL DEFAULT 0`,
      `ALTER TABLE matches ADD COLUMN missed_p2 INTEGER NOT NULL DEFAULT 0`,
      `ALTER TABLE matches ADD COLUMN status TEXT NOT NULL DEFAULT 'IN_PROGRESS'`,
      `ALTER TABLE matches ADD COLUMN winner_seat INTEGER`,
      `ALTER TABLE matches ADD COLUMN end_reason TEXT`,
      `ALTER TABLE match_actions ADD COLUMN response_json TEXT`,
      `ALTER TABLE history ADD COLUMN game_id TEXT NOT NULL DEFAULT 'grid'`,
      `ALTER TABLE users ADD COLUMN avatar_data TEXT`,
    ];
    for (const alter of optionalAlters) {
      try {
        this.sql.exec(alter);
      } catch {
        // Column already exists
      }
    }
    // Seed one free pilot tournament idempotently + Season clubs
    const seedNow = Date.now();
    this.sql.exec(
      `INSERT OR IGNORE INTO tournaments (id, title, status, max_players, badge_reward, winner_name, created_at_ms)
       VALUES ('pilot_cup_1', 'Weekend Free Cup', 'OPEN', 4, 'Pilot Champion', NULL, ?)`,
      seedNow,
    );
    this.sql.exec(
      `INSERT OR IGNORE INTO clubs (id, name, tag, motto, created_at_ms)
       VALUES ('fox_apex', 'Apex Foxes', 'FOX', 'Precision Apex & Fast Clean Laps', ?),
              ('ghat_runners', 'Ghat Runners 4x4', 'GHAT', 'Monsoon Hairpins & Thar Endurance', ?),
              ('raven_tactics', 'Raven Tacticians', 'RAVN', 'Grandmaster Boards & Strategy', ?)`,
      seedNow, seedNow, seedNow,
    );
    this.initialized = true;
  }

  private resolveGameSelection(rawGameId?: unknown, rawVersion?: unknown): { ok: true; gameId: OnlineGameId; rulesVersion: number } | { ok: false; code: string; message: string } {
    const gameIdRaw = rawGameId === undefined || rawGameId === null || rawGameId === '' ? 'grid' : rawGameId;
    if (!isOnlineGameId(gameIdRaw)) {
      return { ok: false, code: 'BAD_GAME', message: 'Selected game is not eligible for online play.' };
    }
    const meta = ONLINE_GAME_META[gameIdRaw];
    if (rawVersion !== undefined && rawVersion !== null) {
      if (typeof rawVersion !== 'number' || rawVersion !== meta.rulesVersion) {
        return { ok: false, code: 'RULES_VERSION_MISMATCH', message: 'Update your app to match server rules version.' };
      }
    }
    return { ok: true, gameId: gameIdRaw, rulesVersion: meta.rulesVersion };
  }

  private getGameStats(userId: string, gameId: OnlineGameId): { rating: number; wins: number; losses: number; draws: number } {
    const rows = this.sql.exec<{ rating: number; wins: number; losses: number; draws: number }>(
      `SELECT rating, wins, losses, draws FROM ratings WHERE user_id = ? AND game_id = ?`,
      userId,
      gameId,
    ).toArray();
    if (rows.length > 0) return rows[0];
    return { rating: DEFAULT_RATING, wins: 0, losses: 0, draws: 0 };
  }

  private buildLobbyStatus(excludeWs?: WebSocket): {
    waitingByGame: Record<string, number>;
    onlinePlayers: number;
    seasonName: string;
    crossplayEnabled: boolean;
  } {
    const waitingByGame: Record<string, number> = {
      grid: 0, chess: 0, ludo: 0, checkers: 0, boxes: 0, snakes: 0, ember: 0,
    };
    const qRows = this.sql.exec<{ game_id: string; cnt: number }>(
      `SELECT game_id, COUNT(*) AS cnt FROM queue GROUP BY game_id`,
    ).toArray();
    for (const r of qRows) {
      if (r.game_id in waitingByGame) waitingByGame[r.game_id] = r.cnt;
    }
    const connected = this.getOnlineUserIdSet(excludeWs);
    return {
      waitingByGame,
      onlinePlayers: connected.size,
      seasonName: 'Season 1 · Monsoon Sprint',
      crossplayEnabled: true,
    };
  }

  private broadcastLobbyStatus(excludeWs?: WebSocket): void {
    const summary = this.buildLobbyStatus(excludeWs);
    const payload = { type: 'lobby_status', ...summary };
    for (const ws of this.ctx.getWebSockets()) {
      if (ws === excludeWs) continue;
      const att = ws.deserializeAttachment() as WsAttachment | null;
      if (att?.userId) this.sendWs(ws, payload);
    }
  }

  private now(): number {
    return Date.now();
  }

  private maxHistory(): number {
    const parsed = Number(this.env.MAX_HISTORY_PER_USER ?? '30');
    return Number.isFinite(parsed) && parsed > 0 ? Math.min(parsed, 100) : 30;
  }

  private jsonResponse(body: unknown, status = 200): Response {
    return new Response(JSON.stringify(body), {
      status,
      headers: {
        'Content-Type': 'application/json; charset=utf-8',
        'Cache-Control': 'no-store',
      },
    });
  }

  private checkRateLimit(bucket: string, limit: number, windowMs: number): boolean {
    const now = this.now();
    const rows = this.sql.exec<{ window_start_ms: number; count: number }>(
      `SELECT window_start_ms, count FROM rate_limits WHERE bucket_key = ?`,
      bucket,
    ).toArray();
    if (rows.length === 0 || now - rows[0].window_start_ms >= windowMs) {
      this.sql.exec(
        `INSERT OR REPLACE INTO rate_limits (bucket_key, window_start_ms, count) VALUES (?, ?, 1)`,
        bucket,
        now,
      );
      return true;
    }
    if (rows[0].count >= limit) return false;
    this.sql.exec(
      `UPDATE rate_limits SET count = count + 1 WHERE bucket_key = ?`,
      bucket,
    );
    return true;
  }

  private async authenticateRequest(request: Request): Promise<UserRow | null> {
    const header = request.headers.get('Authorization') ?? '';
    if (!header.startsWith('Bearer ')) return null;
    const raw = header.slice(7).trim();
    if (raw.length < 20) return null;
    return this.verifySessionToken(raw);
  }

  private async verifySessionToken(rawToken: string): Promise<UserRow | null> {
    if (!rawToken || rawToken.length < 20) return null;
    const hash = await sha256Hex(rawToken);
    const now = this.now();
    const sessions = this.sql.exec<{ user_id: string; verifier_hash: string; expires_at_ms: number }>(
      `SELECT user_id, verifier_hash, expires_at_ms FROM sessions WHERE verifier_hash = ?`,
      hash,
    ).toArray();
    if (sessions.length === 0) return null;
    const s = sessions[0];
    if (!constantTimeEqual(s.verifier_hash, hash) || s.expires_at_ms < now) {
      this.sql.exec(`DELETE FROM sessions WHERE verifier_hash = ?`, hash);
      return null;
    }
    const users = this.sql.exec<UserRow>(`SELECT * FROM users WHERE user_id = ?`, s.user_id).toArray();
    return users[0] ?? null;
  }

  private sanitizeName(raw: unknown): string {
    if (typeof raw === 'string') {
      const cleaned = raw
        .replace(/[^a-zA-Z0-9 _.-]/g, '')
        .replace(/\s+/g, ' ')
        .trim()
        .slice(0, 18);
      if (cleaned.length >= 2) return cleaned;
    }
    const buf = new Uint8Array(1);
    crypto.getRandomValues(buf);
    return CURATED_ALIASES[buf[0] % CURATED_ALIASES.length];
  }

  private sanitizeAvatarData(raw: unknown): string | null | undefined {
    if (raw === undefined) return undefined;
    if (raw === null || raw === '') return null;
    if (typeof raw !== 'string') return undefined;
    const trimmed = raw.trim();
    if (trimmed.length > 18_000) return undefined;
    if (!/^data:image\/(jpeg|png);base64,[A-Za-z0-9+/=]+$/.test(trimmed)) return undefined;
    return trimmed;
  }

  private sanitizeAvatar(raw: unknown): string {
    if (typeof raw === 'string' && CURATED_AVATARS.includes(raw.trim())) return raw.trim();
    return 'ring';
  }

  private maxConcurrentMatches(): number {
    const parsed = Number(this.env.MAX_CONCURRENT_MATCHES ?? '50');
    return Number.isFinite(parsed) && parsed > 0 ? parsed : 50;
  }

  private countActiveMatches(): number {
    const row = this.sql.exec<{ cnt: number }>(
      `SELECT COUNT(*) AS cnt FROM matches WHERE rewards_settled = 0`,
    ).one();
    return row?.cnt ?? 0;
  }

  private purgeUserData(userId: string): void {
    this.sql.exec(`DELETE FROM queue WHERE user_id = ?`, userId);
    this.sql.exec(`DELETE FROM sessions WHERE user_id = ?`, userId);
    this.sql.exec(`DELETE FROM rooms WHERE host_id = ? OR guest_id = ?`, userId, userId);
    this.sql.exec(`DELETE FROM history WHERE user_id = ?`, userId);
    this.sql.exec(`DELETE FROM blocks WHERE blocker_id = ? OR blocked_id = ?`, userId, userId);
    this.sql.exec(`DELETE FROM reports WHERE reporter_id = ?`, userId);
    this.sql.exec(`DELETE FROM tournament_entries WHERE user_id = ?`, userId);
    this.sql.exec(`DELETE FROM club_members WHERE user_id = ?`, userId);
    this.sql.exec(`DELETE FROM totd_entries WHERE user_id = ?`, userId);
    this.sql.exec(`DELETE FROM liveries WHERE creator_user_id = ?`, userId);
    this.sql.exec(`DELETE FROM livery_uses WHERE user_id = ?`, userId);
    this.sql.exec(`DELETE FROM follows WHERE follower_id = ? OR followed_id = ?`, userId, userId);
    this.sql.exec(`DELETE FROM match_invites WHERE from_user_id = ? OR to_user_id = ?`, userId, userId);
    this.sql.exec(`DELETE FROM users WHERE user_id = ?`, userId);
  }

  private todayUtcDateKey(): string {
    return new Date(this.now()).toISOString().slice(0, 10);
  }

  private buildTotdStatus(dateKey: string, userId: string | null) {
    const mine = userId
      ? this.sql.exec<{ attempts: number; best_time_ms: number }>(
          `SELECT attempts, best_time_ms FROM totd_entries WHERE date_key = ? AND user_id = ?`,
          dateKey, userId,
        ).toArray()[0]
      : undefined;
    const rows = this.sql.exec<{ user_id: string; display_name: string; best_time_ms: number; car_id: string }>(
      `SELECT t.user_id, u.display_name, t.best_time_ms, t.car_id
       FROM totd_entries t
       JOIN users u ON u.user_id = t.user_id
       WHERE t.date_key = ?
       ORDER BY t.best_time_ms ASC
       LIMIT 25`,
      dateKey,
    ).toArray();
    return {
      dateKey,
      maxAttempts: 3,
      myAttempts: mine?.attempts ?? 0,
      myBestMs: mine?.best_time_ms ?? null,
      entries: rows.map((r, idx) => ({
        rank: idx + 1,
        userId: r.user_id,
        displayName: r.display_name,
        bestTimeMs: r.best_time_ms,
        carId: r.car_id,
      })),
    };
  }

  private isBlockedEitherWay(a: string, b: string): boolean {
    const hit = this.sql.exec<{ cnt: number }>(
      `SELECT COUNT(*) AS cnt FROM blocks WHERE (blocker_id = ? AND blocked_id = ?) OR (blocker_id = ? AND blocked_id = ?)`,
      a, b, b, a,
    ).one();
    return (hit?.cnt ?? 0) > 0;
  }

  private parseCosmetics(raw: string): string[] {
    try {
      const parsed = JSON.parse(raw);
      return Array.isArray(parsed) ? parsed.filter((x) => typeof x === 'string') : [];
    } catch {
      return [];
    }
  }

  private toProfileDto(u: UserRow) {
    return {
      userId: u.user_id,
      displayName: u.display_name,
      avatarId: u.avatar_id ?? 'ring',
      avatarData: u.avatar_data ?? null,
      rating: u.rating,
      tier: tierFromRating(u.rating),
      coins: u.coins,
      wins: u.wins,
      losses: u.losses,
      draws: u.draws,
      unlockedCosmetics: this.parseCosmetics(u.unlocked_cosmetics),
      equippedBoardStyle: u.equipped_board_style,
    };
  }

  async fetch(request: Request): Promise<Response> {
    this.ensureInitialized();
    const url = new URL(request.url);
    const path = url.pathname;

    if (this.env.ONLINE_ENABLED === 'false' && path !== '/api/health') {
      return this.jsonResponse({ code: 'UNAVAILABLE', message: 'Online play is temporarily unavailable' }, 503);
    }

    if (path === '/ws' && request.headers.get('Upgrade')?.toLowerCase() === 'websocket') {
      const pair = new WebSocketPair();
      const client = pair[0];
      const server = pair[1];
      const connId = generateShortId('c');
      // Credentials are NEVER accepted in query strings; client sends { type: "auth", token } as first frame.
      const attachment: WsAttachment = { connId, userId: null };
      server.serializeAttachment(attachment);
      this.ctx.acceptWebSocket(server, ['unauth']);
      return new Response(null, { status: 101, webSocket: client });
    }

    if (path === '/api/health' && request.method === 'GET') {
      return this.jsonResponse({ status: 'ok', onlineEnabled: this.env.ONLINE_ENABLED !== 'false', serverNowMs: this.now() });
    }

    if (path === '/api/auth/guest' && request.method === 'POST') {
      const ip = request.headers.get('CF-Connecting-IP') ?? 'local';
      if (!this.checkRateLimit(`guest:${ip}`, 15, 60_000)) {
        return this.jsonResponse({ code: 'RATE_LIMITED', message: 'Too many sign-in attempts. Please wait.' }, 429);
      }
      const body = (await request.json().catch(() => ({}))) as { displayName?: unknown; avatarId?: unknown; avatarData?: unknown };
      const name = this.sanitizeName(body.displayName);
      const avatarId = this.sanitizeAvatar(body.avatarId);
      const avatarData = this.sanitizeAvatarData(body.avatarData) ?? null;
      const userId = generateShortId('u');
      const token = generateSessionToken();
      const verifier = await sha256Hex(token);
      const now = this.now();

      this.sql.exec(
        `INSERT INTO users (user_id, display_name, avatar_id, avatar_data, rating, coins, wins, losses, draws, unlocked_cosmetics, equipped_board_style, created_at_ms, updated_at_ms)
         VALUES (?, ?, ?, ?, ?, 0, 0, 0, 0, '[]', 'navy', ?, ?)`,
        userId,
        name,
        avatarId,
        avatarData,
        DEFAULT_RATING,
        now,
        now,
      );
      this.sql.exec(
        `INSERT INTO sessions (verifier_hash, user_id, created_at_ms, expires_at_ms) VALUES (?, ?, ?, ?)`,
        verifier,
        userId,
        now,
        now + SESSION_TTL_MS,
      );
      this.sql.exec(
        `INSERT OR IGNORE INTO ratings (user_id, game_id, rating, wins, losses, draws, updated_at_ms) VALUES (?, 'grid', ?, 0, 0, 0, ?)`,
        userId,
        DEFAULT_RATING,
        now,
      );
      return this.jsonResponse({
        userId,
        displayName: name,
        avatarId,
        avatarData,
        token,
        rating: DEFAULT_RATING,
        coins: 0,
        unlockedCosmetics: [],
      }, 201);
    }

    if (path === '/api/account/delete-by-code' && request.method === 'POST') {
      const ip = request.headers.get('CF-Connecting-IP') ?? 'local';
      if (!this.checkRateLimit(`del_code:${ip}`, 5, 60_000)) {
        return this.jsonResponse({ code: 'RATE_LIMITED', message: 'Too many deletion attempts. Wait a minute.' }, 429);
      }
      const body = (await request.json().catch(() => ({}))) as { deletionCode?: unknown };
      const rawCode = typeof body.deletionCode === 'string' ? body.deletionCode.trim().toUpperCase() : '';
      if (rawCode.length < 10) {
        return this.jsonResponse({ code: 'INVALID_CODE', message: 'Enter a valid deletion code.' }, 400);
      }
      const codeHash = await sha256Hex(rawCode);
      const target = this.sql.exec<{ user_id: string }>(
        `SELECT user_id FROM users WHERE deletion_code_hash = ?`,
        codeHash,
      ).toArray()[0];
      if (!target) {
        return this.jsonResponse({ code: 'INVALID_CODE', message: 'Deletion code not recognized.' }, 404);
      }
      this.purgeUserData(target.user_id);
      return this.jsonResponse({ ok: true, deleted: true });
    }

    if (path === '/api/leaderboard' && request.method === 'GET') {
      const requestedGame = url.searchParams.get('gameId');
      const gameId: ArenaGameId = isArenaGameId(requestedGame) ? requestedGame : 'grid';
      const rows = this.sql.exec<{
        user_id: string;
        display_name: string;
        rating: number;
        wins: number;
        losses: number;
        draws: number;
      }>(
        `SELECT u.user_id, u.display_name, r.rating, r.wins, r.losses, r.draws
         FROM ratings r
         JOIN users u ON u.user_id = r.user_id
         WHERE r.game_id = ?
         ORDER BY r.rating DESC, r.wins DESC
         LIMIT 25`,
        gameId,
      ).toArray();
      return this.jsonResponse(
        rows.map((u, idx) => ({
          rank: idx + 1,
          gameId,
          userId: u.user_id,
          displayName: u.display_name,
          rating: u.rating,
          tier: tierFromRating(u.rating),
          wins: u.wins,
          matches: u.wins + u.losses + u.draws,
        })),
      );
    }

    if (path === '/api/lobby' && request.method === 'GET') {
      return this.jsonResponse(this.buildLobbyStatus());
    }

    if (path === '/api/totd' && request.method === 'GET') {
      const authed = await this.authenticateRequest(request);
      return this.jsonResponse(this.buildTotdStatus(this.todayUtcDateKey(), authed?.user_id ?? null));
    }

    if (path === '/api/liveries' && request.method === 'GET') {
      const rows = this.sql.exec<{
        id: string; creator_user_id: string; creator_name: string; title: string;
        car_id: string; paint_index: number; primary_hex: number; accent_hex: number;
        decal_id: string; wheel_id: string; body_kit_id: string; plate_tag: string; uses_count: number;
      }>(
        `SELECT id, creator_user_id, creator_name, title, car_id, paint_index, primary_hex, accent_hex, decal_id, wheel_id, body_kit_id, plate_tag, uses_count
         FROM liveries ORDER BY uses_count DESC, created_at_ms DESC LIMIT 30`,
      ).toArray();
      return this.jsonResponse(
        rows.map((l) => ({
          id: l.id,
          creatorUserId: l.creator_user_id,
          creatorName: l.creator_name,
          title: l.title,
          carId: l.car_id,
          paintIndex: l.paint_index,
          primaryHex: l.primary_hex,
          accentHex: l.accent_hex,
          decalId: l.decal_id,
          wheelId: l.wheel_id,
          bodyKitId: l.body_kit_id,
          plateTag: l.plate_tag,
          usesCount: l.uses_count,
        })),
      );
    }

    if (path === '/api/clubs' && request.method === 'GET') {
      const authed = await this.authenticateRequest(request);
      const myClub = authed
        ? this.sql.exec<{ club_id: string }>(`SELECT club_id FROM club_members WHERE user_id = ?`, authed.user_id).toArray()[0]?.club_id ?? null
        : null;
      const rows = this.sql.exec<{ id: string; name: string; tag: string; motto: string }>(
        `SELECT id, name, tag, motto FROM clubs ORDER BY created_at_ms ASC LIMIT 12`,
      ).toArray();
      return this.jsonResponse(
        rows.map((c) => {
          const members = this.sql.exec<{ cnt: number }>(`SELECT COUNT(*) AS cnt FROM club_members WHERE club_id = ?`, c.id).one().cnt;
          return {
            id: c.id,
            name: c.name,
            tag: c.tag,
            motto: c.motto,
            memberCount: members,
            isMember: myClub === c.id,
          };
        }),
      );
    }

    if (path === '/api/tournaments' && request.method === 'GET') {
      const authed = await this.authenticateRequest(request);
      const rows = this.sql.exec<{
        id: string;
        title: string;
        status: string;
        max_players: number;
        badge_reward: string;
        winner_name: string | null;
      }>(`SELECT id, title, status, max_players, badge_reward, winner_name FROM tournaments ORDER BY created_at_ms DESC LIMIT 10`).toArray();

      const out = rows.map((t) => {
        const count = this.sql.exec<{ cnt: number }>(
          `SELECT COUNT(*) AS cnt FROM tournament_entries WHERE tournament_id = ?`,
          t.id,
        ).one().cnt;
        const joined = authed
          ? this.sql.exec<{ cnt: number }>(
              `SELECT COUNT(*) AS cnt FROM tournament_entries WHERE tournament_id = ? AND user_id = ?`,
              t.id,
              authed.user_id,
            ).one().cnt > 0
          : false;
        return {
          id: t.id,
          title: t.title,
          status: t.status,
          maxPlayers: t.max_players,
          joinedCount: count,
          badgeReward: t.badge_reward,
          isJoined: joined,
          winnerName: t.winner_name,
        };
      });
      return this.jsonResponse(out);
    }

    // Authenticated HTTP routes
    const user = await this.authenticateRequest(request);
    if (!user) {
      return this.jsonResponse({ code: 'UNAUTHORIZED', message: 'Valid session credential required.' }, 401);
    }

    if (path === '/api/profile' && request.method === 'GET') {
      return this.jsonResponse(this.toProfileDto(user));
    }

    if (path === '/api/profile' && request.method === 'PATCH') {
      if (!this.checkRateLimit(`prof:${user.user_id}`, 10, 30_000)) {
        return this.jsonResponse({ code: 'RATE_LIMITED', message: 'Slow down a bit before saving again.' }, 429);
      }
      const body = (await request.json().catch(() => ({}))) as { displayName?: unknown; avatarId?: unknown; avatarData?: unknown };
      const nextName = body.displayName !== undefined ? this.sanitizeName(body.displayName) : user.display_name;
      const nextAvatarId = body.avatarId !== undefined ? this.sanitizeAvatar(body.avatarId) : (user.avatar_id ?? 'ring');
      const parsedData = this.sanitizeAvatarData(body.avatarData);
      if (body.avatarData !== undefined && body.avatarData !== null && body.avatarData !== '' && parsedData === undefined) {
        return this.jsonResponse({ code: 'BAD_AVATAR', message: 'Profile photo is too large or unsupported.' }, 400);
      }
      const nextAvatarData = parsedData === undefined ? (user.avatar_data ?? null) : parsedData;
      this.sql.exec(
        `UPDATE users SET display_name = ?, avatar_id = ?, avatar_data = ?, updated_at_ms = ? WHERE user_id = ?`,
        nextName,
        nextAvatarId,
        nextAvatarData,
        this.now(),
        user.user_id,
      );
      const updated = this.sql.exec<UserRow>(`SELECT * FROM users WHERE user_id = ?`, user.user_id).one();
      return this.jsonResponse(this.toProfileDto(updated));
    }

    if (path === '/api/players' && request.method === 'GET') {
      if (!this.checkRateLimit(`players:${user.user_id}`, 40, 10_000)) {
        return this.jsonResponse({ code: 'RATE_LIMITED', message: 'Please wait a moment before refreshing.' }, 429);
      }
      const q = (url.searchParams.get('q') ?? '').trim().toLowerCase();
      const onlineIds = this.getOnlineUserIdSet();
      const followingSet = new Set(
        this.sql.exec<{ followed_id: string }>(`SELECT followed_id FROM follows WHERE follower_id = ?`, user.user_id)
          .toArray()
          .map((r) => r.followed_id),
      );
      const followersSet = new Set(
        this.sql.exec<{ follower_id: string }>(`SELECT follower_id FROM follows WHERE followed_id = ?`, user.user_id)
          .toArray()
          .map((r) => r.follower_id),
      );
      const blockedRows = this.sql.exec<{ blocker_id: string; blocked_id: string }>(
        `SELECT blocker_id, blocked_id FROM blocks WHERE blocker_id = ? OR blocked_id = ?`,
        user.user_id,
        user.user_id,
      ).toArray();
      const excluded = new Set<string>([user.user_id]);
      for (const b of blockedRows) {
        excluded.add(b.blocker_id);
        excluded.add(b.blocked_id);
      }
      const rows = this.sql.exec<UserRow>(
        `SELECT user_id, display_name, avatar_id, avatar_data, rating, wins, losses, draws FROM users ORDER BY updated_at_ms DESC LIMIT 120`,
      ).toArray();
      const items = rows
        .filter((r) => !excluded.has(r.user_id))
        .filter((r) => !q || r.display_name.toLowerCase().includes(q) || r.user_id.toLowerCase().includes(q))
        .map((r) => ({
          userId: r.user_id,
          displayName: r.display_name,
          avatarId: r.avatar_id ?? 'ring',
          avatarData: r.avatar_data ?? null,
          rating: r.rating,
          tier: tierFromRating(r.rating),
          wins: r.wins,
          losses: r.losses,
          draws: r.draws,
          isOnline: onlineIds.has(r.user_id),
          isFollowing: followingSet.has(r.user_id),
          followsYou: followersSet.has(r.user_id),
        }));
      items.sort((a, b) => {
        if (a.isOnline !== b.isOnline) return a.isOnline ? -1 : 1;
        if (a.isFollowing !== b.isFollowing) return a.isFollowing ? -1 : 1;
        return b.rating - a.rating;
      });
      return this.jsonResponse(items.slice(0, 40));
    }

    if (path === '/api/follows' && request.method === 'POST') {
      if (!this.checkRateLimit(`follow:${user.user_id}`, 20, 30_000)) {
        return this.jsonResponse({ code: 'RATE_LIMITED', message: 'Slow down a bit.' }, 429);
      }
      const body = (await request.json().catch(() => ({}))) as { targetUserId?: unknown };
      const targetId = typeof body.targetUserId === 'string' ? body.targetUserId.trim() : '';
      if (!targetId || targetId === user.user_id) {
        return this.jsonResponse({ code: 'BAD_TARGET', message: 'Invalid player.' }, 400);
      }
      const target = this.sql.exec<{ user_id: string }>(`SELECT user_id FROM users WHERE user_id = ?`, targetId).toArray()[0];
      if (!target) return this.jsonResponse({ code: 'NOT_FOUND', message: 'Player not found.' }, 404);
      if (this.isBlockedEitherWay(user.user_id, targetId)) {
        return this.jsonResponse({ code: 'BLOCKED', message: 'Unable to follow this player.' }, 403);
      }
      this.sql.exec(
        `INSERT OR IGNORE INTO follows (follower_id, followed_id, created_at_ms) VALUES (?, ?, ?)`,
        user.user_id,
        targetId,
        this.now(),
      );
      const followsYou = this.sql.exec<{ cnt: number }>(
        `SELECT COUNT(*) AS cnt FROM follows WHERE follower_id = ? AND followed_id = ?`,
        targetId,
        user.user_id,
      ).one().cnt > 0;
      return this.jsonResponse({ ok: true, isFollowing: true, followsYou });
    }

    const unfollowMatch = path.match(/^\/api\/follows\/([a-zA-Z0-9_-]+)$/);
    if (unfollowMatch && request.method === 'DELETE') {
      const targetId = unfollowMatch[1];
      this.sql.exec(`DELETE FROM follows WHERE follower_id = ? AND followed_id = ?`, user.user_id, targetId);
      return this.jsonResponse({ ok: true, isFollowing: false });
    }

    if (path === '/api/invites' && request.method === 'GET') {
      return this.jsonResponse(this.buildInviteListsForUser(user.user_id));
    }

    const clubJoinMatch = path.match(/^\/api\/clubs\/([a-z0-9_]+)\/join$/);
    if (clubJoinMatch && request.method === 'POST') {
      const clubId = clubJoinMatch[1];
      const club = this.sql.exec<{ id: string; name: string }>(`SELECT id, name FROM clubs WHERE id = ?`, clubId).toArray()[0];
      if (!club) return this.jsonResponse({ code: 'CLUB_NOT_FOUND', message: 'Club not found.' }, 404);
      this.sql.exec(
        `INSERT OR REPLACE INTO club_members (club_id, user_id, joined_at_ms) VALUES (?, ?, ?)`,
        clubId, user.user_id, this.now(),
      );
      return this.jsonResponse({ ok: true, clubId: club.id, clubName: club.name });
    }

    if (path === '/api/totd/submit' && request.method === 'POST') {
      const body = (await request.json().catch(() => ({}))) as { finishMillis?: unknown; carId?: unknown };
      const finishMs = typeof body.finishMillis === 'number' && Number.isFinite(body.finishMillis)
        ? Math.round(body.finishMillis)
        : 0;
      if (finishMs < 10_000 || finishMs > 600_000) {
        return this.jsonResponse({ code: 'BAD_TIME', message: 'Invalid daily track finish time.' }, 400);
      }
      const carId = typeof body.carId === 'string' && body.carId.length > 0 ? body.carId.slice(0, 32) : 'gt_ember';
      const dateKey = this.todayUtcDateKey();
      const existing = this.sql.exec<{ attempts: number; best_time_ms: number }>(
        `SELECT attempts, best_time_ms FROM totd_entries WHERE date_key = ? AND user_id = ?`,
        dateKey, user.user_id,
      ).toArray()[0];
      if (existing && existing.attempts >= 3) {
        return this.jsonResponse({ code: 'TOTD_LIMIT_REACHED', message: 'Daily limit of 3 Track of the Day attempts reached.' }, 429);
      }
      const now = this.now();
      if (!existing) {
        this.sql.exec(
          `INSERT INTO totd_entries (date_key, user_id, attempts, best_time_ms, car_id, updated_at_ms) VALUES (?, ?, 1, ?, ?, ?)`,
          dateKey, user.user_id, finishMs, carId, now,
        );
        this.creditCoinsOnce(`totd:${dateKey}:${user.user_id}`, user.user_id, 15, 'totd_daily', now);
      } else {
        const best = Math.min(existing.best_time_ms, finishMs);
        this.sql.exec(
          `UPDATE totd_entries SET attempts = attempts + 1, best_time_ms = ?, car_id = CASE WHEN ? < best_time_ms THEN ? ELSE car_id END, updated_at_ms = ?
           WHERE date_key = ? AND user_id = ?`,
          best, finishMs, carId, now, dateKey, user.user_id,
        );
      }
      return this.jsonResponse(this.buildTotdStatus(dateKey, user.user_id));
    }

    if (path === '/api/liveries' && request.method === 'POST') {
      if (!this.checkRateLimit(`livery:${user.user_id}`, 5, 60_000)) {
        return this.jsonResponse({ code: 'RATE_LIMITED', message: 'Slow down sharing liveries.' }, 429);
      }
      const countRow = this.sql.exec<{ cnt: number }>(`SELECT COUNT(*) AS cnt FROM liveries WHERE creator_user_id = ?`, user.user_id).one();
      if (countRow.cnt >= 8) {
        return this.jsonResponse({ code: 'LIVERY_CAP', message: 'Maximum of 8 shared liveries reached.' }, 400);
      }
      const body = (await request.json().catch(() => ({}))) as Record<string, unknown>;
      const rawTitle = typeof body.title === 'string' ? body.title.replace(/[^a-zA-Z0-9 ._-]/g, '').trim() : '';
      const title = rawTitle.slice(0, 24) || 'Custom Spec';
      const id = generateShortId('liv');
      const carId = typeof body.carId === 'string' ? body.carId.slice(0, 32) : 'gt_ember';
      const paintIndex = typeof body.paintIndex === 'number' ? Math.max(0, Math.min(12, Math.trunc(body.paintIndex))) : 0;
      const primaryHex = typeof body.primaryHex === 'number' ? Math.trunc(body.primaryHex) : -803300;
      const accentHex = typeof body.accentHex === 'number' ? Math.trunc(body.accentHex) : -12177;
      const decalId = typeof body.decalId === 'string' ? body.decalId.slice(0, 16) : 'none';
      const wheelId = typeof body.wheelId === 'string' ? body.wheelId.slice(0, 16) : 'stock';
      const bodyKitId = typeof body.bodyKitId === 'string' ? body.bodyKitId.slice(0, 16) : 'stock';
      const plateTag = typeof body.plateTag === 'string' ? body.plateTag.replace(/[^A-Z0-9-]/g, '').slice(0, 10) : 'DL-01-GT';
      const now = this.now();
      this.sql.exec(
        `INSERT INTO liveries (id, creator_user_id, creator_name, title, car_id, paint_index, primary_hex, accent_hex, decal_id, wheel_id, body_kit_id, plate_tag, uses_count, created_at_ms)
         VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, ?)`,
        id, user.user_id, user.display_name, title, carId, paintIndex, primaryHex, accentHex, decalId, wheelId, bodyKitId, plateTag, now,
      );
      return this.jsonResponse({
        id, creatorUserId: user.user_id, creatorName: user.display_name, title,
        carId, paintIndex, primaryHex, accentHex, decalId, wheelId, bodyKitId, plateTag, usesCount: 0,
      }, 201);
    }

    const liveryUseMatch = path.match(/^\/api\/liveries\/([a-zA-Z0-9_-]+)\/use$/);
    if (liveryUseMatch && request.method === 'POST') {
      const livId = liveryUseMatch[1];
      const liv = this.sql.exec<{ id: string; creator_user_id: string }>(
        `SELECT id, creator_user_id FROM liveries WHERE id = ?`,
        livId,
      ).toArray()[0];
      if (!liv) return this.jsonResponse({ code: 'LIVERY_NOT_FOUND', message: 'Livery not found.' }, 404);
      const alreadyUsed = this.sql.exec<{ cnt: number }>(
        `SELECT COUNT(*) AS cnt FROM livery_uses WHERE livery_id = ? AND user_id = ?`,
        livId, user.user_id,
      ).one().cnt > 0;
      const now = this.now();
      if (!alreadyUsed) {
        this.sql.exec(`INSERT INTO livery_uses (livery_id, user_id, used_at_ms) VALUES (?, ?, ?)`, livId, user.user_id, now);
        this.sql.exec(`UPDATE liveries SET uses_count = uses_count + 1 WHERE id = ?`, livId);
        if (liv.creator_user_id !== user.user_id) {
          this.creditCoinsOnce(`livuse:${livId}:${user.user_id}`, liv.creator_user_id, 25, 'livery_creator_royalty', now);
        }
      }
      return this.jsonResponse({ ok: true, id: livId });
    }

    if (path === '/api/auth/logout' && request.method === 'POST') {
      const raw = (request.headers.get('Authorization') ?? '').slice(7).trim();
      const hash = await sha256Hex(raw);
      this.sql.exec(`DELETE FROM sessions WHERE verifier_hash = ?`, hash);
      this.sql.exec(`DELETE FROM queue WHERE user_id = ?`, user.user_id);
      return this.jsonResponse({ ok: true });
    }

    if (path === '/api/account' && request.method === 'DELETE') {
      this.purgeUserData(user.user_id);
      return this.jsonResponse({ ok: true });
    }

    if (path === '/api/account/deletion-code' && request.method === 'POST') {
      const alphabet = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
      const bytes = new Uint8Array(12);
      crypto.getRandomValues(bytes);
      const part = (start: number) =>
        Array.from(bytes.slice(start, start + 4), (b) => alphabet[b % alphabet.length]).join('');
      const deletionCode = `DA-${part(0)}-${part(4)}-${part(8)}`;
      const hash = await sha256Hex(deletionCode);
      this.sql.exec(
        `UPDATE users SET deletion_code_hash = ?, updated_at_ms = ? WHERE user_id = ?`,
        hash,
        this.now(),
        user.user_id,
      );
      return this.jsonResponse({
        deletionCode,
        note: 'Save this code safely outside the app. Only its SHA-256 hash is stored.',
      });
    }

    if (path === '/api/reports' && request.method === 'POST') {
      if (!this.checkRateLimit(`report:${user.user_id}`, 5, 60_000)) {
        return this.jsonResponse({ code: 'RATE_LIMITED', message: 'Please wait before submitting another report.' }, 429);
      }
      const body = (await request.json().catch(() => ({}))) as {
        reportedUserId?: unknown;
        matchId?: unknown;
        reason?: unknown;
      };
      const reportedId = typeof body.reportedUserId === 'string' ? body.reportedUserId : '';
      const reason = typeof body.reason === 'string' ? body.reason.toUpperCase() : '';
      if (!reportedId || reportedId === user.user_id || !REPORT_REASONS.includes(reason)) {
        return this.jsonResponse({ code: 'BAD_REPORT', message: 'Invalid report payload.' }, 400);
      }
      const matchId = typeof body.matchId === 'string' ? body.matchId.slice(0, 64) : null;
      this.sql.exec(
        `INSERT INTO reports (reporter_id, reported_user_id, match_id, reason, created_at_ms) VALUES (?, ?, ?, ?, ?)`,
        user.user_id, reportedId, matchId, reason, this.now(),
      );
      return this.jsonResponse({ ok: true }, 201);
    }

    if (path === '/api/blocks' && request.method === 'GET') {
      const rows = this.sql.exec<{ user_id: string; display_name: string }>(
        `SELECT u.user_id, u.display_name FROM blocks b JOIN users u ON u.user_id = b.blocked_id WHERE b.blocker_id = ? ORDER BY b.created_at_ms DESC LIMIT 50`,
        user.user_id,
      ).toArray();
      return this.jsonResponse(rows.map((r) => ({ userId: r.user_id, displayName: r.display_name })));
    }

    if (path === '/api/blocks' && request.method === 'POST') {
      const body = (await request.json().catch(() => ({}))) as { blockedUserId?: unknown };
      const blockedId = typeof body.blockedUserId === 'string' ? body.blockedUserId : '';
      if (!blockedId || blockedId === user.user_id) {
        return this.jsonResponse({ code: 'BAD_BLOCK', message: 'Invalid player ID.' }, 400);
      }
      this.sql.exec(
        `INSERT OR IGNORE INTO blocks (blocker_id, blocked_id, created_at_ms) VALUES (?, ?, ?)`,
        user.user_id, blockedId, this.now(),
      );
      return this.jsonResponse({ ok: true });
    }

    const unblockMatch = path.match(/^\/api\/blocks\/([a-z0-9_]+)$/);
    if (unblockMatch && request.method === 'DELETE') {
      this.sql.exec(`DELETE FROM blocks WHERE blocker_id = ? AND blocked_id = ?`, user.user_id, unblockMatch[1]);
      return this.jsonResponse({ ok: true });
    }

    if (path === '/api/history' && request.method === 'GET') {
      const rows = this.sql.exec<{
        match_id: string;
        game_id: string;
        mode: string;
        opponent_name: string;
        result: string;
        end_reason: string | null;
        rating_delta: number;
        coins_awarded: number;
        ended_at_ms: number;
      }>(
        `SELECT match_id, game_id, mode, opponent_name, result, end_reason, rating_delta, coins_awarded, ended_at_ms
         FROM history WHERE user_id = ? ORDER BY ended_at_ms DESC LIMIT ?`,
        user.user_id,
        this.maxHistory(),
      ).toArray();
      return this.jsonResponse(
        rows.map((r) => ({
          matchId: r.match_id,
          gameId: r.game_id,
          mode: r.mode,
          opponentName: r.opponent_name,
          result: r.result,
          endReason: r.end_reason,
          ratingDelta: r.rating_delta,
          coinsAwarded: r.coins_awarded,
          endedAtMs: r.ended_at_ms,
        })),
      );
    }

    if (path === '/api/cosmetics' && request.method === 'GET') {
      const owned = new Set(this.parseCosmetics(user.unlocked_cosmetics));
      return this.jsonResponse(
        COSMETIC_CATALOG.map((c) => ({ ...c, owned: owned.has(c.id) })),
      );
    }

    const unlockMatch = path.match(/^\/api\/cosmetics\/([a-z0-9_]+)\/unlock$/);
    if (unlockMatch && request.method === 'POST') {
      const itemId = unlockMatch[1];
      const item = COSMETIC_CATALOG.find((c) => c.id === itemId);
      if (!item) return this.jsonResponse({ code: 'NOT_FOUND', message: 'Cosmetic not found.' }, 404);
      const owned = this.parseCosmetics(user.unlocked_cosmetics);
      if (owned.includes(item.id)) return this.jsonResponse(this.toProfileDto(user));
      if (user.coins < item.costCoins) {
        return this.jsonResponse({ code: 'INSUFFICIENT_COINS', message: 'Not enough Arena Coins.' }, 400);
      }
      owned.push(item.id);
      this.sql.exec(
        `UPDATE users SET coins = coins - ?, unlocked_cosmetics = ?, updated_at_ms = ? WHERE user_id = ? AND coins >= ?`,
        item.costCoins,
        JSON.stringify(owned),
        this.now(),
        user.user_id,
        item.costCoins,
      );
      this.sql.exec(
        `INSERT OR IGNORE INTO reward_ledger (idempotency_key, user_id, amount, reason, created_at_ms) VALUES (?, ?, ?, ?, ?)`,
        `unlock:${user.user_id}:${item.id}`,
        user.user_id,
        -item.costCoins,
        `cosmetic:${item.id}`,
        this.now(),
      );
      const updated = this.sql.exec<UserRow>(`SELECT * FROM users WHERE user_id = ?`, user.user_id).one();
      return this.jsonResponse(this.toProfileDto(updated));
    }

    const tourJoin = path.match(/^\/api\/tournaments\/([a-z0-9_]+)\/join$/);
    if (tourJoin && request.method === 'POST') {
      const tid = tourJoin[1];
      const tour = this.sql.exec<{
        id: string; title: string; status: string; max_players: number; badge_reward: string; winner_name: string | null;
      }>(`SELECT * FROM tournaments WHERE id = ?`, tid).toArray()[0];
      if (!tour) return this.jsonResponse({ code: 'NOT_FOUND', message: 'Tournament not found.' }, 404);
      if (tour.status !== 'OPEN') return this.jsonResponse({ code: 'CLOSED', message: 'Tournament is no longer open.' }, 409);
      const cnt = this.sql.exec<{ cnt: number }>(`SELECT COUNT(*) AS cnt FROM tournament_entries WHERE tournament_id = ?`, tid).one().cnt;
      if (cnt >= tour.max_players) return this.jsonResponse({ code: 'FULL', message: 'Tournament is full.' }, 409);
      this.sql.exec(
        `INSERT OR IGNORE INTO tournament_entries (tournament_id, user_id, joined_at_ms) VALUES (?, ?, ?)`,
        tid,
        user.user_id,
        this.now(),
      );
      const newCount = this.sql.exec<{ cnt: number }>(`SELECT COUNT(*) AS cnt FROM tournament_entries WHERE tournament_id = ?`, tid).one().cnt;
      return this.jsonResponse({
        id: tour.id,
        title: tour.title,
        status: tour.status,
        maxPlayers: tour.max_players,
        joinedCount: newCount,
        badgeReward: tour.badge_reward,
        isJoined: true,
        winnerName: tour.winner_name,
      });
    }

    return this.jsonResponse({ code: 'NOT_FOUND', message: 'Route not found.' }, 404);
  }

  // =========================================================================
  // WebSocket Hibernation API Handlers
  // =========================================================================

  async webSocketMessage(ws: WebSocket, message: string | ArrayBuffer): Promise<void> {
    this.ensureInitialized();
    const raw = typeof message === 'string' ? message : new TextDecoder().decode(message);
    if (raw.length > 4096) {
      this.sendWs(ws, { type: 'error', code: 'PAYLOAD_TOO_LARGE', message: 'Message too large.' });
      return;
    }
    let msg: WsIncoming;
    try {
      msg = JSON.parse(raw) as WsIncoming;
    } catch {
      this.sendWs(ws, { type: 'error', code: 'BAD_JSON', message: 'Invalid JSON message.' });
      return;
    }

    const att = (ws.deserializeAttachment() as WsAttachment | null) ?? { connId: generateShortId('c'), userId: null };

    if (msg.type === 'auth') {
      const user = await this.verifySessionToken(typeof msg.token === 'string' ? msg.token : '');
      if (!user) {
        this.sendWs(ws, { type: 'error', code: 'UNAUTHORIZED', message: 'Invalid or expired session credential.' });
        ws.close(4001, 'unauthorized');
        return;
      }
      const nextAtt: WsAttachment = { connId: att.connId, userId: user.user_id };
      ws.serializeAttachment(nextAtt);
      const initialLobby = this.buildLobbyStatus();
      this.sendWs(ws, {
        type: 'auth_ok',
        userId: user.user_id,
        displayName: user.display_name,
        rating: user.rating,
        coins: user.coins,
        waitingByGame: initialLobby.waitingByGame,
        onlinePlayers: initialLobby.onlinePlayers,
        serverNowMs: this.now(),
      });
      this.broadcastLobbyStatus();
      this.sendInviteStateToUser(user.user_id);
      // Handle reconnection immediately if user has an active match
      this.handleUserReconnected(user.user_id, ws);
      return;
    }

    if (!att.userId) {
      this.sendWs(ws, { type: 'error', code: 'UNAUTHORIZED', message: 'Authenticate first.' });
      ws.close(4001, 'unauthorized');
      return;
    }

    // Zero-SQLite fast path for live Ember Pass car pose relay (~6 Hz)
    if (
      msg.type === 'ember_pose' &&
      att.activeEmberMatchId &&
      att.activeEmberOppId &&
      (!msg.matchId || msg.matchId === att.activeEmberMatchId)
    ) {
      this.forwardEmberPose(ws, att.userId, att.activeEmberName ?? 'Racer', att.activeEmberMatchId, att.activeEmberOppId, msg);
      return;
    }

    const user = this.sql.exec<UserRow>(`SELECT * FROM users WHERE user_id = ?`, att.userId).toArray()[0];
    if (!user) {
      ws.close(4001, 'deleted');
      return;
    }

    if (!this.checkRateLimit(`ws:${user.user_id}`, 30, 10_000)) {
      this.sendWs(ws, { type: 'error', code: 'RATE_LIMITED', message: 'Too many requests. Slow down.' });
      return;
    }

    switch (msg.type) {
      case 'queue_join':
        this.handleQueueJoin(user, ws, msg.mode === 'RANKED' ? 'RANKED' : 'QUICK', msg.gameId, msg.rulesVersion, {
          track: msg.emberTrack,
          carCount: msg.emberCarCount,
          level: msg.emberLevel,
        });
        break;
      case 'queue_cancel':
        this.sql.exec(`DELETE FROM queue WHERE user_id = ?`, user.user_id);
        this.sendWs(ws, { type: 'queue_cancelled' });
        this.broadcastLobbyStatus();
        break;
      case 'room_create':
        this.handleRoomCreate(user, ws, msg.gameId, msg.rulesVersion, {
          track: msg.emberTrack,
          carCount: msg.emberCarCount,
          level: msg.emberLevel,
          coopRelay: msg.coopRelay,
        });
        break;
      case 'room_join':
        this.handleRoomJoin(user, ws, typeof msg.roomCode === 'string' ? msg.roomCode : '', msg.gameId, msg.rulesVersion);
        break;
      case 'room_spectate':
        this.handleRoomSpectate(user, ws, typeof msg.roomCode === 'string' ? msg.roomCode : '');
        break;
      case 'sabotage_vote':
        this.handleSabotageVote(user, ws, typeof msg.matchId === 'string' ? msg.matchId : '', typeof msg.sabotageKind === 'string' ? msg.sabotageKind : 'rain');
        break;
      case 'room_ready':
        this.handleRoomReady(user, ws, typeof msg.roomCode === 'string' ? msg.roomCode : '', Boolean(msg.ready));
        break;
      case 'room_leave':
        this.handleRoomLeave(user, typeof msg.roomCode === 'string' ? msg.roomCode : '');
        break;
      case 'move':
        this.handleMove(user, ws, msg);
        break;
      case 'ember_finish':
        this.handleEmberFinish(user, ws, msg);
        break;
      case 'ember_pose':
        this.handleEmberPoseRelay(user, ws, att, msg);
        break;
      case 'resign':
        this.handleResign(user, ws, typeof msg.matchId === 'string' ? msg.matchId : '');
        break;
      case 'rematch':
        this.handleRematch(user, ws, typeof msg.matchId === 'string' ? msg.matchId : '');
        break;
      case 'invite_send':
        this.handleInviteSend(user, ws, msg);
        break;
      case 'invite_accept':
        this.handleInviteAccept(user, ws, typeof msg.inviteId === 'string' ? msg.inviteId : '');
        break;
      case 'invite_decline':
        this.handleInviteDecline(user, ws, typeof msg.inviteId === 'string' ? msg.inviteId : '');
        break;
      default:
        this.sendWs(ws, { type: 'error', code: 'UNKNOWN_TYPE', message: 'Unknown command.' });
    }
  }

  async webSocketClose(ws: WebSocket): Promise<void> {
    this.ensureInitialized();
    const att = ws.deserializeAttachment() as WsAttachment | null;
    if (att?.userId) {
      this.handleUserDisconnected(att.userId, ws);
    }
  }

  async webSocketError(ws: WebSocket): Promise<void> {
    await this.webSocketClose(ws);
  }

  // =========================================================================
  // Durable Alarm: Turn Timeouts, Disconnect Grace, Outage Detection, Cleanup
  // =========================================================================

  async alarm(): Promise<void> {
    this.ensureInitialized();
    const now = this.now();
    const activeMatches = this.sql.exec<MatchRow>(
      `SELECT * FROM matches WHERE turn_deadline_ms IS NOT NULL OR p1_disconnected_until_ms IS NOT NULL OR p2_disconnected_until_ms IS NOT NULL`,
    ).toArray();

    for (const m of activeMatches) {
      const state = JSON.parse(m.state_json) as ArenaEngineState;
      if (m.status !== 'IN_PROGRESS' || state.result !== null) {
        this.sql.exec(
          `UPDATE matches SET turn_deadline_ms = NULL, p1_disconnected_until_ms = NULL, p2_disconnected_until_ms = NULL WHERE match_id = ?`,
          m.match_id,
        );
        continue;
      }

      // Outage detection: if the alarm fired FAR past the earliest expected deadline (> 90s),
      // treat this as a service interruption rather than penalizing players for platform downtime.
      const earliestDeadline = Math.min(
        m.turn_deadline_ms ?? Number.MAX_SAFE_INTEGER,
        m.p1_disconnected_until_ms ?? Number.MAX_SAFE_INTEGER,
        m.p2_disconnected_until_ms ?? Number.MAX_SAFE_INTEGER,
      );
      if (earliestDeadline < Number.MAX_SAFE_INTEGER && now - earliestDeadline > OUTAGE_LATENESS_MS) {
        this.sql.exec(
          `UPDATE matches SET status = 'VOID_OUTAGE', winner_seat = NULL, end_reason = 'SERVICE_OUTAGE',
           turn_deadline_ms = NULL, p1_disconnected_until_ms = NULL, p2_disconnected_until_ms = NULL,
           rewards_settled = 1, updated_at_ms = ? WHERE match_id = ?`,
          now,
          m.match_id,
        );
        const refreshed = this.sql.exec<MatchRow>(`SELECT * FROM matches WHERE match_id = ?`, m.match_id).one();
        this.recordHistoryOnly(refreshed, 'VOID', 'SERVICE_OUTAGE');
        this.broadcastMatch(m.match_id);
        continue;
      }

      // Check simultaneous or single disconnect grace expirations
      const p1Expired = m.p1_disconnected_until_ms !== null && now >= m.p1_disconnected_until_ms;
      const p2Expired = m.p2_disconnected_until_ms !== null && now >= m.p2_disconnected_until_ms;

      if (p1Expired && p2Expired) {
        this.sql.exec(
          `UPDATE matches SET status = 'VOID_OUTAGE', winner_seat = NULL, end_reason = 'SERVICE_OUTAGE',
           turn_deadline_ms = NULL, p1_disconnected_until_ms = NULL, p2_disconnected_until_ms = NULL,
           rewards_settled = 1, updated_at_ms = ? WHERE match_id = ?`,
          now,
          m.match_id,
        );
        const refreshed = this.sql.exec<MatchRow>(`SELECT * FROM matches WHERE match_id = ?`, m.match_id).one();
        this.recordHistoryOnly(refreshed, 'VOID', 'SERVICE_OUTAGE');
        this.broadcastMatch(m.match_id);
        continue;
      }
      if (p1Expired) {
        this.finalizeAndSaveMatch(m, state, 'FORFEIT', 1, 'DISCONNECT_FORFEIT', m.missed_p1, m.missed_p2, now);
        this.broadcastMatch(m.match_id);
        continue;
      }
      if (p2Expired) {
        this.finalizeAndSaveMatch(m, state, 'FORFEIT', 0, 'DISCONNECT_FORFEIT', m.missed_p1, m.missed_p2, now);
        this.broadcastMatch(m.match_id);
        continue;
      }

      // Check active player deadline (60s Chess, 20s other boards, or Ember finish cutoff)
      if (m.turn_deadline_ms !== null && now >= m.turn_deadline_ms) {
        if (m.game_id === 'ember') {
          const es = state as unknown as EmberOnlineState;
          if (es.p1FinishMs !== null && es.p2FinishMs === null) {
            this.finalizeAndSaveMatch(m, state, 'FORFEIT', 0, 'TIMEOUT_FORFEIT', m.missed_p1, m.missed_p2, now);
          } else if (es.p2FinishMs !== null && es.p1FinishMs === null) {
            this.finalizeAndSaveMatch(m, state, 'FORFEIT', 1, 'TIMEOUT_FORFEIT', m.missed_p1, m.missed_p2, now);
          } else {
            this.sql.exec(
              `UPDATE matches SET status = 'VOID_OUTAGE', winner_seat = NULL, end_reason = 'TIMEOUT_VOID',
               turn_deadline_ms = NULL, rewards_settled = 1, updated_at_ms = ? WHERE match_id = ?`,
              now, m.match_id,
            );
            const refreshed = this.sql.exec<MatchRow>(`SELECT * FROM matches WHERE match_id = ?`, m.match_id).one();
            this.recordHistoryOnly(refreshed, 'VOID', 'TIMEOUT_VOID');
          }
          this.broadcastMatch(m.match_id);
          continue;
        }
        const missP1 = state.turn === 0 ? m.missed_p1 + 1 : m.missed_p1;
        const missP2 = state.turn === 1 ? m.missed_p2 + 1 : m.missed_p2;
        if (missP1 >= 2 || missP2 >= 2) {
          const winnerSeat = state.turn === 0 ? 1 : 0;
          this.finalizeAndSaveMatch(m, state, 'FORFEIT', winnerSeat, 'TIMEOUT_FORFEIT', missP1, missP2, now);
        } else {
          state.turn = 1 - state.turn;
          state.ply += 1;
          state.die = 0;
          state.sixes = 0;
          state.chain = -1;
          state.last = { skip: 'timeout' };
          this.sql.exec(
            `UPDATE matches SET state_json = ?, missed_p1 = ?, missed_p2 = ?, turn_deadline_ms = ?, updated_at_ms = ? WHERE match_id = ?`,
            JSON.stringify(state),
            missP1,
            missP2,
            now + m.turn_duration_ms,
            now,
            m.match_id,
          );
        }
        this.broadcastMatch(m.match_id);
      }
    }

    // Batched cleanup of expired sessions/rooms/rate_limits (portable SQLite subquery syntax)
    this.sql.exec(
      `DELETE FROM sessions WHERE verifier_hash IN (SELECT verifier_hash FROM sessions WHERE expires_at_ms < ? LIMIT 50)`,
      now,
    );
    this.sql.exec(
      `DELETE FROM rooms WHERE room_code IN (SELECT room_code FROM rooms WHERE expires_at_ms < ? LIMIT 50)`,
      now,
    );
    this.sql.exec(
      `DELETE FROM rate_limits WHERE bucket_key IN (SELECT bucket_key FROM rate_limits WHERE window_start_ms < ? LIMIT 50)`,
      now - 5 * 60_000,
    );
    this.sql.exec(
      `DELETE FROM match_actions WHERE action_id IN (SELECT action_id FROM match_actions WHERE created_at_ms < ? LIMIT 100)`,
      now - 24 * 60 * 60_000,
    );
    this.sql.exec(
      `DELETE FROM match_invites WHERE invite_id IN (SELECT invite_id FROM match_invites WHERE expires_at_ms < ? LIMIT 50)`,
      now,
    );

    await this.scheduleNextAlarm();
  }

  private async scheduleNextAlarm(): Promise<void> {
    const now = this.now();
    const row = this.sql.exec<{
      min_turn: number | null;
      min_d1: number | null;
      min_d2: number | null;
    }>(
      `SELECT MIN(turn_deadline_ms) AS min_turn, MIN(p1_disconnected_until_ms) AS min_d1, MIN(p2_disconnected_until_ms) AS min_d2 FROM matches`,
    ).one();
    const candidates = [row.min_turn, row.min_d1, row.min_d2].filter((v): v is number => typeof v === 'number');
    const nextAt = candidates.length > 0 ? Math.min(...candidates) : now + CLEANUP_INTERVAL_MS;
    await this.ctx.storage.setAlarm(Math.max(now + 250, nextAt));
  }

  // =========================================================================
  // Matchmaking, Private Rooms, Gameplay
  // =========================================================================

  private findActiveMatchForUser(userId: string): MatchRow | null {
    const rows = this.sql.exec<MatchRow>(
      `SELECT * FROM matches WHERE (p1_id = ? OR p2_id = ?) ORDER BY updated_at_ms DESC LIMIT 5`,
      userId,
      userId,
    ).toArray();
    for (const r of rows) {
      if (r.status === 'IN_PROGRESS') return r;
    }
    return null;
  }

  private handleQueueJoin(
    user: UserRow,
    ws: WebSocket,
    mode: 'QUICK' | 'RANKED',
    rawGameId?: unknown,
    rawRulesVersion?: unknown,
    emberOpts?: { track?: unknown; carCount?: unknown; level?: unknown },
  ): void {
    const sel = this.resolveGameSelection(rawGameId, rawRulesVersion);
    if (!sel.ok) {
      this.sendWs(ws, { type: 'error', code: sel.code, message: sel.message });
      return;
    }
    const meta = ONLINE_GAME_META[sel.gameId];
    if (mode === 'RANKED' && !meta.rankedEligible) {
      this.sendWs(ws, {
        type: 'error',
        code: 'UNRANKED_GAME',
        message: 'Selected game is unranked. Use Quick Match or Play a Friend.',
      });
      return;
    }

    const existingMatch = this.findActiveMatchForUser(user.user_id);
    if (existingMatch) {
      this.sendWs(ws, { type: 'error', code: 'ACTIVE_MATCH', message: 'Finish your current match before queueing.' });
      this.sendSnapshotToUser(existingMatch, user.user_id);
      return;
    }
    const existingQueue = this.sql.exec<{ mode: string }>(`SELECT mode FROM queue WHERE user_id = ?`, user.user_id).toArray();
    if (existingQueue.length > 0) {
      this.sendWs(ws, { type: 'error', code: 'DUPLICATE_QUEUE', message: 'Already waiting in queue.' });
      return;
    }

    const cleanTrack = typeof emberOpts?.track === 'number' ? Math.max(0, Math.min(4, Math.trunc(emberOpts.track))) : 0;
    const cleanCars = typeof emberOpts?.carCount === 'number' ? Math.max(2, Math.min(6, Math.trunc(emberOpts.carCount))) : 4;
    const cleanLevel = typeof emberOpts?.level === 'number' ? Math.max(0, Math.min(2, Math.trunc(emberOpts.level))) : 1;
    const optsJson = sel.gameId === 'ember' ? JSON.stringify({ track: cleanTrack, carCount: cleanCars, level: cleanLevel }) : null;

    // Match waiting human in the exact SAME (mode, game_id, rules_version) who is not blocked either way
    const now = this.now();
    const playerRating = this.getGameStats(user.user_id, sel.gameId).rating;
    const waitingCandidates = this.sql.exec<{ user_id: string; rating: number; joined_at_ms: number; options_json: string | null }>(
      `SELECT user_id, rating, joined_at_ms, options_json FROM queue
       WHERE mode = ? AND game_id = ? AND rules_version = ? AND user_id != ?
       ORDER BY joined_at_ms ASC LIMIT 20`,
      mode,
      sel.gameId,
      sel.rulesVersion,
      user.user_id,
    ).toArray().filter((c) => !this.isBlockedEitherWay(user.user_id, c.user_id));

    let matchedCandidate: (typeof waitingCandidates)[number] | null = waitingCandidates[0] ?? null;
    if (mode === 'RANKED' && waitingCandidates.length > 0) {
      // Prefer closest skill rating, expanding range gradually every 5 seconds of wait
      const eligible = waitingCandidates.filter((c) => {
        const waitMs = Math.max(0, now - c.joined_at_ms);
        if (waitMs >= 25_000) return true;
        const maxGap = 250 + Math.floor(waitMs / 5000) * 100;
        return Math.abs(c.rating - playerRating) <= maxGap;
      });
      if (eligible.length > 0) {
        eligible.sort((a, b) => Math.abs(a.rating - playerRating) - Math.abs(b.rating - playerRating));
        matchedCandidate = eligible[0];
      } else {
        matchedCandidate = null;
      }
    }

    if (!matchedCandidate) {
      if (this.countActiveMatches() >= this.maxConcurrentMatches()) {
        this.sendWs(ws, { type: 'error', code: 'UNAVAILABLE', message: 'Online play is temporarily unavailable' });
        return;
      }
      this.sql.exec(
        `INSERT INTO queue (user_id, mode, game_id, rules_version, options_json, rating, joined_at_ms) VALUES (?, ?, ?, ?, ?, ?, ?)`,
        user.user_id,
        mode,
        sel.gameId,
        sel.rulesVersion,
        optsJson,
        playerRating,
        now,
      );
      this.sendWs(ws, { type: 'queued', mode, gameId: sel.gameId, rulesVersion: sel.rulesVersion, queuedAtMs: now });
      this.broadcastLobbyStatus();
      return;
    }

    if (this.countActiveMatches() >= this.maxConcurrentMatches()) {
      this.sendWs(ws, { type: 'error', code: 'UNAVAILABLE', message: 'Online play is temporarily unavailable' });
      return;
    }

    let matchOpts = { track: cleanTrack, carCount: cleanCars, level: cleanLevel };
    if (matchedCandidate.options_json) {
      try {
        const parsed = JSON.parse(matchedCandidate.options_json) as { track?: number; carCount?: number; level?: number };
        matchOpts = {
          track: parsed.track ?? cleanTrack,
          carCount: parsed.carCount ?? cleanCars,
          level: parsed.level ?? cleanLevel,
        };
      } catch {
        // fallback cleanly
      }
    }

    const oppId = matchedCandidate.user_id;
    this.sql.exec(`DELETE FROM queue WHERE user_id IN (?, ?)`, user.user_id, oppId);
    const matchId = this.createMatch(mode, sel.gameId, null, oppId, user.user_id, undefined, matchOpts);
    this.broadcastMatch(matchId);
    this.broadcastLobbyStatus();
    void this.scheduleNextAlarm();
  }

  private handleRoomCreate(
    user: UserRow,
    ws: WebSocket,
    rawGameId?: unknown,
    rawRulesVersion?: unknown,
    emberOpts?: { track?: unknown; carCount?: unknown; level?: unknown; coopRelay?: unknown },
  ): void {
    const sel = this.resolveGameSelection(rawGameId, rawRulesVersion);
    if (!sel.ok) {
      this.sendWs(ws, { type: 'error', code: sel.code, message: sel.message });
      return;
    }
    if (this.findActiveMatchForUser(user.user_id)) {
      this.sendWs(ws, { type: 'error', code: 'ACTIVE_MATCH', message: 'Finish your active match first.' });
      return;
    }
    if (this.countActiveMatches() >= this.maxConcurrentMatches()) {
      this.sendWs(ws, { type: 'error', code: 'UNAVAILABLE', message: 'Online play is temporarily unavailable' });
      return;
    }
    if (!this.checkRateLimit(`room_create:${user.user_id}`, 6, 60_000)) {
      this.sendWs(ws, { type: 'error', code: 'RATE_LIMITED', message: 'Too many rooms created. Wait a moment.' });
      return;
    }
    let code = generateRoomCode();
    for (let i = 0; i < 5; i++) {
      const exists = this.sql.exec<{ cnt: number }>(`SELECT COUNT(*) AS cnt FROM rooms WHERE room_code = ?`, code).one().cnt;
      if (exists === 0) break;
      code = generateRoomCode();
    }
    const cleanTrack = typeof emberOpts?.track === 'number' ? Math.max(0, Math.min(4, Math.trunc(emberOpts.track))) : 0;
    const cleanCars = typeof emberOpts?.carCount === 'number' ? Math.max(2, Math.min(6, Math.trunc(emberOpts.carCount))) : 4;
    const cleanLevel = typeof emberOpts?.level === 'number' ? Math.max(0, Math.min(2, Math.trunc(emberOpts.level))) : 1;
    const coopRelay = Boolean(emberOpts?.coopRelay);
    const optsJson = sel.gameId === 'ember' ? JSON.stringify({ track: cleanTrack, carCount: cleanCars, level: cleanLevel, coopRelay }) : null;
    const expires = this.now() + ROOM_TTL_MS;
    this.sql.exec(
      `INSERT INTO rooms (room_code, host_id, guest_id, game_id, rules_version, options_json, host_ready, guest_ready, active_match_id, expires_at_ms)
       VALUES (?, ?, NULL, ?, ?, ?, 0, 0, NULL, ?)`,
      code,
      user.user_id,
      sel.gameId,
      sel.rulesVersion,
      optsJson,
      expires,
    );
    this.sendRoomState(code);
    void this.scheduleNextAlarm();
  }

  private handleRoomJoin(user: UserRow, ws: WebSocket, rawCode: string, rawGameId?: unknown, rawRulesVersion?: unknown): void {
    if (!this.checkRateLimit(`room_join:${user.user_id}`, 10, 60_000)) {
      this.sendWs(ws, { type: 'error', code: 'RATE_LIMITED', message: 'Too many join attempts. Please wait.' });
      return;
    }
    const code = rawCode.trim().toUpperCase();
    const room = this.sql.exec<RoomRow>(`SELECT * FROM rooms WHERE room_code = ?`, code).toArray()[0];
    if (!room || room.expires_at_ms < this.now()) {
      this.sendWs(ws, { type: 'error', code: 'ROOM_NOT_FOUND', message: 'Room code expired or not found.' });
      return;
    }
    if (typeof rawGameId === 'string' && rawGameId.length > 0 && rawGameId !== room.game_id) {
      this.sendWs(ws, { type: 'error', code: 'GAME_MISMATCH', message: `This invite code is for ${room.game_id}, not ${rawGameId}.` });
      return;
    }
    if (typeof rawRulesVersion === 'number' && rawRulesVersion !== room.rules_version) {
      this.sendWs(ws, { type: 'error', code: 'RULES_VERSION_MISMATCH', message: 'Rules version mismatch.' });
      return;
    }
    if (room.host_id === user.user_id) {
      this.sendRoomState(code);
      return;
    }
    if (room.guest_id !== null && room.guest_id !== user.user_id) {
      this.sendWs(ws, { type: 'error', code: 'ROOM_FULL', message: 'Room is already full.' });
      return;
    }
    if (this.findActiveMatchForUser(user.user_id)) {
      this.sendWs(ws, { type: 'error', code: 'ACTIVE_MATCH', message: 'Finish your active match first.' });
      return;
    }
    if (this.isBlockedEitherWay(room.host_id, user.user_id)) {
      this.sendWs(ws, { type: 'error', code: 'BLOCKED', message: 'Unable to join this room.' });
      return;
    }
    this.sql.exec(`UPDATE rooms SET guest_id = ? WHERE room_code = ?`, user.user_id, code);
    this.sendRoomState(code);
  }

  private handleRoomReady(user: UserRow, ws: WebSocket, rawCode: string, ready: boolean): void {
    const code = rawCode.trim().toUpperCase();
    const room = this.sql.exec<RoomRow>(`SELECT * FROM rooms WHERE room_code = ?`, code).toArray()[0];
    if (!room || (room.host_id !== user.user_id && room.guest_id !== user.user_id)) {
      this.sendWs(ws, { type: 'error', code: 'UNAUTHORIZED', message: 'Not a member of this room.' });
      return;
    }
    if (room.host_id === user.user_id) {
      this.sql.exec(`UPDATE rooms SET host_ready = ? WHERE room_code = ?`, ready ? 1 : 0, code);
    } else {
      this.sql.exec(`UPDATE rooms SET guest_ready = ? WHERE room_code = ?`, ready ? 1 : 0, code);
    }
    const updated = this.sql.exec<RoomRow>(`SELECT * FROM rooms WHERE room_code = ?`, code).one();
    if (updated.guest_id && updated.host_ready === 1 && updated.guest_ready === 1 && !updated.active_match_id) {
      const gameId: OnlineGameId = isOnlineGameId(updated.game_id) ? updated.game_id : 'grid';
      let emberOpts: { track?: number; carCount?: number; level?: number; coopRelay?: boolean } | undefined;
      if (updated.options_json) {
        try {
          emberOpts = JSON.parse(updated.options_json) as { track?: number; carCount?: number; level?: number; coopRelay?: boolean };
        } catch {
          emberOpts = undefined;
        }
      }
      const matchId = this.createMatch('PRIVATE', gameId, code, updated.host_id, updated.guest_id, undefined, emberOpts);
      this.sql.exec(`UPDATE rooms SET active_match_id = ? WHERE room_code = ?`, matchId, code);
      this.broadcastMatch(matchId);
      void this.scheduleNextAlarm();
    } else {
      this.sendRoomState(code);
    }
  }

  private handleRoomLeave(user: UserRow, rawCode: string): void {
    const code = rawCode.trim().toUpperCase();
    const room = this.sql.exec<RoomRow>(`SELECT * FROM rooms WHERE room_code = ?`, code).toArray()[0];
    if (!room) return;
    if (room.host_id === user.user_id) {
      this.sql.exec(`DELETE FROM rooms WHERE room_code = ?`, code);
    } else if (room.guest_id === user.user_id) {
      this.sql.exec(`UPDATE rooms SET guest_id = NULL, guest_ready = 0 WHERE room_code = ?`, code);
      this.sendRoomState(code);
    }
  }

  private handleRoomSpectate(user: UserRow, ws: WebSocket, rawCode: string): void {
    const code = rawCode.trim().toUpperCase();
    const room = this.sql.exec<RoomRow>(`SELECT * FROM rooms WHERE room_code = ?`, code).toArray()[0];
    if (!room || !room.active_match_id || room.expires_at_ms < this.now()) {
      this.sendWs(ws, { type: 'error', code: 'ROOM_NOT_ACTIVE', message: 'Active match not found for that room code.' });
      return;
    }
    const match = this.sql.exec<MatchRow>(`SELECT * FROM matches WHERE match_id = ?`, room.active_match_id).toArray()[0];
    if (!match) return;
    const prev = (ws.deserializeAttachment() as WsAttachment | null) ?? { connId: generateShortId('c'), userId: user.user_id };
    ws.serializeAttachment({ ...prev, spectateMatchId: match.match_id });
    this.sendWs(ws, {
      type: 'spectate_joined',
      roomCode: code,
      matchId: match.match_id,
      snapshot: this.buildSnapshot(match, match.p1_id),
    });
  }

  private handleSabotageVote(user: UserRow, ws: WebSocket, matchId: string, rawKind: string): void {
    const kind = ['rain', 'oil', 'barrier', 'wind'].includes(rawKind) ? rawKind : 'rain';
    if (!this.checkRateLimit(`sabotage:${user.user_id}`, 1, 5_000)) {
      this.sendWs(ws, { type: 'error', code: 'RATE_LIMITED', message: 'Sabotage cooldown active (5s).' });
      return;
    }
    const match = this.sql.exec<MatchRow>(`SELECT * FROM matches WHERE match_id = ?`, matchId).toArray()[0];
    if (!match || match.status !== 'IN_PROGRESS') return;
    const payload = {
      type: 'sabotage_trigger',
      matchId,
      sabotageKind: kind,
      sabotageBy: user.display_name,
    };
    for (const sock of this.ctx.getWebSockets()) {
      const att = sock.deserializeAttachment() as WsAttachment | null;
      if (!att?.userId) continue;
      if (att.userId === match.p1_id || att.userId === match.p2_id || att.spectateMatchId === matchId) {
        this.sendWs(sock, payload);
      }
    }
  }

  private createMatch(
    mode: string,
    gameId: OnlineGameId,
    roomCode: string | null,
    p1Id: string,
    p2Id: string,
    firstSeatOverride?: number,
    emberOpts?: { track?: number; carCount?: number; level?: number; coopRelay?: boolean },
  ): string {
    const matchId = generateShortId('m');
    const now = this.now();
    const meta = ONLINE_GAME_META[gameId];
    // Chess opens on seat 0 (light pieces); alternate starter on rematches across board games
    const firstSeat = gameId === 'chess' || gameId === 'ember' ? 0 : (firstSeatOverride ?? (now & 1));
    const state = gameId === 'ember'
      ? createEmberOnlineState(emberOpts?.track ?? 0, emberOpts?.carCount ?? 4, emberOpts?.level ?? 1, emberOpts?.coopRelay ?? false)
      : (() => {
          const s = createArenaGame(gameId);
          s.turn = firstSeat;
          return s;
        })();

    this.sql.exec(
      `INSERT INTO matches (
         match_id, mode, game_id, rules_version, turn_duration_ms, first_seat,
         missed_p1, missed_p2, status, winner_seat, end_reason,
         room_code, p1_id, p2_id, state_json, turn_deadline_ms, updated_at_ms
       ) VALUES (?, ?, ?, ?, ?, ?, 0, 0, 'IN_PROGRESS', NULL, NULL, ?, ?, ?, ?, ?, ?)`,
      matchId,
      mode,
      gameId,
      meta.rulesVersion,
      meta.turnDurationMs,
      firstSeat,
      roomCode,
      p1Id,
      p2Id,
      JSON.stringify(state),
      now + meta.turnDurationMs,
      now,
    );
    return matchId;
  }

  private handleEmberFinish(user: UserRow, ws: WebSocket, msg: WsIncoming): void {
    const matchId = typeof msg.matchId === 'string' ? msg.matchId : '';
    const finishMillis = msg.finishMillis;
    const topSpeedKmh = typeof msg.topSpeedKmh === 'number' && Number.isFinite(msg.topSpeedKmh)
      ? Math.max(0, Math.min(320, Math.trunc(msg.topSpeedKmh)))
      : 0;
    if (!matchId || typeof finishMillis !== 'number' || !Number.isFinite(finishMillis) || finishMillis < 10_000 || finishMillis > 600_000) {
      this.sendWs(ws, { type: 'error', code: 'BAD_TIME', message: 'Invalid sprint finish time.' });
      return;
    }
    const match = this.sql.exec<MatchRow>(`SELECT * FROM matches WHERE match_id = ?`, matchId).toArray()[0];
    if (!match || match.game_id !== 'ember' || match.status !== 'IN_PROGRESS') return;
    const seat = match.p1_id === user.user_id ? 0 : match.p2_id === user.user_id ? 1 : -1;
    if (seat < 0) {
      this.sendWs(ws, { type: 'error', code: 'UNAUTHORIZED', message: 'Not a participant.' });
      return;
    }

    const st = JSON.parse(match.state_json) as EmberOnlineState;
    const cleanMs = Math.round(finishMillis);
    if (seat === 0 && st.p1FinishMs !== null) return;
    if (seat === 1 && st.p2FinishMs !== null) return;

    if (seat === 0) {
      st.p1FinishMs = cleanMs;
      st.p1TopKmh = topSpeedKmh;
    } else {
      st.p2FinishMs = cleanMs;
      st.p2TopKmh = topSpeedKmh;
    }
    st.ply += 1;

    const now = this.now();
    if (st.p1FinishMs !== null && st.p2FinishMs !== null) {
      const winnerSeat = st.p1FinishMs === st.p2FinishMs ? null : (st.p1FinishMs < st.p2FinishMs ? 0 : 1);
      const status = winnerSeat === null ? 'DRAW' : 'WIN';
      const endReason = winnerSeat === null ? 'DEAD_HEAT' : 'FASTEST_TIME';
      st.result = winnerSeat === null ? 2 : winnerSeat;
      st.reason = endReason;
      this.finalizeAndSaveMatch(match, st as unknown as ArenaEngineState, status, winnerSeat, endReason, match.missed_p1, match.missed_p2, now);
    } else {
      const nextDeadline = Math.min(now + 45_000, match.turn_deadline_ms ?? now + 45_000);
      this.sql.exec(
        `UPDATE matches SET state_json = ?, turn_deadline_ms = ?, updated_at_ms = ? WHERE match_id = ?`,
        JSON.stringify(st),
        nextDeadline,
        now,
        matchId,
      );
    }
    this.broadcastMatch(matchId);
    void this.scheduleNextAlarm();
  }

  private handleMove(user: UserRow, ws: WebSocket, msg: WsIncoming): void {
    const matchId = typeof msg.matchId === 'string' ? msg.matchId : '';
    const actionId = typeof msg.actionId === 'string' ? msg.actionId : '';
    const expectedVersion = msg.expectedVersion;

    if (!matchId || !actionId || typeof expectedVersion !== 'number') {
      this.sendWs(ws, { type: 'error', code: 'BAD_MOVE', message: 'Invalid move payload.' });
      return;
    }

    const match = this.sql.exec<MatchRow>(`SELECT * FROM matches WHERE match_id = ?`, matchId).toArray()[0];
    if (!match) {
      this.sendWs(ws, { type: 'error', code: 'MATCH_NOT_FOUND', message: 'Match not found.' });
      return;
    }
    if (match.game_id === 'ember') {
      this.sendWs(ws, { type: 'error', code: 'BAD_MOVE', message: 'Use ember_finish to submit sprint time.' });
      return;
    }
    if (typeof msg.gameId === 'string' && msg.gameId.length > 0 && msg.gameId !== match.game_id) {
      this.sendWs(ws, { type: 'error', code: 'GAME_MISMATCH', message: `Action gameId ${msg.gameId} does not match ${match.game_id}.` });
      return;
    }
    if (typeof msg.rulesVersion === 'number' && msg.rulesVersion !== match.rules_version) {
      this.sendWs(ws, { type: 'error', code: 'RULES_VERSION_MISMATCH', message: 'Rules version mismatch.' });
      return;
    }

    const mark: PlayerMark | null = match.p1_id === user.user_id ? 'P1' : match.p2_id === user.user_id ? 'P2' : null;
    if (!mark) {
      this.sendWs(ws, { type: 'error', code: 'UNAUTHORIZED', message: 'You are not a player in this match.' });
      return;
    }

    // Idempotent duplicate action guard (returns exact recorded outcome without rerolling dice!)
    const prior = this.sql.exec<{ response_json: string | null }>(
      `SELECT response_json FROM match_actions WHERE action_id = ? AND match_id = ?`,
      actionId,
      matchId,
    ).toArray()[0];
    if (prior) {
      let recordedDie: number | null = null;
      if (prior.response_json) {
        try {
          recordedDie = (JSON.parse(prior.response_json) as { rolledDie?: number | null }).rolledDie ?? null;
        } catch {
          recordedDie = null;
        }
      }
      this.sendSnapshotToUser(match, user.user_id, true, recordedDie);
      return;
    }

    const state = JSON.parse(match.state_json) as ArenaEngineState;
    if (match.status !== 'IN_PROGRESS' || state.result !== null) {
      this.sendWs(ws, {
        type: 'error',
        code: 'GAME_OVER',
        message: 'Move rejected: GAME_OVER',
        snapshot: this.buildSnapshot(match, user.user_id),
      });
      return;
    }

    if (expectedVersion !== state.ply) {
      this.sendWs(ws, {
        type: 'error',
        code: 'VERSION_MISMATCH',
        message: 'Board updated. Syncing latest state.',
        snapshot: this.buildSnapshot(match, user.user_id),
      });
      return;
    }

    const seatIndex = mark === 'P1' ? 0 : 1;
    if (state.turn !== seatIndex) {
      this.sendWs(ws, {
        type: 'error',
        code: 'WRONG_TURN',
        message: 'Move rejected: WRONG_TURN',
        snapshot: this.buildSnapshot(match, user.user_id),
      });
      return;
    }

    let clientAction: Record<string, unknown> | null = null;
    if (msg.action && typeof msg.action === 'object' && !Array.isArray(msg.action)) {
      clientAction = msg.action;
    } else if (match.game_id === 'grid' && typeof msg.row === 'number' && typeof msg.col === 'number') {
      if (msg.row < 0 || msg.row >= 7 || msg.col < 0 || msg.col >= 7 || !Number.isInteger(msg.row) || !Number.isInteger(msg.col)) {
        this.sendWs(ws, {
          type: 'error',
          code: 'OUT_OF_BOUNDS',
          message: 'Move rejected: OUT_OF_BOUNDS',
          snapshot: this.buildSnapshot(match, user.user_id),
        });
        return;
      }
      const idx = msg.row * 7 + msg.col;
      if (state.b[idx] !== 0) {
        this.sendWs(ws, {
          type: 'error',
          code: 'CELL_OCCUPIED',
          message: 'Move rejected: CELL_OCCUPIED',
          snapshot: this.buildSnapshot(match, user.user_id),
        });
        return;
      }
      clientAction = { to: idx };
    }

    if (!clientAction) {
      this.sendWs(ws, { type: 'error', code: 'BAD_MOVE', message: 'Invalid move payload.' });
      return;
    }

    const applied = applyServerAction(state, clientAction);
    if (!applied.ok) {
      this.sendWs(ws, {
        type: 'error',
        code: applied.code,
        message: applied.message,
        snapshot: this.buildSnapshot(match, user.user_id),
      });
      return;
    }

    const now = this.now();
    const missP1 = seatIndex === 0 ? 0 : match.missed_p1;
    const missP2 = seatIndex === 1 ? 0 : match.missed_p2;
    const rolledDie = applied.die ?? null;

    // Persist action + outcome + state BEFORE sending confirmation!
    this.sql.exec(
      `INSERT INTO match_actions (action_id, match_id, response_json, created_at_ms) VALUES (?, ?, ?, ?)`,
      actionId,
      matchId,
      JSON.stringify({ rolledDie, ply: applied.state.ply }),
      now,
    );

    if (applied.state.result !== null) {
      const status = applied.state.result === 2 ? 'DRAW' : 'WIN';
      const winnerSeat = applied.state.result === 2 ? null : applied.state.result;
      const endReason = match.game_id === 'grid'
        ? (applied.state.result === 2 ? 'BOARD_FULL' : 'FIVE_IN_A_ROW')
        : applied.state.reason.toUpperCase();
      this.finalizeAndSaveMatch(match, applied.state, status, winnerSeat, endReason, missP1, missP2, now);
    } else {
      this.sql.exec(
        `UPDATE matches SET state_json = ?, missed_p1 = ?, missed_p2 = ?, turn_deadline_ms = ?, updated_at_ms = ? WHERE match_id = ?`,
        JSON.stringify(applied.state),
        missP1,
        missP2,
        now + match.turn_duration_ms,
        now,
        matchId,
      );
    }

    this.broadcastMatch(matchId, rolledDie);
    void this.scheduleNextAlarm();
  }

  private handleResign(user: UserRow, ws: WebSocket, matchId: string): void {
    const match = this.sql.exec<MatchRow>(`SELECT * FROM matches WHERE match_id = ?`, matchId).toArray()[0];
    if (!match) return;
    const mark: PlayerMark | null = match.p1_id === user.user_id ? 'P1' : match.p2_id === user.user_id ? 'P2' : null;
    if (!mark) {
      this.sendWs(ws, { type: 'error', code: 'UNAUTHORIZED', message: 'Not a match participant.' });
      return;
    }
    const state = JSON.parse(match.state_json) as ArenaEngineState;
    if (match.status !== 'IN_PROGRESS' || state.result !== null) return;
    const winnerSeat = mark === 'P1' ? 1 : 0;
    this.finalizeAndSaveMatch(match, state, 'FORFEIT', winnerSeat, 'RESIGN', match.missed_p1, match.missed_p2, this.now());
    this.broadcastMatch(matchId);
    void this.scheduleNextAlarm();
  }

  private handleRematch(user: UserRow, ws: WebSocket, matchId: string): void {
    const match = this.sql.exec<MatchRow>(`SELECT * FROM matches WHERE match_id = ?`, matchId).toArray()[0];
    if (!match) return;
    const mark: PlayerMark | null = match.p1_id === user.user_id ? 'P1' : match.p2_id === user.user_id ? 'P2' : null;
    if (!mark) {
      this.sendWs(ws, { type: 'error', code: 'UNAUTHORIZED', message: 'Not a match participant.' });
      return;
    }
    if (match.status === 'IN_PROGRESS') return;

    const colName = mark === 'P1' ? 'rematch_p1' : 'rematch_p2';
    this.sql.exec(`UPDATE matches SET ${colName} = 1, updated_at_ms = ? WHERE match_id = ?`, this.now(), matchId);
    const updated = this.sql.exec<MatchRow>(`SELECT * FROM matches WHERE match_id = ?`, matchId).one();
    if (updated.rematch_p1 === 1 && updated.rematch_p2 === 1) {
      const gameId: OnlineGameId = isOnlineGameId(match.game_id) ? match.game_id : 'grid';
      const nextP1 = gameId === 'chess' ? match.p2_id : match.p1_id;
      const nextP2 = gameId === 'chess' ? match.p1_id : match.p2_id;
      const nextFirst = gameId === 'chess' || gameId === 'ember' ? 0 : (1 - match.first_seat);
      let emberOpts: { track?: number; carCount?: number; level?: number } | undefined;
      if (gameId === 'ember') {
        try {
          const prev = JSON.parse(match.state_json) as Partial<EmberOnlineState>;
          emberOpts = { track: prev.track ?? 0, carCount: prev.carCount ?? 4, level: prev.level ?? 1 };
        } catch {
          emberOpts = undefined;
        }
      }
      const nextMatchId = this.createMatch(match.mode, gameId, match.room_code, nextP1, nextP2, nextFirst, emberOpts);
      if (match.room_code) {
        this.sql.exec(`UPDATE rooms SET active_match_id = ? WHERE room_code = ?`, nextMatchId, match.room_code);
      }
      this.broadcastMatch(nextMatchId);
      void this.scheduleNextAlarm();
    } else {
      this.broadcastMatch(matchId);
    }
  }

  private handleUserDisconnected(userId: string, closingWs: WebSocket): void {
    const others = this.ctx.getWebSockets().filter((s) => {
      if (s === closingWs) return false;
      const a = s.deserializeAttachment() as WsAttachment | null;
      return a?.userId === userId;
    });
    if (others.length > 0) return;

    this.sql.exec(`DELETE FROM queue WHERE user_id = ?`, userId);
    this.broadcastLobbyStatus(closingWs);

    const match = this.findActiveMatchForUser(userId);
    if (!match || match.game_id === 'ember') return;
    const isP1 = match.p1_id === userId;
    const graceUsed = isP1 ? match.p1_grace_used === 1 : match.p2_grace_used === 1;
    const alreadyGrace = isP1 ? match.p1_disconnected_until_ms : match.p2_disconnected_until_ms;
    if (alreadyGrace !== null) return;

    const now = this.now();
    const state = JSON.parse(match.state_json) as ArenaEngineState;
    const remaining = match.turn_deadline_ms !== null ? Math.max(2000, match.turn_deadline_ms - now) : match.turn_duration_ms;

    if (!graceUsed) {
      const until = now + DISCONNECT_GRACE_MS;
      if (isP1) {
        this.sql.exec(
          `UPDATE matches SET p1_disconnected_until_ms = ?, p1_grace_used = 1, remaining_turn_ms_p1 = ?, turn_deadline_ms = ?, updated_at_ms = ? WHERE match_id = ?`,
          until,
          state.turn === 0 ? remaining : null,
          state.turn === 0 ? null : match.turn_deadline_ms,
          now,
          match.match_id,
        );
      } else {
        this.sql.exec(
          `UPDATE matches SET p2_disconnected_until_ms = ?, p2_grace_used = 1, remaining_turn_ms_p2 = ?, turn_deadline_ms = ?, updated_at_ms = ? WHERE match_id = ?`,
          until,
          state.turn === 1 ? remaining : null,
          state.turn === 1 ? null : match.turn_deadline_ms,
          now,
          match.match_id,
        );
      }
      this.broadcastMatch(match.match_id);
      void this.scheduleNextAlarm();
    } else {
      this.broadcastMatch(match.match_id);
    }
  }

  private handleUserReconnected(userId: string, ws: WebSocket): void {
    const match = this.findActiveMatchForUser(userId);
    if (!match) return;
    const isP1 = match.p1_id === userId;
    const now = this.now();
    const state = JSON.parse(match.state_json) as ArenaEngineState;

    if (isP1 && match.p1_disconnected_until_ms !== null) {
      const restoredDeadline = state.turn === 0
        ? now + (match.remaining_turn_ms_p1 ?? match.turn_duration_ms)
        : match.turn_deadline_ms;
      this.sql.exec(
        `UPDATE matches SET p1_disconnected_until_ms = NULL, remaining_turn_ms_p1 = NULL, turn_deadline_ms = ?, updated_at_ms = ? WHERE match_id = ?`,
        restoredDeadline,
        now,
        match.match_id,
      );
      this.broadcastMatch(match.match_id);
      void this.scheduleNextAlarm();
    } else if (!isP1 && match.p2_disconnected_until_ms !== null) {
      const restoredDeadline = state.turn === 1
        ? now + (match.remaining_turn_ms_p2 ?? match.turn_duration_ms)
        : match.turn_deadline_ms;
      this.sql.exec(
        `UPDATE matches SET p2_disconnected_until_ms = NULL, remaining_turn_ms_p2 = NULL, turn_deadline_ms = ?, updated_at_ms = ? WHERE match_id = ?`,
        restoredDeadline,
        now,
        match.match_id,
      );
      this.broadcastMatch(match.match_id);
      void this.scheduleNextAlarm();
    } else {
      this.sendSnapshotToUser(match, userId);
    }
    void ws;
  }

  // =========================================================================
  // Settlement: Exactly-Once Rewards, Per-Game Ranked Elo, Bounded History
  // =========================================================================

  private finalizeAndSaveMatch(
    match: MatchRow,
    finalState: ArenaEngineState,
    status: string,
    winnerSeat: number | null,
    endReason: string,
    missP1: number,
    missP2: number,
    now: number,
  ): void {
    if (match.rewards_settled === 1) return;

    const gameId: OnlineGameId = isOnlineGameId(match.game_id) ? match.game_id : 'grid';
    const meta = ONLINE_GAME_META[gameId];
    const p1 = this.sql.exec<UserRow>(`SELECT * FROM users WHERE user_id = ?`, match.p1_id).toArray()[0];
    const p2 = this.sql.exec<UserRow>(`SELECT * FROM users WHERE user_id = ?`, match.p2_id).toArray()[0];

    const r1 = p1 ? this.getGameStats(p1.user_id, gameId) : { rating: DEFAULT_RATING, wins: 0, losses: 0, draws: 0 };
    const r2 = p2 ? this.getGameStats(p2.user_id, gameId) : { rating: DEFAULT_RATING, wins: 0, losses: 0, draws: 0 };

    let deltaP1 = 0;
    let deltaP2 = 0;
    let newRatingP1 = r1.rating;
    let newRatingP2 = r2.rating;

    // Only public RANKED matches in non-dice games affect Elo rating!
    if (match.mode === 'RANKED' && meta.rankedEligible && p1 && p2 && status !== 'VOID_OUTAGE') {
      const scoreP1 = status === 'DRAW' ? 0.5 : winnerSeat === 0 ? 1 : 0;
      const elo = computeElo(r1.rating, r2.rating, scoreP1);
      deltaP1 = elo.deltaA;
      deltaP2 = elo.deltaB;
      newRatingP1 = elo.newRatingA;
      newRatingP2 = elo.newRatingB;
    }

    const coinsP1 =
      status === 'DRAW'
        ? REWARD_POLICY.ONLINE_DRAW_COINS
        : winnerSeat === 0
          ? REWARD_POLICY.ONLINE_WIN_COINS
          : 0;
    const coinsP2 =
      status === 'DRAW'
        ? REWARD_POLICY.ONLINE_DRAW_COINS
        : winnerSeat === 1
          ? REWARD_POLICY.ONLINE_WIN_COINS
          : 0;

    // Atomic match settlement guarded by rewards_settled = 0
    const freshRow = this.sql.exec<{ rewards_settled: number }>(
      `SELECT rewards_settled FROM matches WHERE match_id = ?`,
      match.match_id,
    ).toArray()[0];
    if (!freshRow || freshRow.rewards_settled === 1) return;

    this.sql.exec(
      `UPDATE matches
       SET state_json = ?, missed_p1 = ?, missed_p2 = ?, status = ?, winner_seat = ?, end_reason = ?,
           turn_deadline_ms = NULL, p1_disconnected_until_ms = NULL, p2_disconnected_until_ms = NULL,
           rating_delta_p1 = ?, rating_delta_p2 = ?, coins_p1 = ?, coins_p2 = ?, rewards_settled = 1, updated_at_ms = ?
       WHERE match_id = ? AND rewards_settled = 0`,
      JSON.stringify(finalState),
      missP1,
      missP2,
      status,
      winnerSeat,
      endReason,
      deltaP1,
      deltaP2,
      coinsP1,
      coinsP2,
      now,
      match.match_id,
    );

    if (p1) {
      const p1Win = winnerSeat === 0 ? 1 : 0;
      const p1Draw = status === 'DRAW' ? 1 : 0;
      const p1Loss = winnerSeat === 1 ? 1 : 0;
      this.creditCoinsOnce(`match:${match.match_id}:${p1.user_id}`, p1.user_id, coinsP1, `match_${match.mode}`, now);
      this.sql.exec(
        `INSERT INTO ratings (user_id, game_id, rating, wins, losses, draws, updated_at_ms)
         VALUES (?, ?, ?, ?, ?, ?, ?)
         ON CONFLICT(user_id, game_id) DO UPDATE SET
           rating = excluded.rating,
           wins = ratings.wins + excluded.wins,
           losses = ratings.losses + excluded.losses,
           draws = ratings.draws + excluded.draws,
           updated_at_ms = excluded.updated_at_ms`,
        p1.user_id, gameId, newRatingP1, p1Win, p1Loss, p1Draw, now,
      );
      this.sql.exec(
        `UPDATE users SET rating = CASE WHEN ? = 'grid' THEN ? ELSE rating END,
         wins = wins + ?, losses = losses + ?, draws = draws + ?, updated_at_ms = ? WHERE user_id = ?`,
        gameId, newRatingP1, p1Win, p1Loss, p1Draw, now, p1.user_id,
      );
      this.insertBoundedHistory(p1.user_id, match.match_id, gameId, match.mode, p2?.display_name ?? 'Opponent',
        status === 'DRAW' ? 'DRAW' : p1Win ? 'WIN' : 'LOSS', endReason, deltaP1, coinsP1, now);
    }

    if (p2) {
      const p2Win = winnerSeat === 1 ? 1 : 0;
      const p2Draw = status === 'DRAW' ? 1 : 0;
      const p2Loss = winnerSeat === 0 ? 1 : 0;
      this.creditCoinsOnce(`match:${match.match_id}:${p2.user_id}`, p2.user_id, coinsP2, `match_${match.mode}`, now);
      this.sql.exec(
        `INSERT INTO ratings (user_id, game_id, rating, wins, losses, draws, updated_at_ms)
         VALUES (?, ?, ?, ?, ?, ?, ?)
         ON CONFLICT(user_id, game_id) DO UPDATE SET
           rating = excluded.rating,
           wins = ratings.wins + excluded.wins,
           losses = ratings.losses + excluded.losses,
           draws = ratings.draws + excluded.draws,
           updated_at_ms = excluded.updated_at_ms`,
        p2.user_id, gameId, newRatingP2, p2Win, p2Loss, p2Draw, now,
      );
      this.sql.exec(
        `UPDATE users SET rating = CASE WHEN ? = 'grid' THEN ? ELSE rating END,
         wins = wins + ?, losses = losses + ?, draws = draws + ?, updated_at_ms = ? WHERE user_id = ?`,
        gameId, newRatingP2, p2Win, p2Loss, p2Draw, now, p2.user_id,
      );
      this.insertBoundedHistory(p2.user_id, match.match_id, gameId, match.mode, p1?.display_name ?? 'Opponent',
        status === 'DRAW' ? 'DRAW' : p2Win ? 'WIN' : 'LOSS', endReason, deltaP2, coinsP2, now);
    }
  }

  private creditCoinsOnce(key: string, userId: string, amount: number, reason: string, now: number): void {
    if (amount <= 0) return;
    const exists = this.sql.exec<{ cnt: number }>(
      `SELECT COUNT(*) AS cnt FROM reward_ledger WHERE idempotency_key = ?`,
      key,
    ).one().cnt;
    if (exists > 0) return;
    this.sql.exec(
      `INSERT INTO reward_ledger (idempotency_key, user_id, amount, reason, created_at_ms) VALUES (?, ?, ?, ?, ?)`,
      key, userId, amount, reason, now,
    );
    this.sql.exec(`UPDATE users SET coins = coins + ?, updated_at_ms = ? WHERE user_id = ?`, amount, now, userId);
  }

  private recordHistoryOnly(match: MatchRow, result: string, endReason: string | null): void {
    const now = this.now();
    const p1 = this.sql.exec<UserRow>(`SELECT * FROM users WHERE user_id = ?`, match.p1_id).toArray()[0];
    const p2 = this.sql.exec<UserRow>(`SELECT * FROM users WHERE user_id = ?`, match.p2_id).toArray()[0];
    const gid = match.game_id ?? 'grid';
    if (p1) this.insertBoundedHistory(p1.user_id, match.match_id, gid, match.mode, p2?.display_name ?? 'Opponent', result, endReason, 0, 0, now);
    if (p2) this.insertBoundedHistory(p2.user_id, match.match_id, gid, match.mode, p1?.display_name ?? 'Opponent', result, endReason, 0, 0, now);
  }

  private insertBoundedHistory(
    userId: string,
    matchId: string,
    gameId: string,
    mode: string,
    opponentName: string,
    result: string,
    endReason: string | null,
    ratingDelta: number,
    coinsAwarded: number,
    endedAtMs: number,
  ): void {
    this.sql.exec(
      `INSERT INTO history (user_id, match_id, game_id, mode, opponent_name, result, end_reason, rating_delta, coins_awarded, ended_at_ms)
       VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)`,
      userId, matchId, gameId, mode, opponentName, result, endReason, ratingDelta, coinsAwarded, endedAtMs,
    );
    const keep = this.maxHistory();
    this.sql.exec(
      `DELETE FROM history WHERE user_id = ? AND id NOT IN (
         SELECT id FROM history WHERE user_id = ? ORDER BY ended_at_ms DESC LIMIT ?
       )`,
      userId, userId, keep,
    );
  }

  // =========================================================================
  // Outbound Serialization
  // =========================================================================

  private buildSnapshot(match: MatchRow, forUserId: string, rolledDie: number | null = null) {
    const p1 = this.sql.exec<UserRow>(`SELECT * FROM users WHERE user_id = ?`, match.p1_id).toArray()[0];
    const p2 = this.sql.exec<UserRow>(`SELECT * FROM users WHERE user_id = ?`, match.p2_id).toArray()[0];
    const rawState = JSON.parse(match.state_json) as Record<string, unknown>;
    const gameId: OnlineGameId = isOnlineGameId(match.game_id) ? match.game_id : 'grid';
    const isEmber = gameId === 'ember';
    const emberState = isEmber ? (rawState as unknown as EmberOnlineState) : null;
    const arenaState = isEmber ? null : (rawState as unknown as ArenaEngineState);
    const isP1 = forUserId === match.p1_id;
    const winnerMark: PlayerMark | null = match.winner_seat === 0 ? 'P1' : match.winner_seat === 1 ? 'P2' : null;
    const currentTurn = isEmber ? 0 : (arenaState?.turn ?? 0);
    const plyCount = isEmber ? (emberState?.ply ?? 0) : (arenaState?.ply ?? 0);
    const currentMark: PlayerMark | null = match.status === 'IN_PROGRESS' ? (currentTurn === 0 ? 'P1' : 'P2') : null;
    const firstMark: PlayerMark = match.first_seat === 0 ? 'P1' : 'P2';
    const lastObj = arenaState?.last as Record<string, unknown> | null | undefined;
    const lastTo = lastObj && typeof lastObj.to === 'number' ? lastObj.to : null;
    const winIndices = Array.isArray(arenaState?.line) ? (arenaState.line as number[]) : [];

    const p1GameRating = this.getGameStats(match.p1_id, gameId).rating;
    const p2GameRating = this.getGameStats(match.p2_id, gameId).rating;

    // Backwards-compatible Grid view + full typed `arenaState` / `emberState`
    const legacyState = {
      boardSize: gameId === 'grid' ? 7 : 0,
      connectLength: gameId === 'grid' ? 5 : 0,
      cells: gameId === 'grid' ? (arenaState?.b ?? []) : [],
      firstPlayer: firstMark,
      currentPlayer: currentMark,
      status: match.status,
      winner: winnerMark,
      endReason: match.end_reason,
      winningLine: gameId === 'grid' ? winIndices.map((idx) => ({ row: Math.floor(idx / 7), col: idx % 7 })) : [],
      lastMove: gameId === 'grid' && lastTo !== null ? { row: Math.floor(lastTo / 7), col: lastTo % 7 } : null,
      moveCount: plyCount,
      version: plyCount,
      missedTurnsP1: match.missed_p1,
      missedTurnsP2: match.missed_p2,
    };

    return {
      matchId: match.match_id,
      mode: match.mode,
      gameId,
      rulesVersion: match.rules_version,
      turnDurationMs: match.turn_duration_ms,
      rolledDie,
      roomCode: match.room_code,
      playerP1Id: match.p1_id,
      playerP1Name: p1?.display_name ?? 'Player 1',
      playerP1Rating: p1GameRating,
      playerP2Id: match.p2_id,
      playerP2Name: p2?.display_name ?? 'Player 2',
      playerP2Rating: p2GameRating,
      yourMark: isP1 ? 'P1' : 'P2',
      state: legacyState,
      arenaState,
      emberState,
      turnDeadlineMs: match.turn_deadline_ms,
      serverNowMs: this.now(),
      p1DisconnectedUntilMs: match.p1_disconnected_until_ms,
      p2DisconnectedUntilMs: match.p2_disconnected_until_ms,
      p1DisconnectGraceUsed: match.p1_grace_used === 1,
      p2DisconnectGraceUsed: match.p2_grace_used === 1,
      rematchP1: match.rematch_p1 === 1,
      rematchP2: match.rematch_p2 === 1,
      ratingDeltaP1: match.rating_delta_p1,
      ratingDeltaP2: match.rating_delta_p2,
      coinsAwardedYou: isP1 ? match.coins_p1 : match.coins_p2,
    };
  }

  private broadcastMatch(matchId: string, rolledDie: number | null = null): void {
    const match = this.sql.exec<MatchRow>(`SELECT * FROM matches WHERE match_id = ?`, matchId).toArray()[0];
    if (!match) return;
    this.sendSnapshotToUser(match, match.p1_id, false, rolledDie);
    this.sendSnapshotToUser(match, match.p2_id, false, rolledDie);
  }

  private sendSnapshotToUser(match: MatchRow, userId: string, duplicate = false, rolledDie: number | null = null): void {
    const snapshot = this.buildSnapshot(match, userId, rolledDie);
    const isActiveEmber = match.game_id === 'ember' && match.status === 'IN_PROGRESS';
    const oppId = userId === match.p1_id ? match.p2_id : match.p1_id;
    const myName = userId === match.p1_id ? snapshot.playerP1Name : snapshot.playerP2Name;
    for (const ws of this.ctx.getWebSockets()) {
      const att = ws.deserializeAttachment() as WsAttachment | null;
      if (att?.userId === userId) {
        if (isActiveEmber) {
          ws.serializeAttachment({ ...att, activeEmberMatchId: match.match_id, activeEmberOppId: oppId, activeEmberName: myName });
        } else if (att.activeEmberMatchId === match.match_id) {
          ws.serializeAttachment({ ...att, activeEmberMatchId: null, activeEmberOppId: null, activeEmberName: null });
        }
        this.sendWs(ws, { type: 'match_state', snapshot, duplicate });
      } else if (att?.spectateMatchId === match.match_id) {
        this.sendWs(ws, { type: 'match_state', snapshot, duplicate });
      }
    }
  }

  private forwardEmberPose(
    senderWs: WebSocket,
    senderId: string,
    senderName: string,
    matchId: string,
    oppId: string,
    msg: WsIncoming,
  ): void {
    const payload = {
      type: 'ember_pose',
      matchId,
      userId: senderId,
      displayName: senderName,
      carId: typeof msg.carId === 'string' && msg.carId.length > 0 ? msg.carId.slice(0, 32) : 'gt_ember',
      s: typeof msg.s === 'number' && Number.isFinite(msg.s) ? msg.s : 0,
      x: typeof msg.x === 'number' && Number.isFinite(msg.x) ? Math.max(-8, Math.min(8, msg.x)) : 0,
      v: typeof msg.v === 'number' && Number.isFinite(msg.v) ? Math.max(0, Math.min(120, msg.v)) : 0,
      yaw: typeof msg.yaw === 'number' && Number.isFinite(msg.yaw) ? Math.max(-3.2, Math.min(3.2, msg.yaw)) : 0,
      roll: typeof msg.roll === 'number' && Number.isFinite(msg.roll) ? Math.max(-1, Math.min(1, msg.roll)) : 0,
      steer: typeof msg.steer === 'number' && Number.isFinite(msg.steer) ? Math.max(-1, Math.min(1, msg.steer)) : 0,
      jumpY: typeof msg.jumpY === 'number' && Number.isFinite(msg.jumpY) ? Math.max(0, Math.min(20, msg.jumpY)) : 0,
      brake: Boolean(msg.brake),
      boost: Boolean(msg.boost),
    };
    for (const sock of this.ctx.getWebSockets()) {
      if (sock === senderWs) continue;
      const sa = sock.deserializeAttachment() as WsAttachment | null;
      if (!sa) continue;
      if (sa.userId === oppId || sa.spectateMatchId === matchId) {
        this.sendWs(sock, payload);
      }
    }
  }

  private handleEmberPoseRelay(user: UserRow, ws: WebSocket, att: WsAttachment, msg: WsIncoming): void {
    const active = this.findActiveMatchForUser(user.user_id);
    if (!active || active.game_id !== 'ember') return;
    const oppId = active.p1_id === user.user_id ? active.p2_id : active.p1_id;
    ws.serializeAttachment({ ...att, activeEmberMatchId: active.match_id, activeEmberOppId: oppId, activeEmberName: user.display_name });
    this.forwardEmberPose(ws, user.user_id, user.display_name, active.match_id, oppId, msg);
  }

  private sendRoomState(roomCode: string): void {
    const room = this.sql.exec<RoomRow>(`SELECT * FROM rooms WHERE room_code = ?`, roomCode).toArray()[0];
    if (!room) return;
    const host = this.sql.exec<UserRow>(`SELECT display_name FROM users WHERE user_id = ?`, room.host_id).toArray()[0];
    const guest = room.guest_id
      ? this.sql.exec<UserRow>(`SELECT display_name FROM users WHERE user_id = ?`, room.guest_id).toArray()[0]
      : null;
    const payload = {
      type: 'room_state',
      roomCode: room.room_code,
      gameId: room.game_id,
      rulesVersion: room.rules_version,
      hostName: host?.display_name ?? null,
      guestName: guest?.display_name ?? null,
      hostReady: room.host_ready === 1,
      guestReady: room.guest_ready === 1,
      expiresAtMs: room.expires_at_ms,
    };
    for (const ws of this.ctx.getWebSockets()) {
      const att = ws.deserializeAttachment() as WsAttachment | null;
      if (att?.userId === room.host_id || (room.guest_id && att?.userId === room.guest_id)) {
        this.sendWs(ws, payload);
      }
    }
  }

  private getOnlineUserIdSet(excludeWs?: WebSocket): Set<string> {
    const connected = new Set<string>();
    for (const ws of this.ctx.getWebSockets()) {
      if (ws === excludeWs) continue;
      const stateVal = (ws as unknown as { readyState?: number }).readyState;
      if (typeof stateVal === 'number' && stateVal !== 1) continue;
      const att = ws.deserializeAttachment() as WsAttachment | null;
      if (att?.userId) connected.add(att.userId);
    }
    return connected;
  }

  private buildInviteListsForUser(userId: string): {
    incoming: Array<{
      inviteId: string;
      fromUserId: string;
      fromName: string;
      toUserId: string;
      toName: string;
      gameId: string;
      emberTrack: number;
      emberCarCount: number;
      emberLevel: number;
      coopRelay: boolean;
      expiresAtMs: number;
    }>;
    outgoing: Array<{
      inviteId: string;
      fromUserId: string;
      fromName: string;
      toUserId: string;
      toName: string;
      gameId: string;
      emberTrack: number;
      emberCarCount: number;
      emberLevel: number;
      coopRelay: boolean;
      expiresAtMs: number;
    }>;
  } {
    const now = this.now();
    const mapRow = (r: {
      invite_id: string;
      from_user_id: string;
      from_name: string;
      to_user_id: string;
      to_name: string;
      game_id: string;
      options_json: string | null;
      expires_at_ms: number;
    }) => {
      let opts: { track?: number; carCount?: number; level?: number; coopRelay?: boolean } = {};
      if (r.options_json) {
        try {
          opts = JSON.parse(r.options_json) as typeof opts;
        } catch {
          opts = {};
        }
      }
      return {
        inviteId: r.invite_id,
        fromUserId: r.from_user_id,
        fromName: r.from_name,
        toUserId: r.to_user_id,
        toName: r.to_name,
        gameId: r.game_id,
        emberTrack: opts.track ?? 0,
        emberCarCount: opts.carCount ?? 4,
        emberLevel: opts.level ?? 1,
        coopRelay: Boolean(opts.coopRelay),
        expiresAtMs: r.expires_at_ms,
      };
    };
    const incomingRows = this.sql.exec<{
      invite_id: string; from_user_id: string; from_name: string; to_user_id: string; to_name: string;
      game_id: string; options_json: string | null; expires_at_ms: number;
    }>(
      `SELECT i.invite_id, i.from_user_id, u1.display_name AS from_name, i.to_user_id, u2.display_name AS to_name,
              i.game_id, i.options_json, i.expires_at_ms
       FROM match_invites i
       JOIN users u1 ON u1.user_id = i.from_user_id
       JOIN users u2 ON u2.user_id = i.to_user_id
       WHERE i.to_user_id = ? AND i.status = 'PENDING' AND i.expires_at_ms >= ?
       ORDER BY i.created_at_ms DESC LIMIT 12`,
      userId,
      now,
    ).toArray();
    const outgoingRows = this.sql.exec<{
      invite_id: string; from_user_id: string; from_name: string; to_user_id: string; to_name: string;
      game_id: string; options_json: string | null; expires_at_ms: number;
    }>(
      `SELECT i.invite_id, i.from_user_id, u1.display_name AS from_name, i.to_user_id, u2.display_name AS to_name,
              i.game_id, i.options_json, i.expires_at_ms
       FROM match_invites i
       JOIN users u1 ON u1.user_id = i.from_user_id
       JOIN users u2 ON u2.user_id = i.to_user_id
       WHERE i.from_user_id = ? AND i.status = 'PENDING' AND i.expires_at_ms >= ?
       ORDER BY i.created_at_ms DESC LIMIT 12`,
      userId,
      now,
    ).toArray();
    return {
      incoming: incomingRows.map(mapRow),
      outgoing: outgoingRows.map(mapRow),
    };
  }

  private sendInviteStateToUser(userId: string): void {
    const lists = this.buildInviteListsForUser(userId);
    const payload = {
      type: 'invite_state',
      incomingInvites: lists.incoming,
      outgoingInvites: lists.outgoing,
    };
    for (const ws of this.ctx.getWebSockets()) {
      const att = ws.deserializeAttachment() as WsAttachment | null;
      if (att?.userId === userId) this.sendWs(ws, payload);
    }
  }

  private handleInviteSend(user: UserRow, ws: WebSocket, msg: WsIncoming): void {
    if (!this.checkRateLimit(`invite:${user.user_id}`, 5, 30_000)) {
      this.sendWs(ws, { type: 'error', code: 'RATE_LIMITED', message: 'Please wait before sending another invite.' });
      return;
    }
    const targetId = typeof msg.targetUserId === 'string' ? msg.targetUserId.trim() : '';
    if (!targetId || targetId === user.user_id) {
      this.sendWs(ws, { type: 'error', code: 'BAD_TARGET', message: 'Choose another player to invite.' });
      return;
    }
    const target = this.sql.exec<UserRow>(`SELECT user_id, display_name FROM users WHERE user_id = ?`, targetId).toArray()[0];
    if (!target) {
      this.sendWs(ws, { type: 'error', code: 'NOT_FOUND', message: 'Player not found.' });
      return;
    }
    if (this.isBlockedEitherWay(user.user_id, targetId)) {
      this.sendWs(ws, { type: 'error', code: 'BLOCKED', message: 'Unable to invite this player.' });
      return;
    }
    if (this.findActiveMatchForUser(user.user_id)) {
      this.sendWs(ws, { type: 'error', code: 'ACTIVE_MATCH', message: 'Finish your current match first.' });
      return;
    }
    if (this.findActiveMatchForUser(targetId)) {
      this.sendWs(ws, { type: 'error', code: 'TARGET_BUSY', message: `${target.display_name} is already in a match.` });
      return;
    }
    const sel = this.resolveGameSelection(msg.gameId, msg.rulesVersion);
    if (!sel.ok) {
      this.sendWs(ws, { type: 'error', code: sel.code, message: sel.message });
      return;
    }
    const cleanTrack = typeof msg.emberTrack === 'number' ? Math.max(0, Math.min(4, Math.trunc(msg.emberTrack))) : 0;
    const cleanCars = typeof msg.emberCarCount === 'number' ? Math.max(2, Math.min(6, Math.trunc(msg.emberCarCount))) : 4;
    const cleanLevel = typeof msg.emberLevel === 'number' ? Math.max(0, Math.min(2, Math.trunc(msg.emberLevel))) : 1;
    const coopRelay = Boolean(msg.coopRelay);
    const optsJson = sel.gameId === 'ember' ? JSON.stringify({ track: cleanTrack, carCount: cleanCars, level: cleanLevel, coopRelay }) : null;
    const now = this.now();
    this.sql.exec(
      `UPDATE match_invites SET status = 'REPLACED' WHERE from_user_id = ? AND to_user_id = ? AND game_id = ? AND status = 'PENDING'`,
      user.user_id,
      targetId,
      sel.gameId,
    );
    const inviteId = generateShortId('inv');
    this.sql.exec(
      `INSERT INTO match_invites (invite_id, from_user_id, to_user_id, game_id, options_json, status, created_at_ms, expires_at_ms)
       VALUES (?, ?, ?, ?, ?, 'PENDING', ?, ?)`,
      inviteId,
      user.user_id,
      targetId,
      sel.gameId,
      optsJson,
      now,
      now + INVITE_TTL_MS,
    );
    this.sendInviteStateToUser(user.user_id);
    this.sendInviteStateToUser(targetId);
  }

  private handleInviteAccept(user: UserRow, ws: WebSocket, rawInviteId: string): void {
    const inviteId = rawInviteId.trim();
    if (!inviteId) return;
    const now = this.now();
    const inv = this.sql.exec<{
      invite_id: string;
      from_user_id: string;
      to_user_id: string;
      game_id: string;
      options_json: string | null;
      status: string;
      expires_at_ms: number;
    }>(`SELECT * FROM match_invites WHERE invite_id = ?`, inviteId).toArray()[0];
    if (!inv || inv.to_user_id !== user.user_id || inv.status !== 'PENDING' || inv.expires_at_ms < now) {
      this.sendWs(ws, { type: 'error', code: 'INVITE_EXPIRED', message: 'That match invite has expired.' });
      this.sendInviteStateToUser(user.user_id);
      return;
    }
    if (this.isBlockedEitherWay(inv.from_user_id, user.user_id)) {
      this.sql.exec(`UPDATE match_invites SET status = 'CANCELLED' WHERE invite_id = ?`, inviteId);
      this.sendWs(ws, { type: 'error', code: 'BLOCKED', message: 'Unable to start this match.' });
      this.sendInviteStateToUser(user.user_id);
      this.sendInviteStateToUser(inv.from_user_id);
      return;
    }
    if (this.countActiveMatches() >= this.maxConcurrentMatches()) {
      this.sendWs(ws, { type: 'error', code: 'CAPACITY', message: 'Server is busy right now. Try again shortly.' });
      return;
    }
    if (this.findActiveMatchForUser(user.user_id) || this.findActiveMatchForUser(inv.from_user_id)) {
      this.sendWs(ws, { type: 'error', code: 'ACTIVE_MATCH', message: 'One of the players is already in a match.' });
      return;
    }
    this.sql.exec(`UPDATE match_invites SET status = 'ACCEPTED' WHERE invite_id = ?`, inviteId);
    this.sql.exec(`DELETE FROM queue WHERE user_id IN (?, ?)`, inv.from_user_id, user.user_id);
    const gameId: OnlineGameId = isOnlineGameId(inv.game_id) ? inv.game_id : 'grid';
    let emberOpts: { track?: number; carCount?: number; level?: number; coopRelay?: boolean } | undefined;
    if (inv.options_json) {
      try {
        emberOpts = JSON.parse(inv.options_json) as typeof emberOpts;
      } catch {
        emberOpts = undefined;
      }
    }
    const matchId = this.createMatch('PRIVATE', gameId, null, inv.from_user_id, user.user_id, undefined, emberOpts);
    this.broadcastMatch(matchId);
    this.sendInviteStateToUser(inv.from_user_id);
    this.sendInviteStateToUser(user.user_id);
    this.broadcastLobbyStatus();
    void this.scheduleNextAlarm();
  }

  private handleInviteDecline(user: UserRow, _ws: WebSocket, rawInviteId: string): void {
    const inviteId = rawInviteId.trim();
    if (!inviteId) return;
    const inv = this.sql.exec<{ invite_id: string; from_user_id: string; to_user_id: string; status: string }>(
      `SELECT invite_id, from_user_id, to_user_id, status FROM match_invites WHERE invite_id = ?`,
      inviteId,
    ).toArray()[0];
    if (!inv || inv.status !== 'PENDING') return;
    if (inv.from_user_id !== user.user_id && inv.to_user_id !== user.user_id) return;
    const nextStatus = inv.from_user_id === user.user_id ? 'CANCELLED' : 'DECLINED';
    this.sql.exec(`UPDATE match_invites SET status = ? WHERE invite_id = ?`, nextStatus, inviteId);
    this.sendInviteStateToUser(inv.from_user_id);
    this.sendInviteStateToUser(inv.to_user_id);
  }

  private sendWs(ws: WebSocket, payload: unknown): void {
    try {
      ws.send(JSON.stringify(payload));
    } catch {
      // Closed socket cleaned up by webSocketClose
    }
  }
}
