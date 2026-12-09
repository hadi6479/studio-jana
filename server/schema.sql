-- Studio Jana server (Cloudflare D1)
CREATE TABLE IF NOT EXISTS codes (
  code TEXT PRIMARY KEY,
  kind TEXT NOT NULL,                 -- 'unlimited' | 'coins'
  coins INTEGER NOT NULL DEFAULT 0,   -- baki koin (pakej koin)
  days INTEGER NOT NULL DEFAULT 0,    -- tempoh hari dari aktivasi (0 = tiada tarikh tamat)
  daily_limit INTEGER NOT NULL DEFAULT 0, -- had jana sehari (0 = tiada had)
  expires_at INTEGER NOT NULL DEFAULT 0,
  device TEXT,
  token TEXT,
  note TEXT NOT NULL DEFAULT '',
  status TEXT NOT NULL DEFAULT 'active', -- active | disabled
  created_at INTEGER NOT NULL,
  activated_at INTEGER NOT NULL DEFAULT 0,
  used_day TEXT NOT NULL DEFAULT '',
  used_today INTEGER NOT NULL DEFAULT 0,
  total_used INTEGER NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS codes_token ON codes(token);
CREATE TABLE IF NOT EXISTS settings (k TEXT PRIMARY KEY, v TEXT NOT NULL);
CREATE TABLE IF NOT EXISTS jobs (
  id TEXT PRIMARY KEY,
  code TEXT NOT NULL,
  model TEXT NOT NULL,
  cost INTEGER NOT NULL,
  created_at INTEGER NOT NULL,
  refunded INTEGER NOT NULL DEFAULT 0
);
