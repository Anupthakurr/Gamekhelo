import { describe, expect, it } from 'vitest';
import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { applyServerAction, ARENA_GAME_META, createArenaGame, type ArenaGameId } from '../src/arenaAdapter';

interface Replay {
  game: ArenaGameId;
  schema: number;
  moves: Array<{ actor: number; action: Record<string, unknown>; die?: number }>;
  terminal: { result: number; reason: string; board: number[] };
}

const replays = JSON.parse(
  readFileSync(resolve(__dirname, '../../shared-tests/replays.json'), 'utf8'),
) as Replay[];

describe('Six-Game TypeScript Adapter (kit replays.json parity + forged dice guard)', () => {
  for (const r of replays) {
    it(`replays ${r.game} (${r.moves.length} moves) identically to Kotlin`, () => {
      let state = createArenaGame(r.game);
      expect(ARENA_GAME_META[r.game].rulesVersion).toBe(r.schema);
      for (let i = 0; i < r.moves.length; i++) {
        const mv = r.moves[i];
        expect(state.turn).toBe(mv.actor);
        const res = applyServerAction(state, mv.action, mv.die);
        expect(res.ok).toBe(true);
        if (res.ok) state = res.state;
      }
      expect(state.result).toBe(r.terminal.result);
      expect(state.reason).toBe(r.terminal.reason);
      expect(state.b).toEqual(r.terminal.board);
    });
  }

  it('rejects client-forged dice and enforces per-game ranked eligibility & clocks', () => {
    const snakes = createArenaGame('snakes');
    const forged = applyServerAction(snakes, { roll: true, die: 6 });
    expect(forged.ok).toBe(false);
    if (!forged.ok) expect(forged.code).toBe('FORGED_DIE');

    expect(ARENA_GAME_META.chess.turnDurationMs).toBe(60_000);
    expect(ARENA_GAME_META.grid.turnDurationMs).toBe(20_000);
    expect(ARENA_GAME_META.ludo.rankedEligible).toBe(false);
    expect(ARENA_GAME_META.snakes.rankedEligible).toBe(false);
    expect(ARENA_GAME_META.grid.rankedEligible).toBe(true);
    expect(ARENA_GAME_META.chess.rankedEligible).toBe(true);
    expect(ARENA_GAME_META.checkers.rankedEligible).toBe(true);
    expect(ARENA_GAME_META.boxes.rankedEligible).toBe(true);
  });
});
