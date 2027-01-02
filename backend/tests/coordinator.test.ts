import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { DatabaseSync } from 'node:sqlite';
import { DuelArenaCoordinator, type Env } from '../src/coordinator';

class FakeWebSocket {
  public sent: Array<Record<string, unknown>> = [];
  public closedCode: number | null = null;
  private attachment: unknown = null;

  send(data: string) {
    this.sent.push(JSON.parse(data));
  }
  close(code = 1000) {
    this.closedCode = code;
  }
  serializeAttachment(val: unknown) {
    this.attachment = structuredClone(val);
  }
  deserializeAttachment() {
    return this.attachment ? structuredClone(this.attachment) : null;
  }
  lastOf(type: string) {
    for (let i = this.sent.length - 1; i >= 0; i--) {
      if (this.sent[i].type === type) return this.sent[i];
    }
    return undefined;
  }
}

function createHarness(envOverrides: Partial<Env> = {}) {
  const db = new DatabaseSync(':memory:');
  db.exec('PRAGMA foreign_keys = ON;');
  let scheduledAlarm: number | null = null;
  const sockets: FakeWebSocket[] = [];

  const sqlAdapter = {
    exec<T = Record<string, unknown>>(query: string, ...bindings: unknown[]) {
      const stmt = db.prepare(query);
      const isSelect = /^\s*(SELECT|PRAGMA)/i.test(query);
      const params = bindings as Array<string | number | bigint | Uint8Array | null>;
      if (isSelect) {
        const rows = stmt.all(...params) as T[];
        return {
          toArray: () => rows,
          one: () => rows[0],
        };
      }
      stmt.run(...params);
      return {
        toArray: () => [] as T[],
        one: () => undefined as unknown as T,
      };
    },
  };

  const state = {
    storage: {
      sql: sqlAdapter,
      setAlarm: async (ms: number) => {
        scheduledAlarm = ms;
      },
      getAlarm: async () => scheduledAlarm,
    },
    acceptWebSocket: (ws: FakeWebSocket) => {
      if (!sockets.includes(ws)) sockets.push(ws);
    },
    getWebSockets: () => sockets.filter((s) => s.closedCode === null),
  };

  const env: Env = {
    COORDINATOR: {} as DurableObjectNamespace,
    ONLINE_ENABLED: 'true',
    MAX_HISTORY_PER_USER: '30',
    ...envOverrides,
  };

  const makeCoordinator = () => new DuelArenaCoordinator(state as unknown as DurableObjectState, env);
  let coordinator = makeCoordinator();

  const registerAndConnect = async (name: string) => {
    const resp = await coordinator.fetch(
      new Request('https://duelarena.local/api/auth/guest', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ displayName: name }),
      }),
    );
    expect(resp.status).toBe(201);
    const auth = (await resp.json()) as { userId: string; token: string; rating: number; coins: number };
    const ws = new FakeWebSocket();
    state.acceptWebSocket(ws);
    await coordinator.webSocketMessage(ws as unknown as WebSocket, JSON.stringify({ type: 'auth', token: auth.token }));
    expect(ws.lastOf('auth_ok')?.userId).toBe(auth.userId);
    return { ...auth, ws };
  };

  const send = async (ws: FakeWebSocket, payload: Record<string, unknown>) => {
    await coordinator.webSocketMessage(ws as unknown as WebSocket, JSON.stringify(payload));
  };

  const simulateHibernationRestart = () => {
    coordinator = makeCoordinator();
  };

  return {
    get coordinator() {
      return coordinator;
    },
    db,
    sockets,
    registerAndConnect,
    send,
    simulateHibernationRestart,
    getAlarm: () => scheduledAlarm,
    close: () => db.close(),
  };
}

describe('DuelArenaCoordinator (SQLite DO + Hibernation integration)', () => {
  beforeEach(() => {
    vi.useFakeTimers();
    vi.setSystemTime(new Date('2026-12-31T12:00:00Z'));
  });
  afterEach(() => {
    vi.useRealTimers();
  });

  it('pairs two humans in a private room, rejects full room, validates moves, awards coins once, and rematches', async () => {
    const h = createHarness();
    const alice = await h.registerAndConnect('SwiftFox');
    const bob = await h.registerAndConnect('TacticOwl');
    const carol = await h.registerAndConnect('FreeTextUnsafeName'); // replaced automatically by curated alias!

    await h.send(alice.ws, { type: 'room_create' });
    const roomCode = alice.ws.lastOf('room_state')?.roomCode as string;
    expect(roomCode).toHaveLength(6);

    await h.send(bob.ws, { type: 'room_join', roomCode });
    expect(bob.ws.lastOf('room_state')?.guestName).toBe('TacticOwl');

    // Third player rejected from full room
    await h.send(carol.ws, { type: 'room_join', roomCode });
    expect(carol.ws.lastOf('error')?.code).toBe('ROOM_FULL');

    await h.send(alice.ws, { type: 'room_ready', roomCode, ready: true });
    await h.send(bob.ws, { type: 'room_ready', roomCode, ready: true });

    const snap = alice.ws.lastOf('match_state')?.snapshot as {
      matchId: string;
      mode: string;
      state: { currentPlayer: 'P1' | 'P2'; version: number };
    };
    expect(snap.mode).toBe('PRIVATE');

    // Determine who goes first
    const byMark = { P1: alice, P2: bob };
    const starter = snap.state.currentPlayer;
    const second = starter === 'P1' ? 'P2' : 'P1';

    // Unauthorized outsider Carol cannot move
    await h.send(carol.ws, { type: 'move', matchId: snap.matchId, expectedVersion: 0, actionId: 'bad1', row: 0, col: 0 });
    expect(carol.ws.lastOf('error')?.code).toBe('UNAUTHORIZED');

    // Wrong turn rejected
    await h.send(byMark[second].ws, { type: 'move', matchId: snap.matchId, expectedVersion: 0, actionId: 'bad2', row: 0, col: 0 });
    expect(byMark[second].ws.lastOf('error')?.code).toBe('WRONG_TURN');

    // Duplicate action ID ignored idempotently
    await h.send(byMark[starter].ws, { type: 'move', matchId: snap.matchId, expectedVersion: 0, actionId: 'act-0', row: 0, col: 0 });
    await h.send(byMark[starter].ws, { type: 'move', matchId: snap.matchId, expectedVersion: 0, actionId: 'act-0', row: 0, col: 0 });
    expect(byMark[starter].ws.lastOf('match_state')?.duplicate).toBe(true);

    // Play out horizontal win for starter (row 0 cols 0..4)
    let version = 1;
    await h.send(byMark[second].ws, { type: 'move', matchId: snap.matchId, expectedVersion: version++, actionId: 's0', row: 1, col: 0 });
    for (let c = 1; c <= 3; c++) {
      await h.send(byMark[starter].ws, { type: 'move', matchId: snap.matchId, expectedVersion: version++, actionId: `a${c}`, row: 0, col: c });
      await h.send(byMark[second].ws, { type: 'move', matchId: snap.matchId, expectedVersion: version++, actionId: `s${c}`, row: 1, col: c });
    }
    await h.send(byMark[starter].ws, { type: 'move', matchId: snap.matchId, expectedVersion: version, actionId: 'win', row: 0, col: 4 });

    const finalAlice = alice.ws.lastOf('match_state')?.snapshot as {
      state: { status: string; winner: string };
      ratingDeltaP1: number;
      ratingDeltaP2: number;
      coinsAwardedYou: number;
    };
    expect(finalAlice.state.status).toBe('WIN');
    expect(finalAlice.state.winner).toBe(starter);
    // Private room is UNRANKED -> Elo deltas must stay 0!
    expect(finalAlice.ratingDeltaP1).toBe(0);
    expect(finalAlice.ratingDeltaP2).toBe(0);
    // Winner earns 30 coins exactly once
    const winner = byMark[starter];
    const profRes = await h.coordinator.fetch(
      new Request('https://duelarena.local/api/profile', { headers: { Authorization: `Bearer ${winner.token}` } }),
    );
    const prof = (await profRes.json()) as { coins: number; rating: number };
    expect(prof.coins).toBe(30);
    expect(prof.rating).toBe(1000);

    // Mutual rematch creates a brand new match with swapped starter
    await h.send(alice.ws, { type: 'rematch', matchId: snap.matchId });
    await h.send(bob.ws, { type: 'rematch', matchId: snap.matchId });
    const rematchSnap = alice.ws.lastOf('match_state')?.snapshot as {
      matchId: string;
      state: { firstPlayer: string; moveCount: number };
    };
    expect(rematchSnap.matchId).not.toBe(snap.matchId);
    expect(rematchSnap.state.moveCount).toBe(0);
    expect(rematchSnap.state.firstPlayer).toBe(second);
    h.close();
  });

  it('matches ranked queue, prevents duplicates, updates Elo, cancels cleanly, and recovers after hibernation', async () => {
    const h = createHarness();
    const alice = await h.registerAndConnect('Alice');
    const bob = await h.registerAndConnect('Bob');

    await h.send(alice.ws, { type: 'queue_join', mode: 'RANKED' });
    expect(alice.ws.lastOf('queued')?.mode).toBe('RANKED');

    // Duplicate queue rejected
    await h.send(alice.ws, { type: 'queue_join', mode: 'RANKED' });
    expect(alice.ws.lastOf('error')?.code).toBe('DUPLICATE_QUEUE');

    // Cancel works cleanly
    await h.send(alice.ws, { type: 'queue_cancel' });
    expect(alice.ws.lastOf('queue_cancelled')).toBeTruthy();

    // Re-join both Alice and Bob
    await h.send(alice.ws, { type: 'queue_join', mode: 'RANKED' });
    await h.send(bob.ws, { type: 'queue_join', mode: 'RANKED' });
    const snap = alice.ws.lastOf('match_state')?.snapshot as { matchId: string; mode: string; state: { currentPlayer: string } };
    expect(snap.mode).toBe('RANKED');

    // Simulate Durable Object hibernation restart!
    h.simulateHibernationRestart();
    await h.send(alice.ws, { type: 'resign', matchId: snap.matchId });

    const done = bob.ws.lastOf('match_state')?.snapshot as {
      state: { status: string; winner: string };
      ratingDeltaP1: number;
      ratingDeltaP2: number;
      coinsAwardedYou: number;
    };
    expect(done.state.status).toBe('FORFEIT');
    expect(done.state.winner).toBe('P2');
    expect(done.ratingDeltaP1).toBe(-16);
    expect(done.ratingDeltaP2).toBe(16);
    expect(done.coinsAwardedYou).toBe(30);
    h.close();
  });

  it('handles 2 consecutive missed turns and 30s reconnect grace period', async () => {
    const h = createHarness();
    const alice = await h.registerAndConnect('Alice');
    const bob = await h.registerAndConnect('Bob');

    await h.send(alice.ws, { type: 'queue_join', mode: 'QUICK' });
    await h.send(bob.ws, { type: 'queue_join', mode: 'QUICK' });
    const initial = alice.ws.lastOf('match_state')?.snapshot as { matchId: string; state: { currentPlayer: 'P1' | 'P2' } };

    // Disconnect starter halfway through their turn (10s elapsed, 10s left)
    vi.advanceTimersByTime(10_000);
    const discPlayer = initial.state.currentPlayer === 'P1' ? alice : bob;
    discPlayer.ws.close(1006);
    await h.coordinator.webSocketClose(discPlayer.ws as unknown as WebSocket);

    // Reconnect after 12s -> restores remaining ~10s turn time (does NOT reset to 20s)
    vi.advanceTimersByTime(12_000);
    const freshWs = new FakeWebSocket();
    h.sockets.push(freshWs);
    await h.coordinator.webSocketMessage(freshWs as unknown as WebSocket, JSON.stringify({ type: 'auth', token: discPlayer.token }));
    const reconSnap = freshWs.lastOf('match_state')?.snapshot as { turnDeadlineMs: number; serverNowMs: number };
    expect(reconSnap.turnDeadlineMs - reconSnap.serverNowMs).toBeLessThanOrEqual(11_000);

    // Let starter miss turn #1
    vi.advanceTimersByTime(12_000);
    await h.coordinator.alarm();
    const afterMiss1 = freshWs.lastOf('match_state')?.snapshot as { state: { missedTurnsP1: number; missedTurnsP2: number; status: string } };
    expect(afterMiss1.state.status).toBe('IN_PROGRESS');

    // Other player makes a move
    const otherPlayer = initial.state.currentPlayer === 'P1' ? bob : alice;
    await h.send(otherPlayer.ws, {
      type: 'move',
      matchId: initial.matchId,
      expectedVersion: 1,
      actionId: 'after-miss',
      row: 3,
      col: 3,
    });

    // Starter misses turn #2 -> TIMEOUT_FORFEIT!
    vi.advanceTimersByTime(21_000);
    await h.coordinator.alarm();
    const forfeited = otherPlayer.ws.lastOf('match_state')?.snapshot as { state: { status: string; endReason: string } };
    expect(forfeited.state.status).toBe('FORFEIT');
    expect(forfeited.state.endReason).toBe('TIMEOUT_FORFEIT');
    h.close();
  });

  it('voids matches during simulated service outage without Elo penalty and returns 503 when disabled', async () => {
    const h = createHarness();
    const alice = await h.registerAndConnect('Alice');
    const bob = await h.registerAndConnect('Bob');
    await h.send(alice.ws, { type: 'queue_join', mode: 'RANKED' });
    await h.send(bob.ws, { type: 'queue_join', mode: 'RANKED' });

    // Jump 5 minutes ahead to simulate prolonged DO outage
    vi.advanceTimersByTime(5 * 60_000);
    await h.coordinator.alarm();

    const voided = alice.ws.lastOf('match_state')?.snapshot as { state: { status: string; endReason: string }; ratingDeltaP1: number };
    expect(voided.state.status).toBe('VOID_OUTAGE');
    expect(voided.state.endReason).toBe('SERVICE_OUTAGE');
    expect(voided.ratingDeltaP1).toBe(0);
    h.close();

    // Kill switch returns 503 gracefully
    const offline = createHarness({ ONLINE_ENABLED: 'false' });
    const res = await offline.coordinator.fetch(new Request('https://duelarena.local/api/auth/guest', { method: 'POST' }));
    expect(res.status).toBe(503);
    const body = (await res.json()) as { message: string };
    expect(body.message).toBe('Online play is temporarily unavailable');
    offline.close();
  });

  it('supports reporting, blocking out of matchmaking, deletion-code purge for 2 players, and admission limits', async () => {
    const h = createHarness({ MAX_CONCURRENT_MATCHES: '1' });
    const p1 = await h.registerAndConnect('SwiftFox');
    const p2 = await h.registerAndConnect('TacticOwl');
    const p3 = await h.registerAndConnect('AmberRook');

    // p1 blocks p2 -> queue should NOT pair them!
    const blk = await h.coordinator.fetch(
      new Request('https://duelarena.local/api/blocks', {
        method: 'POST',
        headers: { Authorization: `Bearer ${p1.token}`, 'Content-Type': 'application/json' },
        body: JSON.stringify({ blockedUserId: p2.userId }),
      }),
    );
    expect(blk.status).toBe(200);
    await h.send(p1.ws, { type: 'queue_join', mode: 'QUICK' });
    await h.send(p2.ws, { type: 'queue_join', mode: 'QUICK' });
    expect(p2.ws.lastOf('queued')?.mode).toBe('QUICK');

    // Report p2 with fixed reason enum
    const rep = await h.coordinator.fetch(
      new Request('https://duelarena.local/api/reports', {
        method: 'POST',
        headers: { Authorization: `Bearer ${p1.token}`, 'Content-Type': 'application/json' },
        body: JSON.stringify({ reportedUserId: p2.userId, reason: 'STALLING' }),
      }),
    );
    expect(rep.status).toBe(201);

    // Match p1 and p3 -> reaches MAX_CONCURRENT_MATCHES = 1
    await h.send(p3.ws, { type: 'queue_join', mode: 'QUICK' });
    expect(p3.ws.lastOf('match_state')).toBeTruthy();

    // p2 creating a room while at admission cap receives UNAVAILABLE
    await h.send(p2.ws, { type: 'room_create' });
    expect(p2.ws.lastOf('error')?.code).toBe('UNAVAILABLE');

    // Outside-app deletion code for p1 deletes p1 ONLY, leaving p2 intact!
    const dcRes = await h.coordinator.fetch(
      new Request('https://duelarena.local/api/account/deletion-code', {
        method: 'POST',
        headers: { Authorization: `Bearer ${p1.token}` },
      }),
    );
    const { deletionCode } = (await dcRes.json()) as { deletionCode: string };
    expect(deletionCode.startsWith('DA-')).toBe(true);

    // Wrong code fails
    const badDel = await h.coordinator.fetch(
      new Request('https://duelarena.local/api/account/delete-by-code', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ deletionCode: 'DA-0000-0000-0000' }),
      }),
    );
    expect(badDel.status).toBe(404);

    // Valid code deletes p1 and revokes session immediately
    const okDel = await h.coordinator.fetch(
      new Request('https://duelarena.local/api/account/delete-by-code', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ deletionCode }),
      }),
    );
    expect(okDel.status).toBe(200);

    const p1After = await h.coordinator.fetch(
      new Request('https://duelarena.local/api/profile', { headers: { Authorization: `Bearer ${p1.token}` } }),
    );
    expect(p1After.status).toBe(401);

    const p2After = await h.coordinator.fetch(
      new Request('https://duelarena.local/api/profile', { headers: { Authorization: `Bearer ${p2.token}` } }),
    );
    expect(p2After.status).toBe(200);
    h.close();
  });

  it('supports six board games with 60s chess clock, forged-die rejection, idempotent die retry, per-game Elo, and rejects unknown game', async () => {
    const h = createHarness();
    const p1 = await h.registerAndConnect('SwiftFox');
    const p2 = await h.registerAndConnect('TacticOwl');

    // Unknown game IDs must be rejected
    await h.send(p1.ws, { type: 'queue_join', mode: 'QUICK', gameId: 'unknown_game' });
    expect(p1.ws.lastOf('error')?.code).toBe('BAD_GAME');

    // Dice games (Ludo, Snakes) cannot enter RANKED Elo queues
    await h.send(p1.ws, { type: 'queue_join', mode: 'RANKED', gameId: 'ludo' });
    expect(p1.ws.lastOf('error')?.code).toBe('UNRANKED_GAME');

    // Chess Ranked queue uses 60s clock and updates Chess rating independently from Grid rating
    await h.send(p1.ws, { type: 'queue_join', mode: 'RANKED', gameId: 'chess', rulesVersion: 1 });
    await h.send(p2.ws, { type: 'queue_join', mode: 'RANKED', gameId: 'chess', rulesVersion: 1 });
    const chessSnap = p1.ws.lastOf('match_state')?.snapshot as {
      matchId: string;
      gameId: string;
      turnDurationMs: number;
      arenaState: { id: string; turn: number; ply: number };
    };
    expect(chessSnap.gameId).toBe('chess');
    expect(chessSnap.turnDurationMs).toBe(60_000);
    expect(chessSnap.arenaState.turn).toBe(0);

    // Scholar-style fool's mate in Chess (White resigns cleanly or plays e4/e5/Qh5? Here Fool's Mate: 1. f3 e5 2. g4 Qh4#)
    const actions: Array<[typeof p1, Record<string, unknown>]> = [
      [p1, { from: 53, to: 45 }], // f2-f3
      [p2, { from: 12, to: 28 }], // e7-e5
      [p1, { from: 54, to: 38 }], // g2-g4
      [p2, { from: 3, to: 39 }],  // Qd8-h4#
    ];
    for (let i = 0; i < actions.length; i++) {
      const [actor, act] = actions[i];
      await h.send(actor.ws, {
        type: 'move',
        matchId: chessSnap.matchId,
        expectedVersion: i,
        actionId: `c-${i}`,
        gameId: 'chess',
        rulesVersion: 1,
        action: act,
      });
    }
    const mateSnap = p1.ws.lastOf('match_state')?.snapshot as {
      state: { status: string; winner: string; endReason: string };
      ratingDeltaP1: number;
      ratingDeltaP2: number;
    };
    expect(mateSnap.state.status).toBe('WIN');
    expect(mateSnap.state.winner).toBe('P2');
    expect(mateSnap.state.endReason).toBe('CHECKMATE');
    expect(mateSnap.ratingDeltaP2).toBe(16);

    // Verify Chess leaderboard reflects +16 while Grid leaderboard stays unmoved at 1000
    const chessLbRes = await h.coordinator.fetch(new Request('https://duelarena.local/api/leaderboard?gameId=chess'));
    const chessLb = (await chessLbRes.json()) as Array<{ userId: string; rating: number }>;
    expect(chessLb[0].userId).toBe(p2.userId);
    expect(chessLb[0].rating).toBe(1016);

    const gridLbRes = await h.coordinator.fetch(new Request('https://duelarena.local/api/leaderboard?gameId=grid'));
    const gridLb = (await gridLbRes.json()) as Array<{ userId: string; rating: number }>;
    expect(gridLb.find((x) => x.userId === p2.userId)?.rating).toBe(1000);

    // Ludo Private Room: enforces game mismatch rejection, rejects forged die, persists CSPRNG roll for idempotent retry
    await h.send(p1.ws, { type: 'room_create', gameId: 'ludo', rulesVersion: 1 });
    const ludoCode = p1.ws.lastOf('room_state')?.roomCode as string;
    await h.send(p2.ws, { type: 'room_join', roomCode: ludoCode, gameId: 'chess' });
    expect(p2.ws.lastOf('error')?.code).toBe('GAME_MISMATCH');

    await h.send(p2.ws, { type: 'room_join', roomCode: ludoCode, gameId: 'ludo', rulesVersion: 1 });
    await h.send(p1.ws, { type: 'room_ready', roomCode: ludoCode, ready: true });
    await h.send(p2.ws, { type: 'room_ready', roomCode: ludoCode, ready: true });

    const ludoSnap = p1.ws.lastOf('match_state')?.snapshot as {
      matchId: string;
      gameId: string;
      arenaState: { turn: number; ply: number };
    };
    const roller = ludoSnap.arenaState.turn === 0 ? p1 : p2;

    // Forged die rejected immediately
    await h.send(roller.ws, {
      type: 'move',
      matchId: ludoSnap.matchId,
      expectedVersion: 0,
      actionId: 'forged-die',
      gameId: 'ludo',
      action: { roll: true, die: 6 },
    });
    expect(roller.ws.lastOf('error')?.code).toBe('FORGED_DIE');

    // Legitimate server-rolled die + duplicate retry returns identical rolled outcome
    await h.send(roller.ws, {
      type: 'move',
      matchId: ludoSnap.matchId,
      expectedVersion: 0,
      actionId: 'roll-once',
      gameId: 'ludo',
      action: { roll: true },
    });
    const roll1 = roller.ws.lastOf('match_state')?.snapshot as { rolledDie: number; duplicate?: boolean };
    expect(roll1.rolledDie).toBeGreaterThanOrEqual(1);
    expect(roll1.rolledDie).toBeLessThanOrEqual(6);

    await h.send(roller.ws, {
      type: 'move',
      matchId: ludoSnap.matchId,
      expectedVersion: 0,
      actionId: 'roll-once',
      gameId: 'ludo',
      action: { roll: true },
    });
    const dupEnv = roller.ws.lastOf('match_state') as { duplicate: boolean; snapshot: { rolledDie: number } };
    expect(dupEnv.duplicate).toBe(true);
    expect(dupEnv.snapshot.rolledDie).toBe(roll1.rolledDie);
    h.close();
  });

  it('tracks live lobby counts per game, expands ranked Elo gap over wait time, and completes an Ember Pass online sprint with custom carCount', async () => {
    vi.useFakeTimers();
    try {
      vi.setSystemTime(new Date('2026-12-31T10:00:00Z'));
      const h = createHarness();
      const racerA = await h.registerAndConnect('RacerOne');
      const racerB = await h.registerAndConnect('RacerTwo');
      const highElo = await h.registerAndConnect('GrandFox');

      // Seed high Elo rating on grid to test expanding Ranked Elo band
      h.db.exec(`INSERT OR REPLACE INTO ratings (user_id, game_id, rating, wins, losses, draws, updated_at_ms) VALUES ('${highElo.userId}', 'grid', 1420, 5, 0, 0, ${Date.now()})`);

      // High-Elo vs 1000-Elo initially stay waiting separately (>250 gap at t=0)
      await h.send(highElo.ws, { type: 'queue_join', mode: 'RANKED', gameId: 'grid' });
      expect(highElo.ws.lastOf('queued')?.gameId).toBe('grid');
      await h.send(racerA.ws, { type: 'queue_join', mode: 'RANKED', gameId: 'grid' });
      expect(racerA.ws.lastOf('queued')?.gameId).toBe('grid');
      await h.send(racerA.ws, { type: 'queue_cancel' });

      // After 25s waiting, high-Elo range expands to match 1000-Elo waiting opponent
      vi.advanceTimersByTime(26_000);
      await h.send(racerA.ws, { type: 'queue_join', mode: 'RANKED', gameId: 'grid' });
      const pairedGrid = racerA.ws.lastOf('match_state')?.snapshot as { matchId: string; gameId: string; mode: string } | undefined;
      expect(pairedGrid?.gameId).toBe('grid');
      expect(pairedGrid?.mode).toBe('RANKED');

      // Clean finish for that ranked grid match via resign
      await h.send(racerA.ws, { type: 'resign', matchId: pairedGrid!.matchId });

      // Ember Pass rejects RANKED (unranked sprint mode only)
      await h.send(racerA.ws, { type: 'queue_join', mode: 'RANKED', gameId: 'ember' });
      expect(racerA.ws.lastOf('error')?.code).toBe('UNRANKED_GAME');

      // Racer A queues on Ember Pass Sprint (track 1, 6 cars, level 2) -> lobby waitingByGame.ember == 1
      await h.send(racerA.ws, {
        type: 'queue_join',
        mode: 'QUICK',
        gameId: 'ember',
        emberTrack: 1,
        emberCarCount: 6,
        emberLevel: 2,
      });
      const lobbyRes = await h.coordinator.fetch(new Request('https://duelarena.local/api/lobby'));
      expect(lobbyRes.status).toBe(200);
      const lobbyJson = (await lobbyRes.json()) as {
        waitingByGame: Record<string, number>;
        onlinePlayers: number;
        seasonName: string;
        crossplayEnabled: boolean;
      };
      expect(lobbyJson.waitingByGame.ember).toBe(1);
      expect(lobbyJson.onlinePlayers).toBeGreaterThanOrEqual(2);
      expect(lobbyJson.seasonName).toContain('Season 1');
      expect(lobbyJson.crossplayEnabled).toBe(true);

      // Clubs list + join works idempotently
      const clubsRes = await h.coordinator.fetch(new Request('https://duelarena.local/api/clubs', {
        headers: { Authorization: `Bearer ${racerA.token}` },
      }));
      expect(clubsRes.status).toBe(200);
      const clubs = (await clubsRes.json()) as Array<{ id: string; memberCount: number }>;
      expect(clubs.length).toBeGreaterThanOrEqual(2);
      const joinClubRes = await h.coordinator.fetch(new Request('https://duelarena.local/api/clubs/ghat_runners/join', {
        method: 'POST',
        headers: { Authorization: `Bearer ${racerA.token}` },
      }));
      expect(joinClubRes.status).toBe(200);

      // Broadcast check on connected socket
      expect((racerB.ws.lastOf('lobby_status')?.waitingByGame as Record<string, number> | undefined)?.ember).toBe(1);

      // Racer B joins Ember QUICK queue -> pairs immediately on Racer A's shared config
      await h.send(racerB.ws, {
        type: 'queue_join',
        mode: 'QUICK',
        gameId: 'ember',
        emberTrack: 0,
        emberCarCount: 4,
        emberLevel: 1,
      });

      const snapA = racerA.ws.lastOf('match_state')?.snapshot as {
        matchId: string;
        gameId: string;
        turnDurationMs: number;
        emberState: { track: number; carCount: number; level: number; p1FinishMs: number | null; p2FinishMs: number | null } | null;
      };
      expect(snapA.gameId).toBe('ember');
      expect(snapA.turnDurationMs).toBe(180_000);
      expect(snapA.emberState?.track).toBe(1);
      expect(snapA.emberState?.carCount).toBe(6);
      expect(snapA.emberState?.level).toBe(2);

      // Lobby waiting count drops back to 0 once paired
      expect((racerB.ws.lastOf('lobby_status')?.waitingByGame as Record<string, number> | undefined)?.ember).toBe(0);

      // Board move endpoint rejects Ember sprints
      await h.send(racerA.ws, { type: 'move', matchId: snapA.matchId, expectedVersion: 0, actionId: 'bad-ember-move', row: 0, col: 0 });
      expect(racerA.ws.lastOf('error')?.code).toBe('BAD_MOVE');

      // Racer A finishes in 42.15s, Racer B finishes faster in 39.80s -> Racer B wins
      await h.send(racerA.ws, { type: 'ember_finish', matchId: snapA.matchId, finishMillis: 42_150, topSpeedKmh: 205 });
      const midSnap = racerB.ws.lastOf('match_state')?.snapshot as {
        status?: string;
        state: { status: string };
        emberState: { p1FinishMs: number | null; p2FinishMs: number | null };
      };
      expect(midSnap.state.status).toBe('IN_PROGRESS');
      expect(midSnap.emberState.p1FinishMs).toBe(42_150);

      await h.send(racerB.ws, { type: 'ember_finish', matchId: snapA.matchId, finishMillis: 39_800, topSpeedKmh: 214 });
      const endSnap = racerB.ws.lastOf('match_state')?.snapshot as {
        state: { status: string; winner: string; endReason: string };
        coinsAwardedYou: number;
        emberState: { p1FinishMs: number; p2FinishMs: number; p2TopKmh: number };
      };
      expect(endSnap.state.status).toBe('WIN');
      expect(endSnap.state.winner).toBe('P2');
      expect(endSnap.state.endReason).toBe('FASTEST_TIME');
      expect(endSnap.coinsAwardedYou).toBe(30);
      expect(endSnap.emberState.p2TopKmh).toBe(214);

      // Mutual rematch preserves Ember sprint settings (track 1, carCount 6, level 2)
      await h.send(racerA.ws, { type: 'rematch', matchId: snapA.matchId });
      await h.send(racerB.ws, { type: 'rematch', matchId: snapA.matchId });
      const rematchSnap = racerA.ws.lastOf('match_state')?.snapshot as {
        matchId: string;
        gameId: string;
        emberState: { track: number; carCount: number; level: number; p1FinishMs: number | null } | null;
      };
      expect(rematchSnap.matchId).not.toBe(snapA.matchId);
      expect(rematchSnap.gameId).toBe('ember');
      expect(rematchSnap.emberState?.carCount).toBe(6);
      expect(rematchSnap.emberState?.p1FinishMs).toBeNull();

      // Finish cleanly then verify new challenging track 4 (Khardung Ridge) works in private rooms
      await h.send(racerA.ws, { type: 'resign', matchId: rematchSnap.matchId });
      await h.send(racerA.ws, {
        type: 'room_create',
        gameId: 'ember',
        emberTrack: 4,
        emberCarCount: 5,
        emberLevel: 2,
      });
      const emberRoom = racerA.ws.lastOf('room_state');
      expect(emberRoom?.gameId).toBe('ember');
      await h.send(racerB.ws, { type: 'room_join', roomCode: emberRoom?.roomCode });
      await h.send(racerA.ws, { type: 'room_ready', roomCode: emberRoom?.roomCode, ready: true });
      await h.send(racerB.ws, { type: 'room_ready', roomCode: emberRoom?.roomCode, ready: true });
      const ridgeMatch = racerA.ws.lastOf('match_state')?.snapshot as {
        gameId: string;
        emberState: { track: number; carCount: number } | null;
      };
      expect(ridgeMatch.gameId).toBe('ember');
      expect(ridgeMatch.emberState?.track).toBe(4);
      expect(ridgeMatch.emberState?.carCount).toBe(5);

      h.close();
    } finally {
      vi.useRealTimers();
    }
  });

  it('supports Track of the Day (3 attempts cap), Livery Marketplace royalties, and Co-op Relay + Spectator Sabotage', async () => {
    const h = createHarness();
    const p1 = await h.registerAndConnect('SwiftFox');
    const p2 = await h.registerAndConnect('TacticOwl');
    const spectator = await h.registerAndConnect('CalmLotus');

    // 1. Track of the Day GET + 3 attempt daily cap
    const totd0 = await h.coordinator.fetch(new Request('https://duelarena.local/api/totd', { headers: { Authorization: `Bearer ${p1.token}` } }));
    expect(totd0.status).toBe(200);
    const body0 = (await totd0.json()) as { maxAttempts: number; myAttempts: number };
    expect(body0.maxAttempts).toBe(3);
    expect(body0.myAttempts).toBe(0);

    for (const ms of [48_000, 44_200, 45_100]) {
      const sub = await h.coordinator.fetch(
        new Request('https://duelarena.local/api/totd/submit', {
          method: 'POST',
          headers: { Authorization: `Bearer ${p1.token}`, 'Content-Type': 'application/json' },
          body: JSON.stringify({ finishMillis: ms, carId: 'thar_roxx' }),
        }),
      );
      expect(sub.status).toBe(200);
    }
    const sub4 = await h.coordinator.fetch(
      new Request('https://duelarena.local/api/totd/submit', {
        method: 'POST',
        headers: { Authorization: `Bearer ${p1.token}`, 'Content-Type': 'application/json' },
        body: JSON.stringify({ finishMillis: 40_000, carId: 'thar_roxx' }),
      }),
    );
    expect(sub4.status).toBe(429);

    const totdAfter = (await (await h.coordinator.fetch(new Request('https://duelarena.local/api/totd', { headers: { Authorization: `Bearer ${p1.token}` } }))).json()) as {
      myAttempts: number;
      myBestMs: number;
      entries: Array<{ bestTimeMs: number }>;
    };
    expect(totdAfter.myAttempts).toBe(3);
    expect(totdAfter.myBestMs).toBe(44_200);
    expect(totdAfter.entries[0].bestTimeMs).toBe(44_200);

    // 2. Livery Marketplace: p1 publishes, p2 uses it -> p1 receives +25 Coins royalty idempotently
    const pubRes = await h.coordinator.fetch(
      new Request('https://duelarena.local/api/liveries', {
        method: 'POST',
        headers: { Authorization: `Bearer ${p1.token}`, 'Content-Type': 'application/json' },
        body: JSON.stringify({ title: 'Monsoon Fox', carId: 'ferrari_corsa', paintIndex: 1, decalId: 'stripes', wheelId: 'gold', bodyKitId: 'gt', plateTag: 'FOX-99' }),
      }),
    );
    expect(pubRes.status).toBe(201);
    const createdLiv = (await pubRes.json()) as { id: string; usesCount: number };
    const use1 = await h.coordinator.fetch(
      new Request(`https://duelarena.local/api/liveries/${createdLiv.id}/use`, {
        method: 'POST',
        headers: { Authorization: `Bearer ${p2.token}` },
      }),
    );
    expect(use1.status).toBe(200);
    // Duplicate use by same user does not double pay
    await h.coordinator.fetch(
      new Request(`https://duelarena.local/api/liveries/${createdLiv.id}/use`, {
        method: 'POST',
        headers: { Authorization: `Bearer ${p2.token}` },
      }),
    );
    const p1Prof = (await (await h.coordinator.fetch(new Request('https://duelarena.local/api/profile', { headers: { Authorization: `Bearer ${p1.token}` } }))).json()) as { coins: number };
    // 15 Coins (TOTD first completion) + 25 Coins (Livery royalty) = 40 Coins
    expect(p1Prof.coins).toBe(40);

    // 3. Co-op Relay Room + Third-Party Spectator & Sabotage broadcast
    await h.send(p1.ws, { type: 'room_create', gameId: 'ember', emberTrack: 2, emberCarCount: 2, emberLevel: 1, coopRelay: true });
    const relayRoom = p1.ws.lastOf('room_state');
    const code = relayRoom?.roomCode as string;
    await h.send(p2.ws, { type: 'room_join', roomCode: code });
    await h.send(p1.ws, { type: 'room_ready', roomCode: code, ready: true });
    await h.send(p2.ws, { type: 'room_ready', roomCode: code, ready: true });
    const relaySnap = p1.ws.lastOf('match_state')?.snapshot as {
      matchId: string;
      emberState: { coopRelay: boolean };
    };
    expect(relaySnap.emberState.coopRelay).toBe(true);

    // Spectator joins active match and triggers sabotage_vote -> delivered to racers & spectator!
    await h.send(spectator.ws, { type: 'room_spectate', roomCode: code });
    expect(spectator.ws.lastOf('spectate_joined')?.matchId).toBe(relaySnap.matchId);
    await h.send(spectator.ws, { type: 'sabotage_vote', matchId: relaySnap.matchId, sabotageKind: 'rain' });
    const sabP1 = p1.ws.lastOf('sabotage_trigger') as { sabotageKind: string; sabotageBy: string };
    expect(sabP1.sabotageKind).toBe('rain');
    expect(sabP1.sabotageBy).toBe('CalmLotus');

    h.close();
  });

  it('supports listing players, following/unfollowing, direct match invites, accept/decline, and block filtering', async () => {
    const h = createHarness();
    const alice = await h.registerAndConnect('SwiftFox');
    const bob = await h.registerAndConnect('TacticOwl');
    const blocked = await h.registerAndConnect('AmberRook');

    // Alice blocks AmberRook -> excluded from /api/players and cannot be invited/followed
    await h.coordinator.fetch(
      new Request('https://duelarena.local/api/blocks', {
        method: 'POST',
        headers: { Authorization: `Bearer ${alice.token}`, 'Content-Type': 'application/json' },
        body: JSON.stringify({ blockedUserId: blocked.userId }),
      }),
    );

    const listRes = await h.coordinator.fetch(
      new Request('https://duelarena.local/api/players', {
        headers: { Authorization: `Bearer ${alice.token}` },
      }),
    );
    expect(listRes.status).toBe(200);
    const players = (await listRes.json()) as Array<{ userId: string; isOnline: boolean; isFollowing: boolean; followsYou: boolean }>;
    expect(players.some((p) => p.userId === bob.userId && p.isOnline && !p.isFollowing)).toBe(true);
    expect(players.some((p) => p.userId === blocked.userId)).toBe(false);
    expect(players.some((p) => p.userId === alice.userId)).toBe(false);

    // Self-follow rejected, follow blocked rejected, follow Bob succeeds
    const selfFol = await h.coordinator.fetch(
      new Request('https://duelarena.local/api/follows', {
        method: 'POST',
        headers: { Authorization: `Bearer ${alice.token}`, 'Content-Type': 'application/json' },
        body: JSON.stringify({ targetUserId: alice.userId }),
      }),
    );
    expect(selfFol.status).toBe(400);

    const folRes = await h.coordinator.fetch(
      new Request('https://duelarena.local/api/follows', {
        method: 'POST',
        headers: { Authorization: `Bearer ${alice.token}`, 'Content-Type': 'application/json' },
        body: JSON.stringify({ targetUserId: bob.userId }),
      }),
    );
    expect(folRes.status).toBe(200);

    // Bob checks /api/players -> sees followsYou=true for Alice
    const bobList = (await (await h.coordinator.fetch(
      new Request('https://duelarena.local/api/players', { headers: { Authorization: `Bearer ${bob.token}` } }),
    )).json()) as Array<{ userId: string; followsYou: boolean }>;
    expect(bobList.find((p) => p.userId === alice.userId)?.followsYou).toBe(true);

    // Alice invites Bob to a Grid Duel match -> Bob declines
    await h.send(alice.ws, { type: 'invite_send', targetUserId: bob.userId, gameId: 'grid' });
    const inv1 = (bob.ws.lastOf('invite_state')?.incomingInvites as Array<{ inviteId: string; fromUserId: string }>)?.[0];
    expect(inv1?.fromUserId).toBe(alice.userId);
    await h.send(bob.ws, { type: 'invite_decline', inviteId: inv1.inviteId });
    expect((bob.ws.lastOf('invite_state')?.incomingInvites as unknown[]).length).toBe(0);

    // Alice invites Bob to Ember Pass -> Bob accepts -> BOTH enter match_state immediately!
    await h.send(alice.ws, { type: 'invite_send', targetUserId: bob.userId, gameId: 'ember', emberTrack: 1, emberCarCount: 4, emberLevel: 1 });
    const inv2 = (bob.ws.lastOf('invite_state')?.incomingInvites as Array<{ inviteId: string; gameId: string }>)?.[0];
    expect(inv2?.gameId).toBe('ember');
    await h.send(bob.ws, { type: 'invite_accept', inviteId: inv2.inviteId });
    const aliceMatch = alice.ws.lastOf('match_state')?.snapshot as { gameId: string; mode: string; emberState: { track: number } };
    const bobMatch = bob.ws.lastOf('match_state')?.snapshot as { gameId: string; mode: string };
    expect(aliceMatch?.gameId).toBe('ember');
    expect(aliceMatch?.mode).toBe('PRIVATE');
    expect(aliceMatch?.emberState.track).toBe(1);
    expect(bobMatch?.gameId).toBe('ember');

    // Unfollow Bob
    const unf = await h.coordinator.fetch(
      new Request(`https://duelarena.local/api/follows/${bob.userId}`, {
        method: 'DELETE',
        headers: { Authorization: `Bearer ${alice.token}` },
      }),
    );
    expect(unf.status).toBe(200);
    h.close();
  });

  it('supports custom display names and bounded base64 profile photos across /api/profile and /api/players', async () => {
    const h = createHarness();
    const alice = await h.registerAndConnect('SwiftFox');
    const bob = await h.registerAndConnect('TacticOwl');
    const samplePhoto = 'data:image/jpeg;base64,/9j/4AAQSkZJRgABAQEASABIAAD/2wBDAA==';

    // Update Alice with custom name, icon fallback, and JPEG photo
    const patchOk = await h.coordinator.fetch(
      new Request('https://duelarena.local/api/profile', {
        method: 'PATCH',
        headers: { Authorization: `Bearer ${alice.token}`, 'Content-Type': 'application/json' },
        body: JSON.stringify({ displayName: 'Anup Racer', avatarId: 'spark', avatarData: samplePhoto }),
      }),
    );
    expect(patchOk.status).toBe(200);
    const updated = (await patchOk.json()) as { displayName: string; avatarId: string; avatarData: string };
    expect(updated.displayName).toBe('Anup Racer');
    expect(updated.avatarId).toBe('spark');
    expect(updated.avatarData).toBe(samplePhoto);

    // Oversized or invalid avatar rejected cleanly
    const patchBad = await h.coordinator.fetch(
      new Request('https://duelarena.local/api/profile', {
        method: 'PATCH',
        headers: { Authorization: `Bearer ${alice.token}`, 'Content-Type': 'application/json' },
        body: JSON.stringify({ avatarData: 'data:image/svg+xml;base64,PHN2Zz4=' }),
      }),
    );
    expect(patchBad.status).toBe(400);

    // Bob immediately sees Alice's custom name and photo in /api/players
    const bobPlayers = (await (await h.coordinator.fetch(
      new Request('https://duelarena.local/api/players?q=Anup', { headers: { Authorization: `Bearer ${bob.token}` } }),
    )).json()) as Array<{ userId: string; displayName: string; avatarData: string | null }>;
    expect(bobPlayers.find((p) => p.userId === alice.userId)?.displayName).toBe('Anup Racer');
    expect(bobPlayers.find((p) => p.userId === alice.userId)?.avatarData).toBe(samplePhoto);

    h.close();
  });

  it('relays live Ember Pass ember_pose packets between racers without rate limiting and updates online count cleanly on close', async () => {
    const h = createHarness();
    const alice = await h.registerAndConnect('raone');
    const bob = await h.registerAndConnect('jeewan');
    expect((bob.ws.lastOf('auth_ok') as { onlinePlayers?: number })?.onlinePlayers).toBe(2);

    await h.send(alice.ws, { type: 'invite_send', targetUserId: bob.userId, gameId: 'ember', emberTrack: 0, emberCarCount: 4, emberLevel: 1 });
    const inv = (bob.ws.lastOf('invite_state')?.incomingInvites as Array<{ inviteId: string }>)?.[0];
    await h.send(bob.ws, { type: 'invite_accept', inviteId: inv.inviteId });
    const aliceSnap = alice.ws.lastOf('match_state')?.snapshot as { matchId: string };
    expect(aliceSnap?.matchId).toBeTruthy();

    // Send 35 rapid poses (above the normal 30/10s ws limit!) -> must relay with zero RATE_LIMITED error
    for (let i = 1; i <= 35; i++) {
      await h.send(alice.ws, {
        type: 'ember_pose',
        matchId: aliceSnap.matchId,
        carId: 'toro_svj',
        s: i * 10,
        x: -1.4,
        v: 42.5,
        yaw: 0.02,
        roll: -0.05,
        steer: 0.1,
        jumpY: 0,
        brake: false,
        boost: i === 35,
      });
    }
    expect(alice.ws.lastOf('error')).toBeUndefined();
    const bobGot = bob.ws.lastOf('ember_pose') as { displayName: string; carId: string; s: number; boost: boolean };
    expect(bobGot?.displayName).toBe('raone');
    expect(bobGot?.carId).toBe('toro_svj');
    expect(bobGot?.s).toBe(350);
    expect(bobGot?.boost).toBe(true);

    // Closing bob's socket excludes bob immediately from broadcastLobbyStatus
    await h.coordinator.webSocketClose(bob.ws as unknown as WebSocket);
    const aliceLobby = alice.ws.lastOf('lobby_status') as { onlinePlayers: number };
    expect(aliceLobby?.onlinePlayers).toBe(1);

    h.close();
  });
});
