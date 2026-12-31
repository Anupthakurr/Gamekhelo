import { describe, expect, it } from 'vitest';
import { readFileSync } from 'node:fs';
import { resolve } from 'node:path';
import {
  applyMove,
  applyTimeout,
  createFromBoardRows,
  createInitialState,
  createRematchState,
  type PlayerMark,
} from '../src/rules';
import { computeElo, tierFromRating } from '../src/elo';

interface SharedMove {
  player: PlayerMark;
  row: number;
  col: number;
  expectError?: string;
}

interface SharedCase {
  name: string;
  firstPlayer: PlayerMark;
  moves?: SharedMove[];
  board?: string[];
  lastMove?: SharedMove;
  expectedStatus: string;
  expectedWinner: string | null;
  expectedWinningLine: number[][];
  expectedNextPlayer: string | null;
}

const suite = JSON.parse(
  readFileSync(resolve(__dirname, '../../shared-tests/grid-duel-cases.json'), 'utf8'),
) as { boardSize: number; connectLength: number; cases: SharedCase[] };

describe('Grid Duel TypeScript Rules (shared JSON vectors)', () => {
  for (const tc of suite.cases) {
    it(tc.name, () => {
      let state = tc.board
        ? createFromBoardRows(tc.board, tc.firstPlayer, tc.lastMove ? { row: tc.lastMove.row, col: tc.lastMove.col } : null)
        : createInitialState(tc.firstPlayer);

      for (const m of tc.moves ?? []) {
        const res = applyMove(state, m.player, m.row, m.col);
        if (m.expectError) {
          expect(res.ok).toBe(false);
          if (!res.ok) expect(res.error).toBe(m.expectError);
        } else {
          expect(res.ok).toBe(true);
          if (res.ok) state = res.state;
        }
      }

      expect(state.status).toBe(tc.expectedStatus);
      expect(state.winner).toBe(tc.expectedWinner);
      expect(state.currentPlayer).toBe(tc.expectedNextPlayer);
      expect(state.winningLine.map((c) => [c.row, c.col])).toEqual(tc.expectedWinningLine);
    });
  }

  it('alternates starters on rematch', () => {
    const first = createInitialState('P1');
    const r1 = createRematchState(first);
    expect(r1.firstPlayer).toBe('P2');
    const r2 = createRematchState(r1);
    expect(r2.firstPlayer).toBe('P1');
  });

  it('forfeits after two consecutive missed turns by the same player', () => {
    let s = createInitialState('P1');
    s = applyTimeout(s); // P1 miss #1
    expect(s.missedTurnsP1).toBe(1);
    expect(s.status).toBe('IN_PROGRESS');
    const p2Move = applyMove(s, 'P2', 3, 3);
    expect(p2Move.ok).toBe(true);
    if (p2Move.ok) s = p2Move.state;
    s = applyTimeout(s); // P1 miss #2 -> forfeit
    expect(s.status).toBe('FORFEIT');
    expect(s.winner).toBe('P2');
    expect(s.endReason).toBe('TIMEOUT_FORFEIT');
  });

  it('computes Elo ratings and tiers accurately', () => {
    const win = computeElo(1000, 1000, 1);
    expect(win.deltaA).toBe(16);
    expect(win.deltaB).toBe(-16);
    expect(tierFromRating(1000)).toBe('Bronze');
    expect(tierFromRating(1150)).toBe('Silver');
    expect(tierFromRating(2350)).toBe('Legend');
  });
});
