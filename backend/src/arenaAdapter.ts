import Arena from './arenaRules.js';

export type ArenaGameId = 'grid' | 'chess' | 'ludo' | 'checkers' | 'boxes' | 'snakes';
export type OnlineGameId = ArenaGameId | 'ember';

export const ARENA_GAME_META: Record<ArenaGameId, { rulesVersion: number; rankedEligible: boolean; turnDurationMs: number; isDice: boolean }> = {
  grid: { rulesVersion: 1, rankedEligible: true, turnDurationMs: 20_000, isDice: false },
  chess: { rulesVersion: 1, rankedEligible: true, turnDurationMs: 60_000, isDice: false },
  ludo: { rulesVersion: 1, rankedEligible: false, turnDurationMs: 20_000, isDice: true },
  checkers: { rulesVersion: 1, rankedEligible: true, turnDurationMs: 20_000, isDice: false },
  boxes: { rulesVersion: 1, rankedEligible: true, turnDurationMs: 20_000, isDice: false },
  snakes: { rulesVersion: 1, rankedEligible: false, turnDurationMs: 20_000, isDice: true },
};

export const ONLINE_GAME_META: Record<OnlineGameId, { rulesVersion: number; rankedEligible: boolean; turnDurationMs: number; isDice: boolean }> = {
  ...ARENA_GAME_META,
  ember: { rulesVersion: 1, rankedEligible: false, turnDurationMs: 180_000, isDice: false },
};

export function isArenaGameId(v: unknown): v is ArenaGameId {
  return typeof v === 'string' && v in ARENA_GAME_META;
}

export function isOnlineGameId(v: unknown): v is OnlineGameId {
  return typeof v === 'string' && v in ONLINE_GAME_META;
}

export interface EmberOnlineState {
  id: 'ember';
  v: 1;
  track: number;
  carCount: number;
  level: number;
  coopRelay: boolean;
  p1FinishMs: number | null;
  p2FinishMs: number | null;
  p1TopKmh: number;
  p2TopKmh: number;
  ply: number;
  turn: number;
  result: number | null;
  reason: string;
  b: number[];
}

export function createEmberOnlineState(track = 0, carCount = 4, level = 1, coopRelay = false): EmberOnlineState {
  return {
    id: 'ember',
    v: 1,
    track: Math.max(0, Math.min(4, Math.trunc(track))),
    carCount: Math.max(2, Math.min(6, Math.trunc(carCount))),
    level: Math.max(0, Math.min(2, Math.trunc(level))),
    coopRelay: Boolean(coopRelay),
    p1FinishMs: null,
    p2FinishMs: null,
    p1TopKmh: 0,
    p2TopKmh: 0,
    ply: 0,
    turn: 0,
    result: null,
    reason: '',
    b: [],
  };
}

export interface ArenaEngineState {
  id: ArenaGameId;
  v: number;
  ply: number;
  turn: number;
  result: number | null;
  reason: string;
  b: number[];
  [key: string]: unknown;
}

export function createArenaGame(gameId: ArenaGameId): ArenaEngineState {
  return Arena.create(gameId) as ArenaEngineState;
}

export function listLegalActions(state: ArenaEngineState): Array<Record<string, unknown>> {
  return Arena.actions(state) as Array<Record<string, unknown>>;
}

/**
 * Authoritative server-side move/roll application.
 * - Rejects forged dice (`die` must NEVER be accepted from client payload).
 * - Computes canonical action (captures, castling rook, en passant) exclusively from server legal list.
 * - Uses CSPRNG `crypto.getRandomValues` for fair uniform 1..6 dice rolls.
 */
export function applyServerAction(
  state: ArenaEngineState,
  clientAction: Record<string, unknown>,
  serverDieOverride?: number,
): { ok: true; state: ArenaEngineState; die?: number } | { ok: false; code: string; message: string } {
  if (!clientAction || typeof clientAction !== 'object' || Array.isArray(clientAction)) {
    return { ok: false, code: 'BAD_ACTION', message: 'Action must be an object.' };
  }
  if ('die' in clientAction) {
    return { ok: false, code: 'FORGED_DIE', message: 'Clients may not specify a die value.' };
  }
  const legal = listLegalActions(state);
  const canonical = legal.find((a) => {
    const ak = Object.keys(a);
    const ck = Object.keys(clientAction);
    return ak.length === ck.length && ak.every((k) => Object.prototype.hasOwnProperty.call(clientAction, k) && a[k] === clientAction[k]);
  });
  if (!canonical) {
    return { ok: false, code: 'ILLEGAL_ACTION', message: 'Requested action is not legal in current state.' };
  }
  const needsRoll = canonical.roll === true;
  let rolled: number | undefined;
  if (needsRoll) {
    if (serverDieOverride !== undefined) {
      rolled = serverDieOverride;
    } else {
      const buf = new Uint8Array(1);
      // Rejection sampling prevents modulo bias across 1..6
      do {
        crypto.getRandomValues(buf);
      } while (buf[0] >= 252);
      rolled = (buf[0] % 6) + 1;
    }
  }
  const next = Arena.apply(state, canonical, rolled) as ArenaEngineState;
  return { ok: true, state: next, die: rolled };
}
