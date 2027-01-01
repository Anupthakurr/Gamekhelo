export interface CosmeticCatalogItem {
  id: string;
  name: string;
  category: string;
  costCoins: number;
}

export const COSMETIC_CATALOG: ReadonlyArray<CosmeticCatalogItem> = [
  { id: 'board_obsidian', name: 'Obsidian Grid', category: 'Board', costCoins: 60 },
  { id: 'board_slate', name: 'Tactical Slate', category: 'Board', costCoins: 45 },
  { id: 'badge_spark', name: 'Spark Challenger Badge', category: 'Badge', costCoins: 90 },
  { id: 'badge_strategist', name: 'Grid Strategist Badge', category: 'Badge', costCoins: 150 },
];

export const CURATED_ALIASES: ReadonlyArray<string> = [
  'SwiftFox',
  'TacticOwl',
  'AmberRook',
  'CalmLotus',
  'VoltTiger',
  'CobaltFinch',
  'GridFalcon',
  'MintCrane',
  'IndigoWolf',
  'CrispLynx',
  'RiverKnight',
  'DawnPanda',
];

export const CURATED_AVATARS: ReadonlyArray<string> = [
  'ring', 'cross', 'shield', 'spark', 'compass', 'hex',
];

export const REPORT_REASONS: ReadonlyArray<string> = [
  'STALLING', 'UNSPORTSMANLIKE', 'HARASSMENT', 'BUG_ABUSE',
];

export const SCHEMA_STATEMENTS: ReadonlyArray<string> = [
  `CREATE TABLE IF NOT EXISTS users (
    user_id TEXT PRIMARY KEY,
    display_name TEXT NOT NULL,
    avatar_id TEXT NOT NULL DEFAULT 'ring',
    avatar_data TEXT,
    deletion_code_hash TEXT UNIQUE,
    rating INTEGER NOT NULL DEFAULT 1000,
    coins INTEGER NOT NULL DEFAULT 0,
    wins INTEGER NOT NULL DEFAULT 0,
    losses INTEGER NOT NULL DEFAULT 0,
    draws INTEGER NOT NULL DEFAULT 0,
    unlocked_cosmetics TEXT NOT NULL DEFAULT '[]',
    equipped_board_style TEXT NOT NULL DEFAULT 'navy',
    created_at_ms INTEGER NOT NULL,
    updated_at_ms INTEGER NOT NULL
  )`,
  `CREATE INDEX IF NOT EXISTS idx_users_rating ON users(rating DESC)`,
  `CREATE TABLE IF NOT EXISTS sessions (
    verifier_hash TEXT PRIMARY KEY,
    user_id TEXT NOT NULL,
    created_at_ms INTEGER NOT NULL,
    expires_at_ms INTEGER NOT NULL,
    FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE CASCADE
  )`,
  `CREATE INDEX IF NOT EXISTS idx_sessions_user ON sessions(user_id)`,
  `CREATE INDEX IF NOT EXISTS idx_sessions_exp ON sessions(expires_at_ms)`,
  `CREATE TABLE IF NOT EXISTS queue (
    user_id TEXT PRIMARY KEY,
    mode TEXT NOT NULL,
    game_id TEXT NOT NULL DEFAULT 'grid',
    rules_version INTEGER NOT NULL DEFAULT 1,
    options_json TEXT,
    rating INTEGER NOT NULL,
    joined_at_ms INTEGER NOT NULL
  )`,
  `CREATE INDEX IF NOT EXISTS idx_queue_mode ON queue(mode, game_id, joined_at_ms)`,
  `CREATE TABLE IF NOT EXISTS rooms (
    room_code TEXT PRIMARY KEY,
    host_id TEXT NOT NULL,
    guest_id TEXT,
    game_id TEXT NOT NULL DEFAULT 'grid',
    rules_version INTEGER NOT NULL DEFAULT 1,
    options_json TEXT,
    host_ready INTEGER NOT NULL DEFAULT 0,
    guest_ready INTEGER NOT NULL DEFAULT 0,
    active_match_id TEXT,
    expires_at_ms INTEGER NOT NULL
  )`,
  `CREATE INDEX IF NOT EXISTS idx_rooms_exp ON rooms(expires_at_ms)`,
  `CREATE TABLE IF NOT EXISTS matches (
    match_id TEXT PRIMARY KEY,
    mode TEXT NOT NULL,
    game_id TEXT NOT NULL DEFAULT 'grid',
    rules_version INTEGER NOT NULL DEFAULT 1,
    turn_duration_ms INTEGER NOT NULL DEFAULT 20000,
    first_seat INTEGER NOT NULL DEFAULT 0,
    missed_p1 INTEGER NOT NULL DEFAULT 0,
    missed_p2 INTEGER NOT NULL DEFAULT 0,
    status TEXT NOT NULL DEFAULT 'IN_PROGRESS',
    winner_seat INTEGER,
    end_reason TEXT,
    room_code TEXT,
    p1_id TEXT NOT NULL,
    p2_id TEXT NOT NULL,
    state_json TEXT NOT NULL,
    turn_deadline_ms INTEGER,
    p1_disconnected_until_ms INTEGER,
    p2_disconnected_until_ms INTEGER,
    p1_grace_used INTEGER NOT NULL DEFAULT 0,
    p2_grace_used INTEGER NOT NULL DEFAULT 0,
    remaining_turn_ms_p1 INTEGER,
    remaining_turn_ms_p2 INTEGER,
    rematch_p1 INTEGER NOT NULL DEFAULT 0,
    rematch_p2 INTEGER NOT NULL DEFAULT 0,
    rating_delta_p1 INTEGER NOT NULL DEFAULT 0,
    rating_delta_p2 INTEGER NOT NULL DEFAULT 0,
    coins_p1 INTEGER NOT NULL DEFAULT 0,
    coins_p2 INTEGER NOT NULL DEFAULT 0,
    rewards_settled INTEGER NOT NULL DEFAULT 0,
    updated_at_ms INTEGER NOT NULL
  )`,
  `CREATE INDEX IF NOT EXISTS idx_matches_p1 ON matches(p1_id)`,
  `CREATE INDEX IF NOT EXISTS idx_matches_p2 ON matches(p2_id)`,
  `CREATE INDEX IF NOT EXISTS idx_matches_deadline ON matches(turn_deadline_ms)`,
  `CREATE TABLE IF NOT EXISTS match_actions (
    action_id TEXT PRIMARY KEY,
    match_id TEXT NOT NULL,
    response_json TEXT,
    created_at_ms INTEGER NOT NULL
  )`,
  `CREATE INDEX IF NOT EXISTS idx_actions_match ON match_actions(match_id)`,
  `CREATE TABLE IF NOT EXISTS ratings (
    user_id TEXT NOT NULL,
    game_id TEXT NOT NULL,
    rating INTEGER NOT NULL DEFAULT 1000,
    wins INTEGER NOT NULL DEFAULT 0,
    losses INTEGER NOT NULL DEFAULT 0,
    draws INTEGER NOT NULL DEFAULT 0,
    updated_at_ms INTEGER NOT NULL,
    PRIMARY KEY (user_id, game_id),
    FOREIGN KEY (user_id) REFERENCES users(user_id) ON DELETE CASCADE
  )`,
  `CREATE INDEX IF NOT EXISTS idx_ratings_game ON ratings(game_id, rating DESC, wins DESC)`,
  `CREATE TABLE IF NOT EXISTS reward_ledger (
    idempotency_key TEXT PRIMARY KEY,
    user_id TEXT NOT NULL,
    amount INTEGER NOT NULL,
    reason TEXT NOT NULL,
    created_at_ms INTEGER NOT NULL
  )`,
  `CREATE TABLE IF NOT EXISTS history (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    user_id TEXT NOT NULL,
    match_id TEXT NOT NULL,
    game_id TEXT NOT NULL DEFAULT 'grid',
    mode TEXT NOT NULL,
    opponent_name TEXT NOT NULL,
    result TEXT NOT NULL,
    end_reason TEXT,
    rating_delta INTEGER NOT NULL DEFAULT 0,
    coins_awarded INTEGER NOT NULL DEFAULT 0,
    ended_at_ms INTEGER NOT NULL
  )`,
  `CREATE INDEX IF NOT EXISTS idx_history_user ON history(user_id, ended_at_ms DESC)`,
  `CREATE TABLE IF NOT EXISTS tournaments (
    id TEXT PRIMARY KEY,
    title TEXT NOT NULL,
    status TEXT NOT NULL,
    max_players INTEGER NOT NULL,
    badge_reward TEXT NOT NULL,
    winner_name TEXT,
    created_at_ms INTEGER NOT NULL
  )`,
  `CREATE TABLE IF NOT EXISTS tournament_entries (
    tournament_id TEXT NOT NULL,
    user_id TEXT NOT NULL,
    joined_at_ms INTEGER NOT NULL,
    PRIMARY KEY (tournament_id, user_id)
  )`,
  `CREATE TABLE IF NOT EXISTS rate_limits (
    bucket_key TEXT PRIMARY KEY,
    window_start_ms INTEGER NOT NULL,
    count INTEGER NOT NULL
  )`,
  `CREATE TABLE IF NOT EXISTS blocks (
    blocker_id TEXT NOT NULL,
    blocked_id TEXT NOT NULL,
    created_at_ms INTEGER NOT NULL,
    PRIMARY KEY (blocker_id, blocked_id)
  )`,
  `CREATE INDEX IF NOT EXISTS idx_blocks_blocked ON blocks(blocked_id)`,
  `CREATE TABLE IF NOT EXISTS reports (
    id INTEGER PRIMARY KEY AUTOINCREMENT,
    reporter_id TEXT NOT NULL,
    reported_user_id TEXT NOT NULL,
    match_id TEXT,
    reason TEXT NOT NULL,
    created_at_ms INTEGER NOT NULL
  )`,
  `CREATE INDEX IF NOT EXISTS idx_reports_created ON reports(created_at_ms DESC)`,
  `CREATE TABLE IF NOT EXISTS meta (
    key TEXT PRIMARY KEY,
    value TEXT NOT NULL
  )`,
  `CREATE TABLE IF NOT EXISTS clubs (
    id TEXT PRIMARY KEY,
    name TEXT NOT NULL,
    tag TEXT NOT NULL,
    motto TEXT NOT NULL,
    created_at_ms INTEGER NOT NULL
  )`,
  `CREATE TABLE IF NOT EXISTS club_members (
    club_id TEXT NOT NULL,
    user_id TEXT NOT NULL,
    joined_at_ms INTEGER NOT NULL,
    PRIMARY KEY (user_id)
  )`,
  `CREATE TABLE IF NOT EXISTS totd_entries (
    date_key TEXT NOT NULL,
    user_id TEXT NOT NULL,
    attempts INTEGER NOT NULL DEFAULT 0,
    best_time_ms INTEGER NOT NULL,
    car_id TEXT NOT NULL DEFAULT 'gt_ember',
    updated_at_ms INTEGER NOT NULL,
    PRIMARY KEY (date_key, user_id)
  )`,
  `CREATE INDEX IF NOT EXISTS idx_totd_board ON totd_entries(date_key, best_time_ms ASC)`,
  `CREATE TABLE IF NOT EXISTS liveries (
    id TEXT PRIMARY KEY,
    creator_user_id TEXT NOT NULL,
    creator_name TEXT NOT NULL,
    title TEXT NOT NULL,
    car_id TEXT NOT NULL,
    paint_index INTEGER NOT NULL DEFAULT 0,
    primary_hex INTEGER NOT NULL,
    accent_hex INTEGER NOT NULL,
    decal_id TEXT NOT NULL DEFAULT 'none',
    wheel_id TEXT NOT NULL DEFAULT 'stock',
    body_kit_id TEXT NOT NULL DEFAULT 'stock',
    plate_tag TEXT NOT NULL DEFAULT 'DL-01-GT',
    uses_count INTEGER NOT NULL DEFAULT 0,
    created_at_ms INTEGER NOT NULL
  )`,
  `CREATE INDEX IF NOT EXISTS idx_liveries_pop ON liveries(uses_count DESC, created_at_ms DESC)`,
  `CREATE TABLE IF NOT EXISTS livery_uses (
    livery_id TEXT NOT NULL,
    user_id TEXT NOT NULL,
    used_at_ms INTEGER NOT NULL,
    PRIMARY KEY (livery_id, user_id)
  )`,
  `CREATE TABLE IF NOT EXISTS follows (
    follower_id TEXT NOT NULL,
    followed_id TEXT NOT NULL,
    created_at_ms INTEGER NOT NULL,
    PRIMARY KEY (follower_id, followed_id)
  )`,
  `CREATE INDEX IF NOT EXISTS idx_follows_followed ON follows(followed_id)`,
  `CREATE TABLE IF NOT EXISTS match_invites (
    invite_id TEXT PRIMARY KEY,
    from_user_id TEXT NOT NULL,
    to_user_id TEXT NOT NULL,
    game_id TEXT NOT NULL,
    options_json TEXT,
    status TEXT NOT NULL DEFAULT 'PENDING',
    created_at_ms INTEGER NOT NULL,
    expires_at_ms INTEGER NOT NULL
  )`,
  `CREATE INDEX IF NOT EXISTS idx_invites_to ON match_invites(to_user_id, status, expires_at_ms)`,
  `CREATE INDEX IF NOT EXISTS idx_invites_from ON match_invites(from_user_id, status, expires_at_ms)`,
];
