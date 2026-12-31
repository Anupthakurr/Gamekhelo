export type PlayerMark = 'P1' | 'P2';
export type GameStatus = 'IN_PROGRESS' | 'WIN' | 'DRAW' | 'FORFEIT' | 'VOID_OUTAGE';
export type EndReason =
  | 'FIVE_IN_A_ROW'
  | 'BOARD_FULL'
  | 'RESIGN'
  | 'TIMEOUT_FORFEIT'
  | 'DISCONNECT_FORFEIT'
  | 'SERVICE_OUTAGE';
export type MoveError =
  | 'OUT_OF_BOUNDS'
  | 'CELL_OCCUPIED'
  | 'WRONG_TURN'
  | 'GAME_OVER';

export interface CellCoord {
  row: number;
  col: number;
}

export interface GridDuelState {
  boardSize: number;
  connectLength: number;
  cells: number[];
  firstPlayer: PlayerMark;
  currentPlayer: PlayerMark | null;
  status: GameStatus;
  winner: PlayerMark | null;
  endReason: EndReason | null;
  winningLine: CellCoord[];
  lastMove: CellCoord | null;
  moveCount: number;
  version: number;
  missedTurnsP1: number;
  missedTurnsP2: number;
}

export const BOARD_SIZE = 7;
export const CONNECT_LENGTH = 5;
export const MAX_CONSECUTIVE_MISSED_TURNS = 2;
export const TURN_DURATION_MS = 20_000;
export const DISCONNECT_GRACE_MS = 30_000;
export const ROOM_TTL_MS = 15 * 60_000;
export const OUTAGE_LATENESS_MS = 90_000;

export const REWARD_POLICY = {
  ONLINE_WIN_COINS: 30,
  ONLINE_DRAW_COINS: 10,
} as const;

const DIRS: ReadonlyArray<readonly [number, number]> = [
  [0, 1],
  [1, 0],
  [1, 1],
  [1, -1],
];

export function otherMark(m: PlayerMark): PlayerMark {
  return m === 'P1' ? 'P2' : 'P1';
}

export function markCode(m: PlayerMark): number {
  return m === 'P1' ? 1 : 2;
}

export function codeToMark(code: number): PlayerMark | null {
  if (code === 1) return 'P1';
  if (code === 2) return 'P2';
  return null;
}

export function createInitialState(firstPlayer: PlayerMark = 'P1'): GridDuelState {
  return {
    boardSize: BOARD_SIZE,
    connectLength: CONNECT_LENGTH,
    cells: new Array(BOARD_SIZE * BOARD_SIZE).fill(0),
    firstPlayer,
    currentPlayer: firstPlayer,
    status: 'IN_PROGRESS',
    winner: null,
    endReason: null,
    winningLine: [],
    lastMove: null,
    moveCount: 0,
    version: 0,
    missedTurnsP1: 0,
    missedTurnsP2: 0,
  };
}

export function createFromBoardRows(
  rows: string[],
  firstPlayer: PlayerMark,
  lastMove: CellCoord | null = null,
): GridDuelState {
  if (rows.length !== BOARD_SIZE || rows.some((r) => r.length !== BOARD_SIZE)) {
    throw new Error(`Board must be ${BOARD_SIZE}x${BOARD_SIZE}`);
  }
  const flat: number[] = new Array(BOARD_SIZE * BOARD_SIZE).fill(0);
  let count = 0;
  let p1 = 0;
  let p2 = 0;
  for (let r = 0; r < BOARD_SIZE; r++) {
    for (let c = 0; c < BOARD_SIZE; c++) {
      const ch = rows[r][c];
      const code = ch === '1' ? 1 : ch === '2' ? 2 : ch === '0' || ch === '.' ? 0 : -1;
      if (code < 0) throw new Error(`Invalid cell char '${ch}'`);
      flat[r * BOARD_SIZE + c] = code;
      if (code !== 0) count++;
      if (code === 1) p1++;
      if (code === 2) p2++;
    }
  }
  const nextPlayer = p1 === p2 ? firstPlayer : otherMark(firstPlayer);

  // Rule: ALWAYS check for a win BEFORE checking for a draw.
  const win = lastMove
    ? findWinningLineAt(flat, BOARD_SIZE, CONNECT_LENGTH, lastMove.row, lastMove.col)
    : findAnyWinningLine(flat, BOARD_SIZE, CONNECT_LENGTH);

  if (win) {
    return {
      boardSize: BOARD_SIZE,
      connectLength: CONNECT_LENGTH,
      cells: flat,
      firstPlayer,
      currentPlayer: null,
      status: 'WIN',
      winner: win.winner,
      endReason: 'FIVE_IN_A_ROW',
      winningLine: win.line,
      lastMove,
      moveCount: count,
      version: count,
      missedTurnsP1: 0,
      missedTurnsP2: 0,
    };
  }
  if (count >= BOARD_SIZE * BOARD_SIZE) {
    return {
      boardSize: BOARD_SIZE,
      connectLength: CONNECT_LENGTH,
      cells: flat,
      firstPlayer,
      currentPlayer: null,
      status: 'DRAW',
      winner: null,
      endReason: 'BOARD_FULL',
      winningLine: [],
      lastMove,
      moveCount: count,
      version: count,
      missedTurnsP1: 0,
      missedTurnsP2: 0,
    };
  }
  return {
    boardSize: BOARD_SIZE,
    connectLength: CONNECT_LENGTH,
    cells: flat,
    firstPlayer,
    currentPlayer: nextPlayer,
    status: 'IN_PROGRESS',
    winner: null,
    endReason: null,
    winningLine: [],
    lastMove,
    moveCount: count,
    version: count,
    missedTurnsP1: 0,
    missedTurnsP2: 0,
  };
}

export function isTerminal(state: GridDuelState): boolean {
  return state.status !== 'IN_PROGRESS';
}

export function validateMove(state: GridDuelState, player: PlayerMark, row: number, col: number): MoveError | null {
  if (isTerminal(state)) return 'GAME_OVER';
  if (state.currentPlayer !== player) return 'WRONG_TURN';
  if (!Number.isInteger(row) || !Number.isInteger(col) || row < 0 || row >= state.boardSize || col < 0 || col >= state.boardSize) {
    return 'OUT_OF_BOUNDS';
  }
  if (state.cells[row * state.boardSize + col] !== 0) {
    return 'CELL_OCCUPIED';
  }
  return null;
}

export function applyMove(
  state: GridDuelState,
  player: PlayerMark,
  row: number,
  col: number,
): { ok: true; state: GridDuelState } | { ok: false; error: MoveError } {
  const err = validateMove(state, player, row, col);
  if (err) return { ok: false, error: err };

  const nextCells = state.cells.slice();
  nextCells[row * state.boardSize + col] = markCode(player);
  const nextMoveCount = state.moveCount + 1;
  const nextMissedP1 = player === 'P1' ? 0 : state.missedTurnsP1;
  const nextMissedP2 = player === 'P2' ? 0 : state.missedTurnsP2;
  const lastMove = { row, col };

  // Check for a win BEFORE checking for a draw.
  const win = findWinningLineAt(nextCells, state.boardSize, state.connectLength, row, col);
  if (win) {
    return {
      ok: true,
      state: {
        ...state,
        cells: nextCells,
        currentPlayer: null,
        status: 'WIN',
        winner: player,
        endReason: 'FIVE_IN_A_ROW',
        winningLine: win.line,
        lastMove,
        moveCount: nextMoveCount,
        version: state.version + 1,
        missedTurnsP1: nextMissedP1,
        missedTurnsP2: nextMissedP2,
      },
    };
  }

  if (nextMoveCount >= state.boardSize * state.boardSize) {
    return {
      ok: true,
      state: {
        ...state,
        cells: nextCells,
        currentPlayer: null,
        status: 'DRAW',
        winner: null,
        endReason: 'BOARD_FULL',
        winningLine: [],
        lastMove,
        moveCount: nextMoveCount,
        version: state.version + 1,
        missedTurnsP1: nextMissedP1,
        missedTurnsP2: nextMissedP2,
      },
    };
  }

  return {
    ok: true,
    state: {
      ...state,
      cells: nextCells,
      currentPlayer: otherMark(player),
      status: 'IN_PROGRESS',
      winner: null,
      endReason: null,
      winningLine: [],
      lastMove,
      moveCount: nextMoveCount,
      version: state.version + 1,
      missedTurnsP1: nextMissedP1,
      missedTurnsP2: nextMissedP2,
    },
  };
}

export function applyTimeout(state: GridDuelState): GridDuelState {
  if (isTerminal(state) || !state.currentPlayer) return state;
  const timedOut = state.currentPlayer;
  const nextMissedP1 = timedOut === 'P1' ? state.missedTurnsP1 + 1 : state.missedTurnsP1;
  const nextMissedP2 = timedOut === 'P2' ? state.missedTurnsP2 + 1 : state.missedTurnsP2;
  const playerMissed = timedOut === 'P1' ? nextMissedP1 : nextMissedP2;

  if (playerMissed >= MAX_CONSECUTIVE_MISSED_TURNS) {
    return {
      ...state,
      currentPlayer: null,
      status: 'FORFEIT',
      winner: otherMark(timedOut),
      endReason: 'TIMEOUT_FORFEIT',
      version: state.version + 1,
      missedTurnsP1: nextMissedP1,
      missedTurnsP2: nextMissedP2,
    };
  }

  return {
    ...state,
    currentPlayer: otherMark(timedOut),
    version: state.version + 1,
    missedTurnsP1: nextMissedP1,
    missedTurnsP2: nextMissedP2,
  };
}

export function resignMatch(state: GridDuelState, player: PlayerMark): GridDuelState {
  if (isTerminal(state)) return state;
  return {
    ...state,
    currentPlayer: null,
    status: 'FORFEIT',
    winner: otherMark(player),
    endReason: 'RESIGN',
    version: state.version + 1,
  };
}

export function forfeitDisconnect(state: GridDuelState, player: PlayerMark): GridDuelState {
  if (isTerminal(state)) return state;
  return {
    ...state,
    currentPlayer: null,
    status: 'FORFEIT',
    winner: otherMark(player),
    endReason: 'DISCONNECT_FORFEIT',
    version: state.version + 1,
  };
}

export function voidOutage(state: GridDuelState): GridDuelState {
  if (isTerminal(state)) return state;
  return {
    ...state,
    currentPlayer: null,
    status: 'VOID_OUTAGE',
    winner: null,
    endReason: 'SERVICE_OUTAGE',
    version: state.version + 1,
  };
}

export function createRematchState(prev: GridDuelState): GridDuelState {
  return createInitialState(otherMark(prev.firstPlayer));
}

function findWinningLineAt(
  cells: number[],
  size: number,
  connect: number,
  row: number,
  col: number,
): { winner: PlayerMark; line: CellCoord[] } | null {
  if (row < 0 || row >= size || col < 0 || col >= size) return null;
  const code = cells[row * size + col];
  const winner = codeToMark(code);
  if (!winner) return null;

  for (const [dr, dc] of DIRS) {
    let r = row;
    let c = col;
    while (r - dr >= 0 && r - dr < size && c - dc >= 0 && c - dc < size && cells[(r - dr) * size + (c - dc)] === code) {
      r -= dr;
      c -= dc;
    }
    const line: CellCoord[] = [];
    while (r >= 0 && r < size && c >= 0 && c < size && cells[r * size + c] === code) {
      line.push({ row: r, col: c });
      r += dr;
      c += dc;
    }
    if (line.length >= connect) return { winner, line };
  }
  return null;
}

function findAnyWinningLine(
  cells: number[],
  size: number,
  connect: number,
): { winner: PlayerMark; line: CellCoord[] } | null {
  for (let r = 0; r < size; r++) {
    for (let c = 0; c < size; c++) {
      const hit = findWinningLineAt(cells, size, connect, r, c);
      if (hit) return hit;
    }
  }
  return null;
}
