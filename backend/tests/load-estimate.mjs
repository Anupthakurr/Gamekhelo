import { DatabaseSync } from 'node:sqlite';
import { DuelArenaCoordinator } from '../src/coordinator';

// Simulates realistic pilot traffic (20 matches, ~18 moves each) to measure SQLite reads/writes & storage growth.
async function run() {
  const db = new DatabaseSync(':memory:');
  let rowsRead = 0;
  let rowsWritten = 0;
  const sockets = [];
  let alarmAt = null;

  const sql = {
    exec(query, ...bindings) {
      const stmt = db.prepare(query);
      const isSelect = /^\s*(SELECT|PRAGMA)/i.test(query);
      if (isSelect) {
        const res = stmt.all(...bindings);
        rowsRead += Math.max(1, res.length);
        return { toArray: () => res, one: () => res[0] };
      }
      const info = stmt.run(...bindings);
      rowsWritten += Number(info.changes || 0) + (query.includes('INSERT') ? 1 : 0);
      return { toArray: () => [], one: () => undefined };
    },
  };

  const state = {
    storage: { sql, setAlarm: async (ms) => { alarmAt = ms; }, getAlarm: async () => alarmAt },
    acceptWebSocket: (ws) => sockets.push(ws),
    getWebSockets: () => sockets,
  };
  const coord = new DuelArenaCoordinator(state, { ONLINE_ENABLED: 'true', MAX_HISTORY_PER_USER: '30', MAX_CONCURRENT_MATCHES: '50' });

  const makeWs = () => ({
    att: null,
    sent: [],
    send(d) { this.sent.push(JSON.parse(d)); },
    close() {},
    serializeAttachment(v) { this.att = v; },
    deserializeAttachment() { return this.att; },
  });

  const start = performance.now();
  const MATCHES = 20;
  let wsRequests = 0;

  for (let i = 0; i < MATCHES; i++) {
    const rA = await coord.fetch(new Request('https://x/api/auth/guest', { method: 'POST', headers: { 'CF-Connecting-IP': `203.0.113.${i}` }, body: JSON.stringify({ displayName: 'SwiftFox' }) }));
    const a = await rA.json();
    const rB = await coord.fetch(new Request('https://x/api/auth/guest', { method: 'POST', headers: { 'CF-Connecting-IP': `198.51.100.${i}` }, body: JSON.stringify({ displayName: 'TacticOwl' }) }));
    const b = await rB.json();
    const wsA = makeWs();
    const wsB = makeWs();
    state.acceptWebSocket(wsA);
    state.acceptWebSocket(wsB);
    await coord.webSocketMessage(wsA, JSON.stringify({ type: 'auth', token: a.token }));
    await coord.webSocketMessage(wsB, JSON.stringify({ type: 'auth', token: b.token }));
    await coord.webSocketMessage(wsA, JSON.stringify({ type: 'queue_join', mode: 'RANKED' }));
    await coord.webSocketMessage(wsB, JSON.stringify({ type: 'queue_join', mode: 'RANKED' }));
    wsRequests += 4;

    const snap = wsA.sent.findLast((m) => m.type === 'match_state').snapshot;
    const order = snap.state.currentPlayer === 'P1' ? [wsA, wsB] : [wsB, wsA];
    let ver = 0;
    for (let c = 0; c < 4; c++) {
      await coord.webSocketMessage(order[0], JSON.stringify({ type: 'move', matchId: snap.matchId, expectedVersion: ver++, actionId: `m-${i}-a-${c}`, row: 0, col: c }));
      await coord.webSocketMessage(order[1], JSON.stringify({ type: 'move', matchId: snap.matchId, expectedVersion: ver++, actionId: `m-${i}-b-${c}`, row: 1, col: c }));
      wsRequests += 2;
    }
    await coord.webSocketMessage(order[0], JSON.stringify({ type: 'move', matchId: snap.matchId, expectedVersion: ver++, actionId: `m-${i}-win`, row: 0, col: 4 }));
    wsRequests += 1;
  }

  const elapsedMs = performance.now() - start;
  const pageCount = db.prepare('PRAGMA page_count').get().page_count;
  const pageSize = db.prepare('PRAGMA page_size').get().page_size;
  const totalBytes = pageCount * pageSize;

  console.log(JSON.stringify({
    matchesSimulated: MATCHES,
    elapsedMs: Number(elapsedMs.toFixed(1)),
    perMatch: {
      approxWsMessagesIn: Number((wsRequests / MATCHES).toFixed(1)),
      approxRowsRead: Math.ceil(rowsRead / MATCHES),
      approxRowsWritten: Math.ceil(rowsWritten / MATCHES),
      avgBytesPerMatchWithNewUsers: Math.ceil(totalBytes / MATCHES),
    },
    dailyBudgetEstimateAt100Matches: {
      requests: wsRequests * 5 + 100 * 4,
      rowsRead: rowsRead * 5,
      rowsWritten: rowsWritten * 5,
      storageMBAt1000Matches: Number(((totalBytes / MATCHES) * 1000 / 1024 / 1024).toFixed(2)),
    },
  }, null, 2));
  db.close();
}

run();
